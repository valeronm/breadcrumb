package io.github.valeronm.breadcrumb.location.core

import io.github.valeronm.breadcrumb.data.TrackQuality
import io.github.valeronm.breadcrumb.data.TrackStats
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.DistanceFn
import io.github.valeronm.breadcrumb.domain.TrackGroup
import io.github.valeronm.breadcrumb.domain.recording.CarrierEvidence
import io.github.valeronm.breadcrumb.domain.recording.GnssSnapshot
import io.github.valeronm.breadcrumb.domain.recording.Motion
import io.github.valeronm.breadcrumb.domain.recording.MovementConfirmer
import io.github.valeronm.breadcrumb.domain.tracks.IgnoreReason
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule
import io.github.valeronm.breadcrumb.location.GnssWatch
import io.github.valeronm.breadcrumb.location.StepWatch

/**
 * One platform fix, reduced to what the recorder stores and judges. The Android boundary is the
 * mapping that builds this, not anything below it: `android.location.Location` reports absence
 * through `hasX()` companions, and every one of those questions is answered here so nothing
 * downstream has to ask.
 */
data class Fix(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double?,
    val accuracy: Float?,
    val speed: Float?,
    val bearing: Float?,
    /** When the fix was taken. The platform occasionally reports no time at all; the boundary that
     *  builds this substitutes arrival time, so nothing below has to know that happens. */
    val timeMs: Long,
    val verticalAccuracy: Float?,
    val speedAccuracy: Float?,
    val bearingAccuracy: Float?,
    /** Monotonic time of the fix — the domain the GNSS cross-check compares in, never wall time. */
    val elapsedRealtimeMs: Long,
)

/** The settings a batch is judged under, read once per batch by the caller that owns them. */
data class IngestSettings(
    val maxAccuracyM: Float,
    val requireGnss: Boolean,
)

/**
 * What the activity gate says as this batch arrives: the activity it trusts, and whether it is
 * holding a STILL. Both are the gate's facts — the ingest reads them and decides nothing about
 * either.
 */
data class GateState(
    val confirmed: ActivityType,
    val stillParked: Boolean,
)

/**
 * What the receiver last reported about the satellites, as of this batch. [lastFixElapsedMs] is
 * monotonic — the domain a fix age may be measured in, since wall time can step.
 */
data class GnssState(
    val satellitesInFix: Int?,
    val cn0Top4: Float?,
    val lastFixElapsedMs: Long,
)

/**
 * What the phone's sensors last reported as this batch arrives. *Inputs*, not state this
 * accumulates: each is written on its watch's listener thread ([GnssWatch.state],
 * [StepWatch.history]) while fixes arrive on another, so it stays where that write can be published
 * and arrives here already read.
 */
data class SensorReadings(
    val gnss: GnssState,
    val steps: StepHistory,
)

/**
 * What a batch produced: the rows to store, the verdict the card should show, and how many fixes
 * were good — the no-fix guard's input, which is a fact about the batch rather than a decision.
 */
data class Ingested(
    val points: List<TrackPoint>,
    val motion: Motion,
    val accepted: Int,
)

/**
 * The recorder's fix path, with no Android in it: platform fixes in, point rows and a motion verdict
 * out, so the loop can be exercised without walking around with the phone. The service maps
 * `Location` to [Fix], calls [onFixes], writes the rows it hands back and publishes what it says.
 *
 * It owns the three things that accumulate across a track — the movement witness, the carrier case
 * against the track's label, and the running aggregates — because each is fed inside the loop below
 * and none of them means anything apart from it. The activity is *not* among them: the gate and the
 * controller stay outside, and the confirmed activity arrives per batch, so this decides nothing
 * about the track's lifecycle. It only judges fixes.
 *
 * Callers hold whatever lock they serialize the recorder with; nothing here is thread-safe on its own.
 */
class FixIngest(internal val distance: DistanceFn) {

    private val confirmer = MovementConfirmer(distance)
    private var carrierEvidence = newCarrierEvidence()

    private fun newCarrierEvidence() = CarrierEvidence(TrackQuality.FOOT_CEILING)

    // A same-group activity switch keeps the track's original label, which the confirmed activity
    // then no longer matches.
    private var openTrackLabel: ActivityType? = null
    private var accumulator = TrackStats.Accumulator(distance)

    /** Mark the first good fix after a resume as a new segment. */
    private var pendingSegmentStart = false

    /** Last fix's accuracy and whether the gate rejected it — the "waiting for GPS" card's feedback. */
    var lastFixAccuracyM: Float? = null
        private set
    var lastFixRejectedByAccuracy = false
        private set

    val pointCount: Int get() = accumulator.pointCount
    val distanceMeters: Double get() = accumulator.distanceMeters
    val lastGood: TrackPoint? get() = accumulator.lastGood

    fun verdict(nowMs: Long): Motion = confirmer.verdict(nowMs)

    /**
     * While the verdict overrules a foot label (measured ground speed its ceiling can't explain),
     * the Record card and notification say "Moving" ([ActivityType.UNKNOWN]) instead. Display only,
     * structurally so: computed downstream of every decision, feeding neither gate, controller nor
     * ceiling, and recomputed at every publish rather than a mode to exit, so it reverts by itself
     * when the verdict drops out; while the ground can't answer the verdict is [Motion.Unknown] and
     * the substitution never triggers. A parked STILL keeps the *confirmed* activity on the foot label
     * — exactly when the card should say "Moving" — so the same test covers that stretch.
     */
    fun displayActivity(confirmed: ActivityType, motion: Motion): ActivityType {
        if (confirmed.trackGroup != TrackGroup.FOOT) return confirmed
        return if (TrackQuality.motionOverrules(confirmed, motion)) ActivityType.UNKNOWN else confirmed
    }

    /** Judge one delivery of fixes against [gate]'s activity ceilings, under [settings]. */
    fun onFixes(
        trackId: Long,
        fixes: List<Fix>,
        gate: GateState,
        settings: IngestSettings,
        readings: SensorReadings,
    ): Ingested {
        val gnss = readings.gnss
        var motion: Motion = Motion.Unknown
        var accepted = 0
        // One insert per batch — the platform listener's List overload can deliver several
        // buffered fixes at once.
        val batch = ArrayList<TrackPoint>(fixes.size)
        for (fix in fixes) {
            val candidate = TrackPoint(
                trackId = trackId,
                latitude = fix.latitude,
                longitude = fix.longitude,
                altitude = fix.altitude,
                accuracy = fix.accuracy,
                speed = fix.speed,
                bearing = fix.bearing,
                timestamp = fix.timeMs,
                verticalAccuracy = fix.verticalAccuracy,
                speedAccuracy = fix.speedAccuracy,
                bearingAccuracy = fix.bearingAccuracy,
                satellitesInFix = gnss.satellitesInFix,
                cn0 = gnss.cn0Top4,
                steps = readings.steps.totalAt(fix.elapsedRealtimeMs),
            )
            // The first good fix of a resumed stretch begins a new segment: nobody watched the
            // ground across the gap, so it has no baseline to be jump-checked against. It is still
            // counted in distance — see [TrackStats], which is deliberate and versioned.
            val segStart = pendingSegmentStart
            val baseline = if (segStart) null else accumulator.lastGood
            // Bad fixes are still stored (with the reason), just excluded from distance and the
            // good-point baseline. The rule weighs all three reasons and their order; this reports
            // the platform evidence for one of them (null = the cross-check is off).
            // The motion verdict is taken against the ground as it stood *before* this fix joined
            // the window, so a fix can never be part of the evidence that clears it.
            val quality = TrackQuality.Gates(
                settings.maxAccuracyM,
                if (settings.requireGnss) gnssBacked(gnss, fix) else null,
                verdict(candidate.timestamp),
            )
            val reason = TrackQuality.badFixReason(baseline, candidate, gate.confirmed, quality, distance)
            // The feed contract ([MovementConfirmer]): every fix that cleared the *label-independent*
            // gates, and only those. A jump-flagged fix is included deliberately — its rejection came
            // from the activity ceiling, which is the very thing the witness exists to second-guess,
            // and withholding it would make the witness inherit that error.
            if (reason != IgnoreReason.ACCURACY && reason != IgnoreReason.NO_GNSS) {
                confirmer.onFix(candidate.timestamp, candidate.latitude, candidate.longitude)
            }
            // The same verdict, folded into the carrier evidence the track is judged by at finish.
            openTrackLabel?.let { label ->
                carrierEvidence.onSample(
                    candidate.timestamp,
                    quality.motion,
                    labelFloor = TrackQuality.footClaimCeiling(label),
                    parkedUnder = if (gate.stillParked) TrackQuality.footClaimCeiling(gate.confirmed) else null,
                    stepsInWindow = readings.steps.countedInWindowTo(fix.elapsedRealtimeMs),
                )
            }
            motion = quality.motion
            val bad = reason != null
            lastFixAccuracyM = candidate.accuracy
            lastFixRejectedByAccuracy = reason == IgnoreReason.ACCURACY
            val point = candidate.copy(
                ignored = bad,
                ignoreReason = reason?.code,
                segmentStart = segStart && !bad,
            )
            // Every fix goes through the accumulator, ignored ones included — it applies the same
            // rule (skip ignored) the finished track is recomputed with.
            accumulator.add(point)
            if (!bad) {
                if (segStart) pendingSegmentStart = false
                accepted++
            }
            batch.add(point)
        }
        return Ingested(batch, motion, accepted)
    }

    /** Whether the open track would clear [thresholds] were it to finish now, before it is settled. */
    fun trackClearsKeepBar(thresholds: KeepRule.Thresholds): Boolean {
        val first = accumulator.firstGood ?: return false
        val last = accumulator.lastGood ?: return false
        val durationSec = (last.timestamp - first.timestamp) / 1000
        return accumulator.stats().keepVerdict(durationSec, thresholds) == KeepRule.Verdict.KEEP
    }

    /** The open track's label, or null with nothing open. */
    val openTrackActivity: ActivityType? get() = openTrackLabel

    /** The next good fix opens a new segment: recording resumed, and nobody watched the gap. */
    fun markSegmentStart() {
        pendingSegmentStart = true
    }

    /**
     * Waiting for a track's first good fix: aggregates start fresh, so a stretch that finds none
     * ends at none of the last track's fixes, and no label is left for the carrier case to judge.
     */
    fun onReady() {
        accumulator = TrackStats.Accumulator(distance)
        openTrackLabel = null
        pendingSegmentStart = false
        lastFixAccuracyM = null
        lastFixRejectedByAccuracy = false
    }

    /**
     * A track opened under [activity], holding [points] already: aggregates over those, and a fresh
     * carrier case.
     */
    fun onTrackOpened(activity: ActivityType, points: List<TrackPoint> = emptyList()) {
        accumulator = TrackStats.Accumulator(distance).apply { points.forEach(::add) }
        openTrackLabel = activity
        carrierEvidence = newCarrierEvidence()
        pendingSegmentStart = false
    }

    /**
     * The open track was relabelled to [activity]. Unlike [onTrackOpened] the aggregates and the
     * carrier case keep counting: the fixes are still that track's, whatever it is now called.
     */
    fun onTrackRelabelled(activity: ActivityType) {
        openTrackLabel = activity
    }

    /**
     * The track closed. Only the pending segment break is dropped: the aggregates and the carrier
     * case are read *after* this by the finish, and [onReady] and [onTrackOpened] are what clear them.
     */
    fun onTrackClosed() {
        pendingSegmentStart = false
    }

    /** What the carrier case renames the open track to, or null — see [CarrierEvidence]. */
    fun renameForOpenTrack(): ActivityType? = openTrackLabel?.let(carrierEvidence::renameFor)

    /** Whether the carrier case built over the open track proves it was not [activity]. */
    fun caseAgainst(activity: ActivityType): Boolean = carrierEvidence.contradicts(activity)

    /** The open track's carrier case so far: ms credited to the body-still channel. */
    val caseStillMs: Long get() = carrierEvidence.bodyStillMs

    /** The open track's carrier case so far: ms credited to the body-moving channel. */
    val caseMovingMs: Long get() = carrierEvidence.bodyMovingMs

    /** The open track's carrier case so far: ms credited to the stepless channel. */
    val caseSteplessMs: Long get() = carrierEvidence.bodySteplessMs

    /** Re-window the witness for a new sampling cadence; see [MovementConfirmer.reshape]. */
    fun reshapeConfirmer(params: MovementConfirmer.Params) = confirmer.reshape(params)

    /** Whether [fix] is backed by a recent real satellite fix — see [GnssSnapshot.backed]. */
    private fun gnssBacked(gnss: GnssState, fix: Fix): Boolean =
        GnssSnapshot.backed(gnss.lastFixElapsedMs, fix.elapsedRealtimeMs, GNSS_FIX_MAX_AGE_MS)

    companion object {
        // A fix counts as GNSS-backed when a satellite fix occurred within this of it. Tunable for
        // field-testing the cross-check against the tunnel/underpass fabrication case; the satellite
        // count that makes a fix count at all is the service's, which owns the callback that counts.
        const val GNSS_FIX_MAX_AGE_MS = 5_000L
    }
}
