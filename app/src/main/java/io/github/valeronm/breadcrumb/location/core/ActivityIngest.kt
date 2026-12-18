package io.github.valeronm.breadcrumb.location.core

import io.github.valeronm.breadcrumb.data.TrackQuality
import io.github.valeronm.breadcrumb.data.db.NO_TRACK
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.MeasuredPosition
import io.github.valeronm.breadcrumb.domain.TrackGroup
import io.github.valeronm.breadcrumb.domain.recording.ActivityGate
import io.github.valeronm.breadcrumb.domain.recording.ActivityGate.Hold
import io.github.valeronm.breadcrumb.domain.recording.ActivityGate.StopPolicy
import io.github.valeronm.breadcrumb.domain.recording.ActivityInterpreter
import io.github.valeronm.breadcrumb.domain.recording.ArrivalWatch
import io.github.valeronm.breadcrumb.domain.recording.DeafnessWarning
import io.github.valeronm.breadcrumb.domain.recording.DepartureWatch
import io.github.valeronm.breadcrumb.domain.recording.Gps
import io.github.valeronm.breadcrumb.domain.recording.Motion
import io.github.valeronm.breadcrumb.domain.recording.NoFixGuard
import io.github.valeronm.breadcrumb.domain.recording.RecordingAction
import io.github.valeronm.breadcrumb.domain.recording.StaleReadingOracle
import io.github.valeronm.breadcrumb.domain.recording.TrackController
import io.github.valeronm.breadcrumb.domain.timeline.ReadingClock
import io.github.valeronm.breadcrumb.domain.tracks.IgnoreReason
import io.github.valeronm.breadcrumb.location.DepartureFence
import io.github.valeronm.breadcrumb.location.GnssWatch
import io.github.valeronm.breadcrumb.location.LocationRecordingService

/**
 * The recorder's activity path, with no Android in it: readings in, [Effect]s out. The rules each
 * have a suite of their own; this is the loop that sequences them, which is what decides where
 * tracks begin and end, and it runs off the device for the same reason they do.
 *
 * It owns the two state machines ([ActivityGate], and [TrackController], whose stretch under way
 * carries its [Gps]), the reading clock and the deafness bookkeeping — everything that persists
 * across readings. [FixIngest] is shared with the fix path rather than owned, because both paths
 * move it: a fix feeds the witness, while an activity change starts the wait for a track's first
 * fix and closes the track it accumulates over.
 *
 * Callers hold whatever lock they serialize the recorder with; nothing here is thread-safe on its own.
 */
class ActivityIngest(private val ingest: FixIngest) {

    private val gate = ActivityGate(TrackQuality.FOOT_CEILING)
    private val controller = TrackController()

    // Owned rather than shared, unlike the fix path's rules: nothing else ever asks whether the
    // phone has left, and the positions it judges never reach a track. The geometry comes from the
    // fix path's seam rather than a second parameter, so the two cannot be wired to disagree.
    private val watch = DepartureWatch(ingest.distance, DepartureFence.RADIUS_M)

    // A burst bought for an anchor and one a signal extends at the same cadence are one request to
    // the probe.
    private var burstIsForAnchor = false

    // The stop side of what [watch] starts: fed the witness's verdicts on the satellite tick, fires
    // the close that ends a track no reading has named. See [onArrivalTick] for why only those.
    private val arrival = ArrivalWatch()

    // Sanitizes AR event timestamps into gate reading times; see [ReadingClock].
    private val readingClock = ReadingClock()

    // Warns the user when activity detection stops responding; see [DeafnessWarning] for why it
    // takes two detections. Its replay window is timed against the manager's registration stamp,
    // since a re-registration's replay is indistinguishable from a live delivery.
    private val deafnessWarning = DeafnessWarning(
        liveMaxAgeMs = STALE_READING_RESTART_MS,
        replayWindowMs = REGISTRATION_REPLAY_WINDOW_MS,
    )

    // When the stale-reading oracle last forced a re-registration.
    private var lastStaleRestartMs = 0L

    // When a departure opened the stretch under way, or null when a reading opened it.
    private var departedAtMs: Long? = null

    val confirmed: ActivityType get() = gate.confirmed
    val parked: ActivityType? get() = gate.parked

    val held: ActivityGate.Held? get() = gate.held

    /** The last reading's own sanitized time — how late it was is what a log line wants to say. */
    val lastReadingMs: Long get() = readingClock.lastReadingMs

    /** When a departure began being watched for, or 0 — what a trigger's latency is reported against. */
    val watchStartedAtMs: Long get() = watch.startedAtMs

    /**
     * What the last probe position was judged to be — for the dispatcher's log, since the effects
     * alone cannot say how close a position came, and a burst that ends without a departure is
     * otherwise indistinguishable from one that never saw the phone move. Held here rather than on
     * the watch because a departure's own dispatch stops the watch — a verdict living there is
     * reset by the very pass that produces it, and it must survive to the dispatcher's log line. A
     * stray delivery after teardown still lands [DepartureWatch.Verdict.Dormant] through the judge
     * and overwrites.
     */
    var lastProbeVerdict: DepartureWatch.Verdict = DepartureWatch.Verdict.Dormant
        private set

    /** Whether a track is open. The phase itself is nobody's business outside this file. */
    val recording: Boolean get() = controller.phase is TrackController.Phase.Recording

    /** Whether a stretch of movement is under way: GPS asked for, with or without its track yet. */
    val underWay: Boolean get() = controller.phase is TrackController.Phase.UnderWay
    val deaf: Boolean get() = deafnessWarning.warned

    /**
     * Whether the arrival watch has anything to judge: a stretch under way that no reading has
     * named ([ActivityType.UNKNOWN], which [ActivityInterpreter] never forwards). Read off-mutex by
     * the service as a cheap racy pre-filter, like [parked]; [onArrivalTick] re-checks.
     */
    val watchingArrival: Boolean get() = controller.activity == ActivityType.UNKNOWN

    /** When the standstill behind the last arrival close began — for the dispatcher's log. */
    var arrivalStoppedSinceMs: Long = 0L
        private set

    /** What the last [onGnssTick] gave up into, or null when it decided nothing. */
    var giveUp: GiveUp? = null
        private set

    /** Whether the last [onResumeSignal] restarted the wait for a first fix. */
    var firstFixWaitRestarted: Boolean = false
        private set

    /** The witness's verdict at [atMs] — see [FixIngest.verdict]. */
    fun motionVerdict(atMs: Long): Motion = ingest.verdict(atMs)

    /**
     * When a held reading stops waiting. The gate is deliberately clock-free — *when* a held reading
     * is reconsidered is the recorder's business — so the stamp lives here, beside the passes that
     * carry a clock.
     */
    private var holdExpiresAtMs: Long? = null

    /**
     * The deadline is stamped ([syncHoldCap]) rather than derived per call: this runs on every
     * satellite tick for the whole length of every hold. A [Hold.CONTRADICTED] hold is refused by
     * the gate, which is where that rule lives.
     */
    private fun releaseExpiredHold(nowMs: Long): ActivityType? {
        val deadline = holdExpiresAtMs ?: return null
        if (nowMs < deadline) return null
        return gate.releaseHeld()
    }

    // Neither a revisit that finds the ground silent nor a repeat of the held reading may restart the
    // cap. One stop reaches the gate as several STILL readings: a moving activity's EXIT, the ENTER
    // STILL after it, and each re-registration's replay. A stitch window shorter than
    // uncorroboratedHoldMs must not land a stop the ground never vouched for any sooner.
    private fun syncHoldCap(nowMs: Long, settings: ActivitySettings, stop: StopPolicy, raised: Boolean) {
        val held = gate.held
        val capMs = if (stop == StopPolicy.OUTLAST && held?.activity == ActivityType.STILL) {
            maxOf(settings.stitchWindowMs, settings.uncorroboratedHoldMs)
        } else {
            settings.uncorroboratedHoldMs
        }
        holdExpiresAtMs = when {
            held == null -> null
            raised || held.kind == Hold.CONTRADICTED -> nowMs + capMs
            else -> holdExpiresAtMs
        }
    }

    /**
     * While the no-fix guard has GPS off, no fix arrives to vouch for a stop and no satellite tick
     * comes to end a wait. Play Services reports a walker's pauses as STILL, where a car at a light
     * stays IN_VEHICLE. A stretch returning inside the stitch window continues the track anyway, so
     * landing a walk's stop sooner only leaves a gap nobody watched. The wait keeps GPS on, which a
     * track the keep rule would discard does not repay, and which the user may decline
     * ([ActivitySettings.waitOutWalkPauses]).
     */
    private fun stopPolicy(settings: ActivitySettings): StopPolicy {
        if (gps is Gps.Suspended) return StopPolicy.LAND
        val outlast = settings.waitOutWalkPauses &&
            settings.stitchWindowMs > 0 &&
            controller.activity?.trackGroup == TrackGroup.FOOT &&
            ingest.trackClearsKeepBar(settings.keep)
        return if (outlast) StopPolicy.OUTLAST else StopPolicy.CORROBORATE
    }

    /**
     * A Play-Services reading. Runs the deafness preamble, debounces [raw] into a trusted activity,
     * and turns a confirmed change into track lifecycle effects. Only the preamble reads
     * [eventTimeMs]; everything after it is decided at [nowMs], the apply time.
     */
    fun onReading(
        raw: ActivityType,
        eventTimeMs: Long?,
        nowMs: Long,
        registration: Registration,
        settings: ActivitySettings,
    ): List<Effect> {
        val out = ArrayList<Effect>()
        intake(eventTimeMs, nowMs, registration, out)
        // A re-registration replays the stop the phone was leaving; the check uses eventTimeMs
        // because sanitizing lifts an old event time to now.
        if (raw == ActivityType.STILL && eventTimeMs != null && departedAtMs?.let { eventTimeMs < it } == true) {
            return out
        }
        val stop = stopPolicy(settings)
        val parkedBefore = gate.parked
        val changed = gate.onReading(raw, motionVerdict(nowMs), stop)
        syncHoldCap(nowMs, settings, stop, raised = gate.parked != parkedBefore)
        if (changed == null) return out
        applyConfirmed(changed, nowMs, settings, out)
        return out
    }

    /**
     * The arm-time snapshot, applied like [onReading] while nothing is under way and dropped after
     * the preamble otherwise: a departure trigger can start a stretch before it lands, and a raw
     * classifier sample ([ActivityInterpreter.interpretSnapshot]) is no ground to name or close one on.
     */
    fun onSnapshot(
        raw: ActivityType,
        eventTimeMs: Long?,
        nowMs: Long,
        registration: Registration,
        settings: ActivitySettings,
    ): List<Effect> {
        if (!underWay) return onReading(raw, eventTimeMs, nowMs, registration, settings)
        return ArrayList<Effect>().also { intake(eventTimeMs, nowMs, registration, it) }
    }

    /**
     * Reconsider a held reading against a fresh verdict, and apply it once the gate lands it on that
     * verdict ([ActivityGate.onMotion]) or a hold the ground does not contradict has run its cap.
     * Empty when nothing is held or it still stands.
     */
    fun onMotion(motion: Motion, nowMs: Long, settings: ActivitySettings): List<Effect> {
        val stop = stopPolicy(settings)
        val released = gate.onMotion(motion, stop)
        syncHoldCap(nowMs, settings, stop, raised = false)
        return applyReleased(released ?: releaseExpiredHold(nowMs), nowMs, settings)
    }

    private fun applyReleased(released: ActivityType?, nowMs: Long, settings: ActivitySettings): List<Effect> {
        released ?: return emptyList()
        val out = ArrayList<Effect>()
        applyConfirmed(released, nowMs, settings, out)
        return out
    }

    /**
     * The phone has left where it last stopped, on evidence that is not Play Services' — the
     * departure fence, or the coarse probe ([onProbeFix]). **Starts a stretch on the trigger alone**:
     * there is no walking-valid speed to gate on (settling GPS drifts at a walking pace), and the
     * shipped witness is a *carrier* detector by construction, so gating here would quietly make
     * this vehicle-only. Over-recording is what `EdgeStayDetector` trims and `KeepRule` discards;
     * under-recording is not repairable at all, which is the whole trade.
     *
     * Empty while a stretch is already under way with GPS on — something got there first, and a
     * second opinion about a journey under way is not news. With GPS given up on that stretch,
     * leaving the spot it gave up at resumes GPS instead. The activity is [ActivityType.UNKNOWN]:
     * the trigger knows the ground moved and nothing about what carried it.
     */
    fun onDeparture(nowMs: Long, settings: ActivitySettings): List<Effect> {
        if (underWay) return if (gps is Gps.Suspended) resumed() else emptyList()
        val out = ArrayList<Effect>()
        // Without the adopt, the STILL that ends this journey is no change at all.
        adoptAndApply(ActivityType.UNKNOWN, nowMs, settings, out)
        departedAtMs = nowMs
        return out
    }

    // Adopted rather than read ([ActivityGate.adopt]): an edge only the ground noticed is no change
    // to the gate, and the stop path downstream carries the trusted activity rather than the reading.
    private fun adoptAndApply(
        activity: ActivityType,
        nowMs: Long,
        settings: ActivitySettings,
        out: MutableList<Effect>,
    ) {
        gate.adopt(activity)
        applyConfirmed(activity, nowMs, settings, out)
    }

    /**
     * The arrival consultation, on the same satellite tick that revisits a parked reading:
     * close the track once the ground has provably stood [ArrivalWatch]'s floor. Empty unless
     * [watchingArrival] — why only a track no reading has named ends this way is the watch's own
     * argument. The close lands at the last good fix like any other stop, which is where the
     * standstill began.
     */
    fun onArrivalTick(motion: Motion, nowMs: Long, settings: ActivitySettings): List<Effect> {
        if (!watchingArrival) return emptyList()
        val stoppedSinceMs =
            arrival.onMotion(motion, nowMs, settings.stitchWindowMs) ?: return emptyList()
        arrivalStoppedSinceMs = stoppedSinceMs
        val out = ArrayList<Effect>()
        adoptAndApply(ActivityType.STILL, nowMs, settings, out)
        return out
    }

    /**
     * A [GnssWatch] tick's worth of "has this search run its window with nothing to show?".
     * [elapsedMs] is monotonic (the guard's only clock: a search outlives a wall-clock step), [nowMs]
     * is wall time for everything else.
     * Empty unless the search has genuinely failed. Whether GPS is even on is the caller's own
     * resource and its guard to keep; everything about the recording belongs here.
     */
    fun onGnssTick(
        nowMs: Long,
        elapsedMs: Long,
        giveUpMs: Long,
        settings: ActivitySettings,
    ): List<Effect> {
        giveUp = null
        // The phase is what says a stretch is under way, as it is in [close] — not the id the
        // dispatcher holds, which after a failed insert says the opposite and would hold the give-up
        // off for the rest of the outing.
        if (!underWay) return emptyList()
        val running = gps as? Gps.Running ?: return emptyList()
        val motion = motionVerdict(nowMs)
        if (!running.shouldGiveUp(elapsedMs, giveUpMs, motion, firstFixWaitMs)) return emptyList()
        // GPS is about to go, and with it the satellite tick that revisits a held reading. Past
        // [Gps.Running.shouldGiveUp] the ground cannot be reading as moving.
        val out = ArrayList(applyReleased(gate.onMotion(motion) ?: gate.releaseHeld(), nowMs, settings))
        // The promotion may have closed the track, which stops GPS and re-arms the cheap signals on
        // its own way down. Asked of the phase rather than of the effects, since it is the same
        // question [close] answers: nothing is under way, so there is nothing left to wind down.
        if (!underWay) {
            giveUp = GiveUp.ClosedByRelease
            return out
        }
        // The give-up says the ground cannot be measured, and the reporter that stayed silent
        // through the departure owes this stretch no stop, so nothing is left for it to wait for.
        if (watchingArrival) {
            giveUp = GiveUp.ClosedUnnamed
            adoptAndApply(ActivityType.STILL, nowMs, settings, out)
            return out
        }
        out += Effect.StopGps
        out += Effect.ArmResumeSignals
        val suspended = running.gaveUp(elapsedMs)
        controller.updateGps { suspended }
        giveUp = GiveUp.KeptOpen(
            retryGatedMs = suspended.retryFromMs - elapsedMs,
            noFixAtAll = running.waitingForFirstFix,
        )
        // Watched from where the phone is now rather than from the last good fix: in a tunnel that
        // fix is the entrance, and a watch anchored there would resume GPS underground at once.
        watchForDeparture(null, nowMs, settings.triggers, out)
        out += Effect.Publish
        return out
    }

    /** Whether GPS is handed off to the resume signals: a stretch is under way and its search gave up. */
    val gpsSuspended: Boolean get() = gps is Gps.Suspended

    private val gps: Gps? get() = controller.gps

    /**
     * The racy pre-filter the caller may run outside its lock before [onGnssTick], which alone can
     * veto the give-up on the movement witness's verdict.
     */
    fun giveUpDue(elapsedMs: Long, giveUpMs: Long): Boolean =
        (gps as? Gps.Running)?.shouldGiveUp(elapsedMs, giveUpMs, firstFixWaitMs = firstFixWaitMs) == true

    /**
     * What a batch of fixes came to: the [points] to write to the open track, the [effects] the
     * dispatcher owes the batch, the witness's [motion] verdict as of its last fix, the accuracies
     * of the fixes dropped for want of satellites behind them, and how long the search waited when
     * it held the first fix.
     */
    data class FixBatch(
        val points: List<TrackPoint>,
        val effects: List<Effect>,
        val motion: Motion,
        val noGnssAccuraciesM: List<Float?>,
        val firstFixWaitedMs: Long?,
    )

    /** One delivery from the location request: its [fixes], and the sensors and monotonic clock as it arrived. */
    data class FixDelivery(
        val fixes: List<Fix>,
        val readings: SensorReadings,
        val elapsedMs: Long,
    )

    /**
     * A [delivery] of fixes, for the open track [trackId] when there is one, judged by the fix path
     * against this gate and fed to the search. Null where no track could hold the delivery: one
     * outliving its request, or the torn dispatch [Effect] describes.
     */
    fun onFixes(
        trackId: Long?,
        delivery: FixDelivery,
        settings: IngestSettings,
        stitchWindowMs: Long,
    ): FixBatch? {
        val phase = controller.phase
        if (phase == TrackController.Phase.Idle || (phase is TrackController.Phase.Recording && trackId == null)) {
            return null
        }
        val ingested = ingest.onFixes(
            // A waiting stretch's fixes have no row yet; [onTrackResolved] stamps the real id.
            trackId = trackId ?: NO_TRACK,
            fixes = delivery.fixes,
            // The *stop* specifically: carrier evidence counts time a STILL sat parked under moving
            // ground, and a parked walking reading would credit body-still time for a reading saying
            // the opposite.
            gate = GateState(gate.confirmed, stillParked = gate.parked == ActivityType.STILL),
            settings = settings,
            readings = delivery.readings,
        )
        val waitedMs = onSearchFed(ingested, delivery.elapsedMs)
        val noGnss = ingested.points.filter { it.ignoreReason == IgnoreReason.NO_GNSS.code }.map { it.accuracy }
        if (phase !is TrackController.Phase.Ready) {
            return FixBatch(ingested.points, emptyList(), ingested.motion, noGnss, waitedMs)
        }
        // The track starts at its first good fix, which the finished track's clock also starts at;
        // the fixes before it are no part of any track.
        val first = ingested.points.indexOfFirst { !it.ignored }
        val open = if (first < 0) {
            null
        } else {
            controller.onRecording(phase.activity)
            Effect.OpenTrack(phase.activity, ingested.points[first], ingested.points.drop(first + 1), stitchWindowMs)
        }
        return FixBatch(emptyList(), listOfNotNull(open), ingested.motion, noGnss, waitedMs)
    }

    /**
     * Once per batch rather than per fix: the search records only *when* a fix last arrived, and a
     * batch's fixes arrive together. A point ignored as [IgnoreReason.NO_GNSS] has no satellites
     * behind it and ends no wait.
     */
    private fun onSearchFed(ingested: Ingested, elapsedMs: Long): Long? {
        val sawSky = ingested.points.any { it.ignoreReason != IgnoreReason.NO_GNSS.code }
        val waitedMs = if (sawSky) gps?.firstFixWaited(elapsedMs) else null
        controller.updateGps { was ->
            val received = if (sawSky) was.received() else was
            if (ingested.accepted > 0) received.accepted(elapsedMs) else received
        }
        return waitedMs
    }

    /** A GPS request is starting; after a no-fix suspension nothing watched the ground since the last fix. */
    fun onSearchStarted(elapsedMs: Long) {
        if (gps is Gps.Suspended) ingest.markSegmentStart()
        controller.updateGps { it.searchStarted(elapsedMs) }
    }

    /**
     * A coarse position from the departure probe. The only question asked of it is whether the phone
     * has left where it stopped — it is a wake, and deliberately never reaches [FixIngest], a track
     * or the witness, being a Wi-Fi-derived position tens to hundreds of meters out.
     *
     * Empty while nothing is being watched for, which is the ordinary case: a stray delivery can
     * outlive the request that asked for it.
     */
    fun onProbeFix(
        position: MeasuredPosition,
        nowMs: Long,
        settings: ActivitySettings,
    ): List<Effect> {
        val resuming = gps is Gps.Suspended
        val verdict = watch.judge(position, if (resuming) RESUME_MARGIN_M else DepartureWatch.SOLO_MARGIN_M)
        lastProbeVerdict = verdict
        return when (verdict) {
            is DepartureWatch.Verdict.Anchored -> anchored(verdict, settings.triggers)
            is DepartureWatch.Verdict.Departed -> onDeparture(nowMs, settings)
            is DepartureWatch.Verdict.Near, DepartureWatch.Verdict.Dormant -> emptyList()
        }
    }

    /**
     * The first position of a watch that began with nowhere to measure from — which is also **the
     * freshest thing the fence can be centred on**, and why it is worth a pass of its own.
     *
     * A fence is armed at registration in whatever inside/outside state the phone is already in, and
     * `EXIT` only fires on inside→outside. So one dropped where the phone *used to be* is recorded
     * as already outside, has no transition left to make, and reports nothing however far the phone
     * then travels — silently, while still occupying the single slot. That is the fate of every
     * fence armed from a stale last-known position, and re-arming here on a position seconds old
     * ends the whole class of it.
     *
     * A [DepartureWatch.Verdict.Anchored.provisional] anchor moves nothing: a fence centred on a
     * position coarser than its own radius fires on the error rather than on leaving, so the fence
     * keeps whatever it was armed from and the burst keeps running — the watch re-reports here with
     * the first sharp position, and the window bounds what hunting for one may cost.
     */
    private fun anchored(verdict: DepartureWatch.Verdict.Anchored, triggers: DepartureTriggers): List<Effect> {
        if (verdict.provisional) return emptyList()
        val out = ArrayList<Effect>()
        if (triggers.fence) out += Effect.ArmDepartureFence(verdict.at.coordinate)
        // A burst a signal bought, or the standing request, still has positions to judge from the
        // new anchor.
        if (burstIsForAnchor) out += Effect.StopDepartureProbe
        return out
    }

    /**
     * What a cheap signal means depends on what GPS is doing.
     *
     * **GPS off for want of a fix**: this is the no-fix guard's resume. What each signal is worth is
     * decided here rather than where it is registered — a passive fix is the platform having
     * produced one somewhere, so it stands on its own evidence and ignores the backoff, while motion
     * merely suggests the phone has gone somewhere: inside the backoff it buys a burst to find out,
     * and only past it does it retry GPS blind. A lost Wi-Fi network ignores the backoff too: pacing
     * indoors keeps the network.
     *
     * **GPS on and still searching for a track's first fix**: a lost Wi-Fi network restarts that
     * wait, as after a give-up it starts one. No other signal is registered while GPS is on.
     *
     * **GPS off for want of a journey**: motion is the cheapest hint a departure may be under way,
     * and buys a short burst of coarse positions to settle it. This is the whole economy of the
     * motion trigger — a hardware sensor costs nothing until the phone actually moves, so the
     * request that costs something is only ever built when there is something to ask about.
     */
    fun onResumeSignal(
        signal: ResumeSignal,
        elapsedMs: Long,
        settings: ActivitySettings,
    ): List<Effect> {
        firstFixWaitRestarted = false
        if (signal == ResumeSignal.WIFI_LOST && !settings.triggers.wifi) return emptyList()
        val suspended = gps
        if (suspended is Gps.Suspended) {
            val respectBackoff = when (signal) {
                ResumeSignal.MOTION -> true
                ResumeSignal.PASSIVE_FIX, ResumeSignal.WIFI_LOST -> false
            }
            // Too soon after the last failed search to retry blind, so a burst asks whether the phone
            // has left the spot GPS gave up at. The standing request already asks, and a burst would
            // replace it with one that lapses.
            if (!suspended.maySearch(elapsedMs, respectBackoff)) {
                val burst = settings.triggers.motion && !settings.triggers.continuous
                return if (burst) motionBurst() else listOf(Effect.ArmSignificantMotion)
            }
            return resumed()
        }
        // A stretch under way already has the ground under continuous observation at a resolution a
        // burst could not improve on.
        if (underWay) {
            if (signal == ResumeSignal.WIFI_LOST) {
                gps?.restartedWait(elapsedMs, firstFixWaitMs)?.let { restarted ->
                    controller.updateGps { restarted }
                    firstFixWaitRestarted = true
                }
            }
            return emptyList()
        }
        val triggers = settings.triggers
        // The standing request already has positions arriving, and a burst would replace it.
        if (triggers.continuous) return emptyList()
        return when (signal) {
            ResumeSignal.MOTION -> if (triggers.motion) motionBurst() else emptyList()
            ResumeSignal.WIFI_LOST -> ArrayList<Effect>().also(::signalBurst)
            ResumeSignal.PASSIVE_FIX -> emptyList()
        }
    }

    // Re-armed straight away rather than after the window: the sensor is one-shot, and a phone still
    // moving when it next fires is exactly the case worth hearing about. Extending a live window is
    // what the probe does with a repeat ask.
    private fun motionBurst(): List<Effect> =
        ArrayList<Effect>().also {
            signalBurst(it)
            it += Effect.ArmSignificantMotion
        }

    private fun signalBurst(out: MutableList<Effect>) {
        burstIsForAnchor = false
        out += Effect.StartDepartureProbe(DepartureTriggers.MOTION_INTERVAL_MS, DepartureTriggers.MOTION_WINDOW_MS)
    }

    // A walk continued onto a track labeled "Moving" is still a walk.
    private val firstFixWaitMs: Long get() = NoFixGuard.firstFixWaitFor(controller.activity)

    /** Disarming: close whatever is open, without a publish — the caller resets the status wholesale. */
    fun closeOpenTrack(nowMs: Long): List<Effect> = ArrayList<Effect>().also { close(nowMs, it) }

    /**
     * On (re)arm: the trusted activity resets to STILL, any held reading is dropped, and a
     * departure is watched for from wherever the phone already is. That last part is why this
     * returns effects at all — arming is the one moment a departure must be watched for with no
     * track behind it, and the position is the platform's to supply, not a fix of ours.
     */
    fun onArmed(nowMs: Long, settings: ActivitySettings): List<Effect> {
        reset()
        val out = ArrayList<Effect>()
        watchForDeparture(from = null, nowMs, settings.triggers, out)
        return out
    }

    /** On disarm: the same reset, watching for nothing — the user has asked not to be recorded. */
    fun onDisarmed(): List<Effect> {
        reset()
        val out = ArrayList<Effect>()
        stopWatchingForDeparture(out)
        return out
    }

    private fun reset() {
        gate.onArmed()
    }

    /** Forget the deafness episode. The alert itself is the caller's to withdraw. */
    fun forgetDeafness() {
        deafnessWarning.reset()
    }

    /**
     * The preamble every *reading* runs: sanitize the event's own time, let the deafness oracle judge
     * it, and report that one arrived. Separate from [applyConfirmed]: an activity applied with no
     * reading behind it must not touch the oracle, whose job is noticing when readings stop arriving.
     */
    private fun intake(
        eventTimeMs: Long?,
        nowMs: Long,
        registration: Registration,
        out: MutableList<Effect>,
    ) {
        // The oracle gets the event's own (sanitized) time, not the apply time: readings drained late
        // from a frozen queue must keep their real spacing, or the oracle below would read a whole
        // frozen queue as one delivery and never see the gap that proves the registration deaf.
        val lastReadingMs = readingClock.lastReadingMs
        val readingMs = readingClock.sanitize(eventTimeMs, nowMs, READING_MAX_AGE_MS)
        // Deafness oracle: a stale-yet-clock-advancing reading applied while armed can only have
        // arrived via replay of a transition GMS never delivered live — proof the registration is
        // deaf (a package update or a GMS restart kills it silently). The advance must clear
        // STALE_READING_ADVANCE_MS so a repeat of an already-applied event can't fire a spurious
        // restart (see [StaleReadingOracle]).
        if (StaleReadingOracle.provesDeaf(
                eventTimeMs, readingMs, lastReadingMs, registration.armedAtMs, nowMs,
                STALE_READING_RESTART_MS, STALE_READING_ADVANCE_MS,
            )
        ) {
            // The restart is rate-limited; the detection is not. A detection that arrives while a
            // restart is still within its cooldown is the interesting one — it means the last
            // restart didn't take, which is what the user needs telling about.
            if (nowMs - lastStaleRestartMs > STALE_RESTART_MIN_GAP_MS) {
                lastStaleRestartMs = nowMs
                out += Effect.RestartRegistration(nowMs - readingMs, readingMs - lastReadingMs)
            }
            if (deafnessWarning.onDeafDetected()) {
                out += Effect.DeafWarning(show = true)
                out += Effect.Publish
            }
        } else if (deafnessWarning.onReading(nowMs - readingMs, nowMs - registration.lastRegisteredAtMs)) {
            out += Effect.DeafWarning(show = false)
            out += Effect.Publish
        }
        // Every delivery — even one that changes nothing — proves activity detection is alive; the
        // Record tab's standing-by card surfaces this.
        out += Effect.StampReading(readingMs)
    }

    /**
     * The apply tail: a confirmed activity change becomes a track action and its effects. [nowMs] is
     * when it is being applied, and stamps the closes that end at no fix — a reading drained late
     * out of Doze closes tracks at the wall clock.
     *
     * The change's *own* time is deliberately not passed: whether a returning stretch continues the
     * last track is measured against that track's last recorded point, so a stop applied an hour
     * late cannot stitch through the real one, and a hold cannot widen the window past what the
     * reader configured.
     */
    private fun applyConfirmed(
        changed: ActivityType,
        nowMs: Long,
        settings: ActivitySettings,
        out: MutableList<Effect>,
    ) {
        // The keep rule decides whether cutting a carried stretch off would discard it.
        val contradicted = ingest.caseAgainst(changed) && ingest.trackClearsKeepBar(settings.keep)
        when (val action = controller.onActivity(changed, contradicted)) {
            RecordingAction.Noop -> Unit

            RecordingAction.Close -> stop(nowMs, settings, out)

            is RecordingAction.StartNew -> {
                // A cross-family switch ends the track where the recorder stands, not at its last
                // fix: the phone is demonstrably still moving, so there is no overrun to trim back.
                close(nowMs, out)
                open(action.activity, out)
            }

            is RecordingAction.Await -> controller.onReady(action.activity)

            is RecordingAction.ContinueSameTrack -> controller.onRecording(action.activity)

            is RecordingAction.Relabel -> {
                ingest.onTrackRelabelled(action.activity)
                controller.onRecording(action.activity)
                out += Effect.RelabelTrack(action.activity)
            }
        }
        // A confirmed moving reading while the no-fix guard has GPS off is a resume signal too. It
        // asks for GPS without clearing the suspension, which lifts only when the search it
        // describes actually starts.
        if (gps is Gps.Suspended && gate.confirmed.recording) {
            startGps(out)
        }
        out += Effect.Publish
    }

    /**
     * A trusted stop. The track **closes** — for the reader it is finished, and it reaches the
     * timeline with its stats and its stays — and the recorder starts watching for the next
     * departure from where the phone is standing. A stretch still waiting for its first good fix has
     * no track to close and just ends.
     *
     * Nothing is kept against the chance that the stop was premature. Whether the next stretch of
     * movement belongs to this track is asked of the stored history when it arrives
     * ([io.github.valeronm.breadcrumb.domain.recording.StitchRule]), which is what makes a stretch resuming
     * after a process death continue the same track as one resuming without.
     */
    private fun stop(nowMs: Long, settings: ActivitySettings, out: MutableList<Effect>) {
        // Ended at its last good fix, not at the reading: Activity Recognition reports a stop
        // minutes after the phone made it, and those minutes claim a whereabouts nothing measured.
        // One read, so the end the close is stamped with and the anchor watched from are the same fix.
        val lastGood = ingest.lastGood
        // With GPS given up, nothing has measured the phone since that fix, and it may have gone on
        // from there. Read before the close, which clears the suspension.
        val standingAt =
            if (gps is Gps.Suspended) {
                null
            } else {
                lastGood?.let {
                    MeasuredPosition(Coordinate(it.latitude, it.longitude), it.accuracy?.toDouble() ?: 0.0)
                }
            }
        close(lastGood?.timestamp ?: nowMs, out)
        // The stop is where the next departure will be from, and [standingAt] is where the phone is
        // standing as it is declared. A stop with no anchor still wants watching — that is the
        // GNSS-starved case, where the fence is the only thing that can notice at all.
        // Watching starts at the apply time rather than at that fix: the latency it reports is the
        // mechanism's, measured the way the fence measures its own registration, so the two triggers
        // can be compared in one log.
        watchForDeparture(standingAt, nowMs, settings.triggers, out)
    }

    /**
     * Start every switched-on way of hearing that the phone has left [from] — null where the
     * recorder has no position of its own to anchor on, which each mechanism resolves its own way.
     *
     * They run in parallel rather than in preference order, because each is blind where another
     * sees: the fence survives this process dying but reports minutes late, the continuous request
     * is prompt but costs battery all day, and the motion window is free until the phone actually
     * moves but relies on a sensor that a smooth departure can sleep through.
     *
     * **Where a caller emits [Effect.StopGps], this must follow it**: stopping GPS disarms the resume
     * signals wholesale (see [LocationRecordingService.stopLocationUpdates]), which takes the motion
     * trigger down with them. Every caller that stops GPS does so before calling this; [onArmed],
     * which stops nothing, is unaffected.
     */
    private fun watchForDeparture(
        from: MeasuredPosition?,
        atMs: Long,
        triggers: DepartureTriggers,
        out: MutableList<Effect>,
    ) {
        watch.watch(from, atMs)
        val anyTrigger = triggers.fence || triggers.motion || triggers.wifi
        burstIsForAnchor = from == null && !triggers.continuous && anyTrigger
        if (triggers.fence) out += Effect.ArmDepartureFence(from?.coordinate)
        when {
            // The standing request will produce the anchor on its own schedule; a burst on top would
            // rebuild it at a tighter cadence and then take it down when the burst's window lapsed.
            triggers.continuous ->
                out += Effect.StartDepartureProbe(
                    DepartureTriggers.CONTINUOUS_INTERVAL_MS,
                    durationMs = 0,
                )

            // **Nothing here knows where the phone is**: the watch has nothing to measure against,
            // and a fence armed now sits on a last-known that may be hours old.
            burstIsForAnchor ->
                out += Effect.StartDepartureProbe(
                    DepartureTriggers.MOTION_INTERVAL_MS,
                    DepartureTriggers.ANCHOR_WINDOW_MS,
                )
        }
        if (triggers.motion) out += Effect.ArmSignificantMotion
    }

    /**
     * Stop watching. The two effects are emitted unconditionally rather than per switch — a trigger
     * turned off while it was armed still has a registration to tear down, and the settings no longer
     * say it exists — and both dispatch to a no-op when nothing was armed.
     *
     * **The motion trigger is not among them**, and cannot be: it comes down with the resume signals
     * inside whatever [Effect.StopGps] or [Effect.EnsureGps] the same pass emits. [stop] is the one
     * path that ends idle with no such effect after it, and puts the trigger back by calling
     * [watchForDeparture] after its close, for that reason.
     */
    private fun stopWatchingForDeparture(out: MutableList<Effect>) {
        watch.stop()
        out += Effect.DisarmDepartureFence
        out += Effect.StopDepartureProbe
    }

    /** A departure trigger learns nothing while GPS is on. */
    private fun startGps(out: MutableList<Effect>) {
        out += Effect.EnsureGps
        stopWatchingForDeparture(out)
    }

    private fun resumed(): List<Effect> =
        ArrayList<Effect>().also {
            startGps(it)
            it += Effect.Publish
        }

    /**
     * Wait for a first good fix, at which [onFixes] opens a track for [activity]. Which track that
     * turns out to be is the dispatcher's to resolve — the last track if the stored history says
     * this stretch continues it, a fresh row otherwise — so everything that depends on the answer
     * waits for [onTrackResolved].
     *
     * Stops watching for departures: one has happened, or something else got there first, and the
     * ground is now under continuous observation at a resolution no probe could improve on. Not
     * merely tidy — the fence would otherwise stay armed on the last stop's anchor for the whole
     * track, and a standing probe would keep asking for positions alongside a live GPS request.
     */
    private fun open(activity: ActivityType, out: MutableList<Effect>) {
        controller.onReady(activity)
        ingest.onReady()
        // Any standstill the arrival watch had accumulated ended when this stretch began; a new
        // arrival needs the full floor of fresh evidence.
        arrival.reset()
        startGps(out)
    }

    /**
     * Which track the dispatcher resolved [open] to, and under which label — the **row's**, which a
     * carrier rename may have rewritten since the recorder last saw it, and which both the fix
     * ceilings and the finish's own rename verdict have to read.
     *
     * The core cannot answer this itself: whether a stretch continues the last track is decided
     * against the stored history at dispatch. [stitched] says it did, which owes [open]'s first fix
     * a segment break. [points] are the fixes the row already holds. Returns [open]'s fixes, stamped
     * for row [trackId], for the dispatcher to write.
     */
    fun onTrackResolved(
        open: Effect.OpenTrack,
        trackId: Long,
        label: ActivityType,
        stitched: Boolean,
        points: List<TrackPoint>,
    ): List<TrackPoint> {
        val first = open.first.copy(trackId = trackId, segmentStart = stitched)
        val written = listOf(first) + open.rest.map { it.copy(trackId = trackId) }
        ingest.onTrackOpened(label, points + written)
        return written
    }

    /**
     * Close whatever is open. Nothing open is not nothing to do — GPS goes off either way, which is
     * what makes this safe to run ahead of every [open]. The phase is
     * what says whether a track exists, rather than the id the dispatcher holds: they agree except
     * after a failed insert, and there the phase is the one that recovers, since closing on it
     * resets a core that would otherwise spend the rest of the outing believing it was recording.
     */
    private fun close(endedAt: Long, out: MutableList<Effect>) {
        departedAtMs = null
        out += Effect.StopGps
        // A stretch that found no good fix has no row to finish.
        if (recording) {
            // The evidence verdict travels into the finish transaction: which labels rename, and to
            // what, is the domain's decision (CarrierEvidence.renameFor) — a proven carried journey on
            // a foot label finishes as "Moving" with its warm-up jump flags restored. The evidence is
            // restarted when a track opens, so nothing carries over.
            val renameTo = ingest.renameForOpenTrack()
            ingest.onTrackClosed()
            out += Effect.CloseTrack(endedAt, renameTo)
        }
        controller.onClosed()
    }

    sealed interface GiveUp {
        /**
         * [retryGatedMs] is how long a blind motion-triggered retry is held off; [noFixAtAll] is set
         * when the search never saw the sky.
         */
        data class KeptOpen(val retryGatedMs: Long, val noFixAtAll: Boolean) : GiveUp

        /** The held reading the give-up let through ended the stretch. */
        data object ClosedByRelease : GiveUp

        /** No reading had named the stretch, and nothing was left to measure it with. */
        data object ClosedUnnamed : GiveUp
    }

    companion object {
        // A false departure with GPS given up on the open track costs one more GPS search rather
        // than a track. Standstill wander clears the combined error by this much on about one
        // give-up in twenty-five.
        private const val RESUME_MARGIN_M = 20.0

        // A reading this soon after a registration is its replay. Comfortably over the settle
        // ActivityRecognitionManager waits before re-requesting.
        private const val REGISTRATION_REPLAY_WINDOW_MS = 5_000L

        // Age cap for trusting an AR event's own timestamp (see [ReadingClock]): far above any
        // real Doze drain delay, below the garbage stamps GMS can emit (22.5 h).
        private const val READING_MAX_AGE_MS = 6 * 60 * 60_000L

        // Stale-reading deafness oracle: live transition deliveries arrive 0–5 s after their
        // event; one this late while armed could only have come from a registration replay.
        private const val STALE_READING_RESTART_MS = 60_000L

        // The reading must advance the clock by at least this much to count — a bare > lets a repeat
        // of an already-applied event, whose wall-clock stamp drifts a few ms across a long still
        // stretch, fire a spurious restart; a real missed transition advances by seconds. See
        // [StaleReadingOracle].
        private const val STALE_READING_ADVANCE_MS = 1_000L

        /** How long a forced re-registration holds off the next one. Read by the suite that pins it. */
        const val STALE_RESTART_MIN_GAP_MS = 5 * 60_000L
    }
}
