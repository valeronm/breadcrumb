package io.github.valeronm.breadcrumb.data

import io.github.valeronm.breadcrumb.data.db.IDS_PER_STATEMENT
import io.github.valeronm.breadcrumb.data.db.Track
import io.github.valeronm.breadcrumb.data.db.TrackDao
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackStop
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.recording.EdgeStayDetector
import io.github.valeronm.breadcrumb.domain.tracks.StopFinder
import io.github.valeronm.breadcrumb.domain.tracks.TrackSettle
import io.github.valeronm.breadcrumb.util.DebugLog

private const val TAG = "Breadcrumb"

/**
 * What a track whose points changed owes its row: the recorder's overrun settled off the path and
 * the clock onto the fixes that survive ([TrackSettle.settle]), then the aggregates those points
 * add up to. Every writer of a stored track's points enters through [settleAndRefresh], and a track
 * with no row yet through [settleForInsert]; what stays with the writer is only whether it owes the
 * derivation a repair. Its writes run inside the caller's transaction.
 */
internal class TrackSettler(private val dao: TrackDao) {

    /** The domain's verdict on a stored track, plus what of it the row didn't already say. */
    class Applied(val settled: TrackSettle.Settled, track: Track, endedAt: Long) {
        val bounds get() = settled.bounds

        val movedStart = bounds.startedAt != track.startedAt
        val movedEnd = bounds.endedAt != endedAt

        /** Whether a *point* changed hands. The aggregates are a function of the points alone, so
         *  recomputing them when this is false writes back what it read. */
        val pointsMoved get() = settled.plan.movesPoints

        /** Whether the rules moved anything — a flag or either bound. False on the re-runs that
         *  agree with the stored rows. */
        val changed get() = pointsMoved || movedStart || movedEnd

        /** The aggregates the settled points add up to — one walk, taken only when asked for, which
         *  is what keeps a sweep that moved nothing from walking every track's points. */
        val stats by lazy(LazyThreadSafetyMode.NONE) { TrackStats.of(settled.points) }
    }

    /**
     * [settleTrack], then the aggregates the surviving points add up to, stored where they could
     * have moved — always where the row's totals cannot be trusted ([totalsStale]), otherwise only
     * where the settle itself moved a point. The derivation is deliberately left to the caller,
     * whose own write may have moved the timeline as much as the settle did; [Applied.changed] says
     * whether the settle did.
     */
    suspend fun settleAndRefresh(
        track: Track,
        endedAt: Long,
        points: List<TrackPoint>,
        totalsStale: Boolean,
    ): Applied {
        val applied = settleTrack(track, endedAt, points)
        if (totalsStale || applied.pointsMoved) {
            refreshStats(track.id, applied.stats)
            refreshStops(track, applied.settled.points)
        }
        return applied
    }

    /**
     * Store a track's aggregates on its row — the only writer of the denormalized columns, so every
     * path that changes a track's points must end here or the timeline shows stale counts. [stats]
     * is walked from *all* of the track's points, ignored ones included, by the caller: every path
     * that ends here has just walked or rewritten them, and none may re-read.
     */
    suspend fun refreshStats(trackId: Long, stats: TrackStats.Stats) {
        dao.updateStats(stats.toUpdate(trackId))
    }

    /**
     * Store the stops [StopFinder] finds in a finished track's settled [points] in place of the
     * ones stored before.
     */
    suspend fun refreshStops(track: Track, points: List<TrackPoint>) = storeStops(track.id, stopsOf(track, points))

    suspend fun storeStops(trackId: Long, stops: List<TrackStop>) {
        dao.deleteStopsFor(trackId)
        dao.insertStops(stops)
    }

    /** [refreshStats] for a row with nothing to settle — still open, or not yet inserted — walked
     *  from [points], which are all of the track's. */
    suspend fun refreshStats(trackId: Long, points: List<TrackPoint>) =
        refreshStats(trackId, TrackStats.of(points))

    /**
     * The settle for a track that has no row yet: the verdict [settleTrack] would write, handed
     * back for the caller to insert with. A track carrying no end — a file's, never one the app
     * finished — settles over an empty window, which moves nothing.
     */
    fun settleForInsert(track: Track, points: List<TrackPoint>): TrackSettle.Settled =
        verdict(track, track.endedAt ?: track.startedAt, points).settled

    /** Whether retyping [track] to [to] changes the tuning the overrun rule runs under. */
    fun tuningChanges(track: Track, to: ActivityType): Boolean =
        EdgeStayDetector.paramsFor(to.name, track.source) !=
            EdgeStayDetector.paramsFor(track.activityType, track.source)

    /**
     * Hand back the jump-flagged fixes the retyped activity's ceiling accepts ([TrackQuality.jumpRestores]),
     * and return the points as their rows now read — or null when the ceiling accepted none, which
     * is how the caller knows nothing moved.
     */
    suspend fun restoreJumps(
        trackId: Long,
        points: List<TrackPoint>,
        activityType: ActivityType,
    ): List<TrackPoint>? {
        val restores = TrackQuality.jumpRestores(points, activityType, AndroidDistance)
        if (restores.isEmpty()) return null
        restores.map { points[it].id }.chunked(IDS_PER_STATEMENT).forEach { dao.clearIgnored(it) }
        DebugLog.i(
            TAG,
            "track $trackId: ${restores.size} jump fixes restored under the " +
                "${activityType.name.lowercase()} ceiling",
        )
        return points.mapIndexed { i, p ->
            if (i in restores) p.copy(ignored = false, ignoreReason = null) else p
        }
    }

    /**
     * Write what [TrackSettle.settle] says a stored track's points and clock should read — the
     * recorder's overrun off the path, and the bounds on the fixes that survive. Nothing is destroyed
     * — the points stay, and a rule that later withdraws a stay hands them straight back, the clock
     * reopening onto them — and it is idempotent, which lets every path that changes a track's
     * points end here. The point flags and both bounds are written, except on a still-open row
     * ([endedAt] is then the proposed end time), where the caller is mid-finish and writes the end
     * itself.
     */
    private suspend fun settleTrack(track: Track, endedAt: Long, points: List<TrackPoint>): Applied {
        val applied = verdict(track, endedAt, points)
        val plan = applied.settled.plan
        // The plan names points by position; these ones came out of the database, so each has a
        // row id to write against.
        for ((reason, indices) in plan.ignore.entries.groupBy({ it.value }, { it.key })) {
            indices.map { points[it].id }.chunked(IDS_PER_STATEMENT).forEach { dao.setIgnored(it, reason.code) }
        }
        plan.restore.map { points[it].id }.chunked(IDS_PER_STATEMENT).forEach { dao.clearIgnored(it) }
        if (applied.movedStart) dao.setStartedAt(track.id, applied.bounds.startedAt)
        // An open row's end is the caller's to write; [endedAt] was only its proposal.
        if (applied.movedEnd && track.endedAt != null) dao.closeTrack(track.id, applied.bounds.endedAt)
        if (plan.movesPoints) {
            val overruns = plan.stays.joinToString { "${it.side.name.lowercase()} overrun of ${it.stayMs / 1000}s" }
            val ignored = plan.ignore.values.groupingBy { it.code }.eachCount()
            DebugLog.i(
                TAG,
                "track ${track.id}: ${overruns.ifEmpty { "no overrun" }}; ignored $ignored, ${plan.restore.size} restored",
            )
        }
        return applied
    }

    companion object {
        /** What [settleTrack] would write, writing nothing — the one place that says which distance
         *  the rules run under. */
        fun verdict(track: Track, endedAt: Long, points: List<TrackPoint>): Applied =
            Applied(TrackSettle.settle(points, track, endedAt, AndroidDistance), track, endedAt)

        /** None for a writer whose fix times are not observed. */
        fun stopsOf(track: Track, points: List<TrackPoint>): List<TrackStop> =
            if (!StopFinder.runsFor(track.source)) {
                emptyList()
            } else {
                StopFinder.find(points, StopFinder.SHIPPED, AndroidDistance).map {
                    TrackStop(
                        trackId = track.id,
                        startTs = it.startTs,
                        endTs = it.endTs,
                        lat = it.center.lat,
                        lon = it.center.lon,
                        spreadM = it.spreadM,
                        slow = StopFinder.Signal.SLOW in it.signals,
                        gap = StopFinder.Signal.GAP in it.signals,
                    )
                }
            }
    }
}
