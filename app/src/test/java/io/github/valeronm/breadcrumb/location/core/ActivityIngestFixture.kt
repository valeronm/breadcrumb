package io.github.valeronm.breadcrumb.location.core

import io.github.valeronm.breadcrumb.data.Settings
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.MeasuredPosition
import io.github.valeronm.breadcrumb.domain.ORIGIN_LAT
import io.github.valeronm.breadcrumb.domain.flatDistance
import io.github.valeronm.breadcrumb.domain.lonAt
import io.github.valeronm.breadcrumb.domain.recording.Motion
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule
import io.github.valeronm.breadcrumb.domain.tracks.Speed

/**
 * One recorder, wired the way a phone wires it, shared by the suites that drive the activity path.
 * They split by question rather than by machinery — [ActivityIngestTest] asks where tracks begin and
 * end, [DepartureTriggerTest] asks how a start is noticed when Play Services reports none — and each
 * needs the same core, the same clock and the same way of putting a walk on the road.
 *
 * Times are milliseconds from an arbitrary [T0]; fixtures sit at the domain suites' neutral origin.
 */
abstract class ActivityIngestFixture {

    protected val ingest = FixIngest(flatDistance)
    protected val core = ActivityIngest(ingest)

    protected val signalBurst = Effect.StartDepartureProbe(
        DepartureTriggers.MOTION_INTERVAL_MS,
        DepartureTriggers.MOTION_WINDOW_MS,
    )

    protected val settings = ActivitySettings(
        stitchWindowMs = STITCH_WINDOW_MS,
        uncorroboratedHoldMs = HOLD_CAP_MS,
        triggers = TRIGGERS,
        keep = KEEP,
        waitOutWalkPauses = true,
    )

    /**
     * The dispatcher's half of [Effect.OpenTrack]: it is a request with a reply, and a pass that
     * emits one is not finished until the core has been told which row it got. Without this the
     * whole suite drives a core that never ran [ActivityIngest.onTrackResolved] — no track label, no
     * fresh accumulators, no carrier case — and assertions about a track's finish would hold for
     * reasons that have nothing to do with the rules they name. Every pass goes through here.
     *
     * An insert under the asked label, unless a case names the track it was [continuedAs], holding
     * [stored]: what the repository would have answered is `StitchRule`'s question and has its own
     * suite, so nothing here needs a database to guess it.
     */
    protected fun resolved(
        effects: List<Effect>,
        continuedAs: ActivityType? = null,
        stored: List<TrackPoint> = emptyList(),
    ): List<Effect> = effects.also {
        for (effect in it) {
            when (effect) {
                is Effect.OpenTrack -> {
                    openTrackId = TRACK_ID
                    openingPoints = core.onTrackResolved(
                        effect,
                        TRACK_ID,
                        label = continuedAs ?: effect.activity,
                        stitched = continuedAs != null,
                        points = stored,
                    )
                }

                is Effect.CloseTrack -> openTrackId = null

                else -> Unit
            }
        }
    }

    /** The row the dispatcher holds open, as [resolved] answered it. */
    protected var openTrackId: Long? = null
        private set

    /** What the last resolved open handed back to be written to its row. */
    protected var openingPoints: List<TrackPoint> = emptyList()
        private set

    /** The activity a batch's open asked for, or null when it opened nothing. */
    protected fun openedBy(batch: ActivityIngest.FixBatch): ActivityType? =
        batch.effects.filterIsInstance<Effect.OpenTrack>().singleOrNull()?.activity

    /** A reading whose event time is its apply time — the ordinary live delivery. */
    protected fun reading(
        raw: ActivityType,
        atMs: Long,
        eventTimeMs: Long? = atMs,
        settings: ActivitySettings = this.settings,
    ) = resolved(core.onReading(raw, eventTimeMs, atMs, REGISTRATION, settings))

    /** The arm-time snapshot, answered like [reading] is. */
    protected fun snapshot(raw: ActivityType, atMs: Long) =
        resolved(core.onSnapshot(raw, atMs, atMs, REGISTRATION, settings))

    /**
     * A stop that lands. On foot the witness's window rarely fills, so the ordinary stop is one the
     * ground never vouched for: it is held, and the cap lands it. Returns both passes' effects in
     * order, which is what a caller would have seen had the stop applied at once.
     */
    protected fun stop(atMs: Long, eventTimeMs: Long? = atMs) =
        reading(ActivityType.STILL, atMs, eventTimeMs) +
            resolved(core.onMotion(Motion.Unknown, atMs + HOLD_CAP_MS, settings))

    /** The other passes that can open a track, answered like [reading] is. */
    protected fun departure(nowMs: Long, settings: ActivitySettings = this.settings) =
        resolved(core.onDeparture(nowMs, settings))

    protected fun probeFix(
        position: MeasuredPosition,
        nowMs: Long,
        settings: ActivitySettings = this.settings,
    ) = resolved(core.onProbeFix(position, nowMs, settings))

    /**
     * Feeds one fix through [ActivityIngest.onFixes], so the track has a last-good point to end at
     * and the GPS search is fed. One less accurate than the gate allows is stored as ignored.
     */
    protected fun fix(
        atMs: Long,
        eastM: Double,
        accuracyM: Float = 5f,
        continuedAs: ActivityType? = null,
        stored: List<TrackPoint> = emptyList(),
    ): ActivityIngest.FixBatch {
        val batch = core.onFixes(
            trackId = openTrackId,
            delivery = ActivityIngest.FixDelivery(
                fixes = listOf(
                    Fix(
                        latitude = ORIGIN_LAT,
                        longitude = lonAt(eastM),
                        altitude = null,
                        accuracy = accuracyM,
                        speed = null,
                        bearing = null,
                        timeMs = atMs,
                        verticalAccuracy = null,
                        speedAccuracy = null,
                        bearingAccuracy = null,
                        elapsedRealtimeMs = atMs,
                    ),
                ),
                readings = SensorReadings(
                    GnssState(satellitesInFix = null, cn0Top4 = null, lastFixElapsedMs = atMs),
                    steps = StepHistory.EMPTY,
                ),
                elapsedMs = E0 + (atMs - T0),
            ),
            settings = IngestSettings(maxAccuracyM = 50f, requireGnss = false),
            stitchWindowMs = STITCH_WINDOW_MS,
        )
        return checkNotNull(batch) { "fixes fed with no stretch under way" }
            .also { resolved(it.effects, continuedAs, stored) }
    }

    /** Ground moving away from the origin at a steady [speed], one fix a second. */
    protected fun groundAt(speed: Speed, fromMs: Long, until: Long) {
        var atMs = fromMs
        while (atMs <= until) {
            fix(atMs, eastAt(speed, atMs))
            atMs += 1000L
        }
    }

    /** Positioned off [T0], so calls over adjacent spans chain into one line. */
    protected fun driveFrom(fromMs: Long, until: Long) = groundAt(VEHICLE, fromMs, until)

    /**
     * Ground faster than a DRIVING label's jump ceiling can be raised to: the witness proves
     * movement while only the first fix is accepted.
     */
    protected fun flyFrom(fromMs: Long, until: Long) {
        groundAt(AIRLINER, fromMs, until - 1000)
        val last = fix(until, eastAt(AIRLINER, until))
        check(last.points.all { it.ignored } && last.motion is Motion.Moving) { "the fixes must starve the search" }
    }

    /**
     * Enough moving ground for [io.github.valeronm.breadcrumb.domain.recording.MovementConfirmer] to give a
     * verdict; a thinner fixture abstains and proves nothing.
     */
    protected fun feedVehicleSpeedGround() = driveFrom(T0, until = T0 + 30_000)

    /** Where [groundAt] at [speed] puts the phone at [atMs]. */
    protected fun eastAt(speed: Speed, atMs: Long): Double = (atMs - T0) / 1000.0 * speed.mps

    /** Min-distance sampling thins a standing phone's fixes. */
    protected fun standAt(eastM: Double, fromMs: Long, until: Long) {
        var atMs = fromMs
        while (atMs <= until) {
            fix(atMs, eastM)
            atMs += STANDING_FIX_MS
        }
    }

    /** Puts a walk on the road: the track is open, GPS is on, and one fix has landed. */
    protected fun startWalking() {
        reading(ActivityType.WALKING, T0)
        fix(T0, 0.0)
    }

    companion object {
        const val T0 = 1_700_000_000_000L
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val STITCH_WINDOW_MS = Settings.DEFAULT_STITCH_WINDOW_SEC * 1000L
        const val GIVE_UP_MS = 120_000L
        const val TRACK_ID = 1L

        /** How long a stop the ground could not vouch for is held before it lands anyway. */
        const val HOLD_CAP_MS = 35_000L

        const val STANDING_FIX_MS = 5_000L

        /** Ordinary motorway speed, well under the ceiling a DRIVING label carries. */
        val VEHICLE = Speed.kmh(90.0)

        /**
         * Above every ground label's jump ceiling, the highest of which caps the raise a
         * [Motion.Moving] verdict gives: each fix after a track's first is flagged as a jump.
         */
        val AIRLINER = Speed.kmh(900.0)

        /** A pace the foot family's own ceiling explains, so no foot reading is held at it. */
        val WALKING = Speed.kmh(5.0)

        /** The guard's clock is monotonic and unrelated to [T0]; only differences are ever read. */
        const val E0 = 500_000L

        /** Long-established, so neither the replay window nor the armed bound swallows a reading. */
        val REGISTRATION = Registration(armedAtMs = T0 - MINUTE, lastRegisteredAtMs = T0 - HOUR)

        /**
         * **What ships**: the two free triggers on, the battery-costing one off. Every case that does
         * not say otherwise runs these, so the effect lists assert the sequence a phone actually
         * performs — a fixture turning everything on would pin a combination nobody runs.
         */
        val TRIGGERS = DepartureTriggers(fence = true, continuous = false, motion = true, wifi = true)

        val KEEP = KeepRule.Thresholds(
            minDurationSec = Settings.DEFAULT_TRACK_MIN_DURATION_SEC,
            minLengthM = Settings.DEFAULT_TRACK_MIN_LENGTH_M,
            minExtentM = Settings.DEFAULT_TRACK_MIN_EXTENT_M,
        )
    }
}
