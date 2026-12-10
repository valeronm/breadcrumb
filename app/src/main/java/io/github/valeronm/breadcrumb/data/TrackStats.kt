package io.github.valeronm.breadcrumb.data

import io.github.valeronm.breadcrumb.data.db.Track
import io.github.valeronm.breadcrumb.data.db.TrackDao
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackStatsUpdate
import io.github.valeronm.breadcrumb.domain.DistanceFn
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule

/**
 * The one implementation of a track's point walk: distance, counts, endpoints and extent. Its two
 * callers must agree: the recorder accumulates as each fix arrives ([Accumulator]) for the Record
 * card's running total, and the repository folds the *stored* points when a track finishes ([of])
 * onto the track row — the only distance that survives, since the recorder writes none while it
 * records (see [TrackDao]'s observed queries for why). If the walks disagreed, a finished track
 * would contradict the card the user just watched, and a crash-recovered one would be judged on a
 * number the recorder never produced — so [of] is a fold over [Accumulator], not a second walk.
 *
 * The rule: ignored fixes contribute nothing but their count, and every leg between consecutive
 * good fixes is travel, including the one spanning a [TrackPoint.segmentStart] (a stop the track was
 * continued through, or a merge's join). Counting that leg is deliberate: dropping it — nothing was
 * recorded across it — holds for the standstill that ends the stretch but fails whenever the gap
 * outlasted the stop, as
 * Activity Recognition is late to call movement and a reacquiring GPS lands its first fix down the
 * road. Measured over the recorded history, such gaps span everything from a parked phone's drift
 * to vehicle pace over a couple of minutes, so dropping them all discards real travel to avoid
 * counting a little jitter — and nothing teleports: the straight line across a gap already
 * *understates* whatever path connected the two fixes; dropping it understates by the whole leg.
 * The break still separates the path everywhere it is drawn or exported
 * ([io.github.valeronm.breadcrumb.domain.tracks.SegmentBreaks]) — a line the recorder never observed
 * should not be drawn, which is a different question from whether the ground was covered.
 */
object TrackStats {

    /**
     * Bumped whenever this walk would produce different numbers for the same points: the aggregates
     * on a track row are this code's output, so a moved rule leaves every stored track behind it,
     * and nothing re-walks a track whose points haven't changed (the settle sweep skips it; only
     * finish, merge, import or retype re-walks otherwise). [HistorySweeps.stats] re-walks the
     * history when the version it last swept is behind this one, so bumping is part of changing the
     * rule, not a follow-up chore.
     * The same sweep stores each track's stops, so a change to what
     * [io.github.valeronm.breadcrumb.domain.tracks.StopFinder] finds bumps this too.
     * 1 — the leg spanning a [TrackPoint.segmentStart] counts as travel; it used to be dropped.
     * 2 — stops are stored.
     */
    const val RULE_VERSION = 2

    /** Aggregates of one track's points. Endpoints are null for a track with no good points. */
    data class Stats(
        val distanceMeters: Double,
        /** Usable (non-ignored) points. */
        val pointCount: Int,
        /** [io.github.valeronm.breadcrumb.data.db.Track.ignoredCount]. */
        val ignoredCount: Int,
        val startLat: Double?,
        val startLon: Double?,
        val endLat: Double?,
        val endLon: Double?,
        /**
         * Diagonal of the good points' bounding box (meters): a real trip's spread, which GPS jitter
         * can't inflate the way it inflates accumulated distance. Read by the keep rule's extent gate;
         * not stored on the row, unlike the rest. 0 for fewer than two points.
         */
        val extentMeters: Double,
    ) {
        /** Whether [track]'s stored columns already read as these stats — what lets a sweep that
         *  agrees with the rows cost no writes. */
        fun matches(track: Track): Boolean =
            track.distanceMeters == distanceMeters &&
                track.pointCount == pointCount &&
                track.ignoredCount == ignoredCount &&
                track.startLat == startLat &&
                track.startLon == startLon &&
                track.endLat == endLat &&
                track.endLon == endLon

        fun keepVerdict(durationSec: Long, thresholds: KeepRule.Thresholds): KeepRule.Verdict =
            KeepRule.verdict(
                pointCount = pointCount,
                ignoredCount = ignoredCount,
                durationSec = durationSec,
                distanceMeters = distanceMeters,
                thresholds = thresholds,
                extent = { extentMeters },
            )

        /** The row-shaped projection [TrackDao.updateStats] writes: these stats onto [trackId]. */
        fun toUpdate(trackId: Long): TrackStatsUpdate = TrackStatsUpdate(
            id = trackId,
            distanceMeters = distanceMeters,
            pointCount = pointCount,
            ignoredCount = ignoredCount,
            startLat = startLat,
            startLon = startLon,
            endLat = endLat,
            endLon = endLon,
        )
    }

    /** Feeds points in track order, one at a time — the shape the recorder ingests them in. */
    class Accumulator(private val distance: DistanceFn = AndroidDistance) {

        /** The last accepted fix: the recorder's baseline for the jump check and the live readout. */
        var lastGood: TrackPoint? = null
            private set
        var distanceMeters = 0.0
            private set
        var pointCount = 0
            private set

        var firstGood: TrackPoint? = null
            private set

        private var ignoredCount = 0

        // Seeded so the first good point clamps them; stats() zeroes the extent below two points.
        private var minLat = Double.POSITIVE_INFINITY
        private var maxLat = Double.NEGATIVE_INFINITY
        private var minLon = Double.POSITIVE_INFINITY
        private var maxLon = Double.NEGATIVE_INFINITY

        fun add(point: TrackPoint) {
            if (point.ignored) {
                ignoredCount++
                return
            }
            // Every leg between consecutive good fixes counts, the one spanning a segment break
            // included: nothing teleports, so a phone recorded at one fix and then at the next
            // covered the ground between them whether or not the recorder was watching.
            lastGood?.let { distanceMeters += TrackQuality.distanceMeters(it, point, distance) }
            if (firstGood == null) firstGood = point
            minLat = minOf(minLat, point.latitude)
            maxLat = maxOf(maxLat, point.latitude)
            minLon = minOf(minLon, point.longitude)
            maxLon = maxOf(maxLon, point.longitude)
            lastGood = point
            pointCount++
        }

        fun stats(): Stats = Stats(
            distanceMeters = distanceMeters,
            pointCount = pointCount,
            ignoredCount = ignoredCount,
            startLat = firstGood?.latitude,
            startLon = firstGood?.longitude,
            endLat = lastGood?.latitude,
            endLon = lastGood?.longitude,
            extentMeters = if (pointCount < 2) 0.0 else distance.meters(minLat, minLon, maxLat, maxLon),
        )
    }

    /** [points] is *all* of a track's points — good and ignored — in track order (timestamp, id). */
    fun of(points: List<TrackPoint>, distance: DistanceFn = AndroidDistance): Stats =
        Accumulator(distance).apply { points.forEach(::add) }.stats()
}
