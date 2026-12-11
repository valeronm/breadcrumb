package io.github.valeronm.breadcrumb.data

import android.content.Context
import androidx.room.withTransaction
import io.github.valeronm.breadcrumb.data.db.AppDatabase
import io.github.valeronm.breadcrumb.data.db.DiscardedSummary
import io.github.valeronm.breadcrumb.data.db.IDS_PER_STATEMENT
import io.github.valeronm.breadcrumb.data.db.NO_TRACK
import io.github.valeronm.breadcrumb.data.db.Track
import io.github.valeronm.breadcrumb.data.db.TrackEndpoints
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackStop
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.data.export.GpxParser
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.EndpointFix
import io.github.valeronm.breadcrumb.domain.places.PlaceClusterer
import io.github.valeronm.breadcrumb.domain.recording.EdgeStayDetector
import io.github.valeronm.breadcrumb.domain.recording.RecordingFixes
import io.github.valeronm.breadcrumb.domain.recording.StitchRule
import io.github.valeronm.breadcrumb.domain.timeline.HiddenStay
import io.github.valeronm.breadcrumb.domain.tracks.DiscardReason
import io.github.valeronm.breadcrumb.domain.tracks.GeoidHeight
import io.github.valeronm.breadcrumb.domain.tracks.IgnoreReason
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.domain.tracks.SeaLevel
import io.github.valeronm.breadcrumb.domain.tracks.SegmentBreaks
import io.github.valeronm.breadcrumb.domain.tracks.StopGroups
import io.github.valeronm.breadcrumb.domain.tracks.TrackBounds
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.domain.tracks.TrackSettle
import io.github.valeronm.breadcrumb.domain.tracks.TrackSplit
import io.github.valeronm.breadcrumb.util.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

private const val TAG = "Breadcrumb"

/** How long soft-deleted tracks stay restorable in Recently deleted before being purged. */
const val DISCARDED_RETENTION_DAYS = 14

/** Safety bound on leading-stray removal per track (real runs are 1, rarely 2). */
private const val MAX_LEADING_STRAYS_DROPPED = 5

/**
 * A track's points, and the slices the track screen draws them in — see
 * [TrackRepository.trackPointsFor], which is the only thing that builds one.
 */
class TrackPoints(
    /** Every point, good and ignored, in order. */
    val all: List<TrackPoint>,
    /** The path itself: the fixes that are part of the journey. */
    val good: List<TrackPoint>,
    /**
     * Bad fixes the recorder rejected ([TrackQuality]), drawn as markers with a legend; never a fix
     * [TrackSettle] flagged.
     */
    val noisy: List<TrackPoint>,
    /** The recorder's overrun at the track's edges, grayed off the ends of the path. */
    val edgeStay: List<TrackPoint>,
    /** [good]'s altitudes as a reader is shown them ([SeaLevel.altitudes]), one per point. */
    val shownAltitudes: List<Double?>,
)

/**
 * The writers of the track tables and the reads the screens make, so callers don't touch Room
 * directly; what a written track owes its row is [TrackSettler]'s, and the versioned walks over
 * the history are [HistorySweeps]'. [db] is a seam: production passes nothing and gets the app's
 * singleton database, tests pass an in-memory one.
 */
class TrackRepository(
    context: Context,
    private val db: AppDatabase = AppDatabase.get(context),
    private val geoid: GeoidHeight = GeoidModel.of(context),
) {

    private val appContext = context.applicationContext
    private val dao = db.trackDao()

    // What every writer of a track's points owes its row — see [TrackSettler]; the writers below
    // decide only whether they owe the derivation a repair as well.
    private val settler = TrackSettler(dao)

    /** The standing, versioned walks over the whole history, run from `App.onCreate`. */
    internal val sweeps = HistorySweeps(db, dao, settler)

    /**
     * The stored stay/place derivation, repaired from inside the transactions that move a track's
     * endpoints. Held here rather than left to a caller because the repair is part of the write:
     * every path below that changes which tracks the timeline holds, or where one begins and ends,
     * owes the derivation either a [DerivationStore.reknit] over the ids it touched or — where the
     * change is historical and out of order — a [DerivationStore.reconcile] with `stale = true`.
     */
    private val derivation = DerivationStore(context, db)

    fun observeSummaries(): Flow<List<TrackSummary>> = dao.observeSummaries()

    /** Soft-deleted tracks with when/why, for the Recently deleted screen. */
    fun observeDiscardedSummaries(): Flow<List<DiscardedSummary>> = dao.observeDiscardedSummaries()

    suspend fun startTrack(activityType: ActivityType, startedAt: Long): Long =
        dao.insertTrack(
            Track(
                activityType = activityType.name,
                startedAt = startedAt,
                source = TrackOrigin.RECORDED.code,
            ),
        )

    /** The track a stretch of movement will record into — see [openOrStitch]. */
    class Resolved(
        val trackId: Long,
        /** When the *row* began, which for a continued track is before the stretch that resumed it. */
        val startedAt: Long,
        /** What to record under: the *row's* label, which a carrier rename may have rewritten. */
        val label: ActivityType,
        /** Whether an existing track was continued, which is what owes the points a segment break. */
        val stitched: Boolean,
        /** The fixes the row already holds, ignored ones included, in track order. */
        val points: List<TrackPoint> = emptyList(),
    )

    /**
     * Give the recorder a track to record into: the one it closed a moment ago, or a new one.
     *
     * A stop closes for real, so nothing in the recorder remembers a track it might continue — this
     * asks the stored history instead ([StitchRule]). The read and the write are one transaction
     * because the timeline's own mutations run off a different dispatcher.
     *
     * [startedAt] is when the stretch opened, and doubles as the clock the stitch window is measured
     * against — they are the same instant, and taking one of them keeps the two from disagreeing.
     */
    suspend fun openOrStitch(
        activityType: ActivityType,
        startedAt: Long,
        stitchWindowMs: Long,
    ): Resolved = db.withTransaction {
        val newest = dao.newestFixTrack()
        val label = newest?.let {
            StitchRule.continuedLabel(it.track, it.lastFixAt, activityType, startedAt, stitchWindowMs)
        }
        if (newest == null || label == null) {
            return@withTransaction Resolved(
                startTrack(activityType, startedAt),
                startedAt,
                activityType,
                stitched = false,
            )
        }
        val last = newest.track
        dao.reopenTrack(last.id)
        // Read off the snapshot taken before the write: a kept track leaves the timeline and owes
        // the repair, a discarded one was never on it.
        if (last.discardedAt == null) derivation.reknit(listOf(last.id))
        Resolved(last.id, last.startedAt, label, stitched = true, points = dao.allPointsFor(last.id))
    }

    suspend fun addPoints(points: List<TrackPoint>) = dao.insertPoints(points)

    class GpxImportCounts(val imported: Int, val duplicates: Int, val overlapping: Int)

    /**
     * Inserts parsed GPX tracks; keep thresholds do NOT apply — an explicit import is kept as-is. A
     * track already holding fixes at both ends of the file's span is skipped as a duplicate
     * (re-importing the same file, or our own export back), one merely intersecting an existing span
     * as overlapping: two paths over one period double-count its stats and leave stay derivation
     * reconciling parallel journeys. Each track is checked, inserted and finalized in one transaction, so
     * later tracks in a file are checked against the ones before them and a crash mid-file commits no
     * row without its aggregates.
     */
    suspend fun importTracks(tracks: List<GpxParser.ImportableTrack>): GpxImportCounts {
        var imported = 0
        var duplicates = 0
        var overlapping = 0
        for (track in tracks) {
            val refused = db.withTransaction {
                if (dao.countTracksSpanning(track.startedAt, track.endedAt, NO_TRACK) > 0) {
                    return@withTransaction GpxRefusal.DUPLICATE
                }
                if (dao.countTracksOverlapping(track.startedAt, track.endedAt, NO_TRACK) > 0) {
                    return@withTransaction GpxRefusal.OVERLAPPING
                }
                val id = dao.insertTrack(
                    Track(
                        activityType = track.activityTypeName,
                        startedAt = track.startedAt,
                        endedAt = track.endedAt,
                        source = TrackOrigin.IMPORTED.code,
                    ),
                )
                dao.insertPoints(track.points.map { it.copy(trackId = id) })
                // Aggregates come from the points we just stored, not from the GPX header: the two
                // agree for our own exports, and for a foreign file the points are the truth.
                finalizeImportedTrack(id)
                null
            }
            when (refused) {
                GpxRefusal.DUPLICATE -> duplicates++
                GpxRefusal.OVERLAPPING -> overlapping++
                null -> imported++
            }
        }
        if (tracks.isNotEmpty()) {
            DebugLog.i(
                TAG,
                "gpx import: $imported tracks added, $duplicates duplicates skipped, " +
                    "$overlapping overlapping skipped",
            )
        }
        // A whole derivation, not a seam per track: an import lands historical tracks in whatever
        // order the file holds them, and a repair around one of them assumes the stretch it reaches
        // is otherwise settled.
        if (imported > 0) derivation.reconcile(stale = true)
        return GpxImportCounts(imported, duplicates, overlapping)
    }

    private enum class GpxRefusal { DUPLICATE, OVERLAPPING }

    /**
     * Inserts the trips of [batch] whose span ([span]) no kept track overlaps, in one transaction with what [build]
     * writes for them, so the check and the insert read one history. [build] writes what the free trips
     * need, such as the places their ends are stated to, and returns their rows. Returns the trips found taken.
     */
    suspend fun <T> insertWhereFree(
        batch: List<T>,
        span: (T) -> Pair<Long, Long>,
        build: suspend (free: List<T>) -> List<Pair<Track, List<TrackPoint>>>,
    ): List<T> = db.withTransaction {
        val (taken, free) = batch.partition { span(it).let { (from, to) -> periodTaken(from, to) } }
        if (free.isNotEmpty()) insertBackupTracks(build(free))
        taken
    }

    /** One typed end of a manual track — where the user says the leg began or ended, and when. */
    class ManualEnd(val at: Coordinate, val timestampMs: Long)

    sealed class ManualTrackResult {
        class Saved(val trackId: Long) : ManualTrackResult()

        /** The span intersects an existing track's fixes — refused, the same rule as a GPX
         *  overlap: two paths over one period double-count stats and leave stay derivation
         *  reconciling parallel journeys. */
        object Overlapping : ManualTrackResult()

        /** The row an edit named is gone, or was never a manual one — nothing was written. Only an
         *  edit can meet this; the screen offering one has to say so rather than close on silence. */
        object NotEditable : ManualTrackResult()
    }

    /**
     * Inserts a track the user typed in: two ends, two times, and between them [path], a router's
     * road shape or nothing. Keep thresholds deliberately do NOT apply, like [importTracks] — an
     * explicit entry is kept as-is, and the two-point purge floor ([KeepRule]) would otherwise
     * delete every manual track on arrival.
     */
    suspend fun insertManualTrack(
        activityType: ActivityType,
        origin: ManualEnd,
        destination: ManualEnd,
        path: List<Coordinate> = emptyList(),
    ): ManualTrackResult {
        val result = db.withTransaction {
            if (spanTaken(origin.timestampMs, destination.timestampMs, NO_TRACK)) {
                return@withTransaction ManualTrackResult.Overlapping
            }
            val id = dao.insertTrack(
                Track(
                    activityType = activityType.name,
                    startedAt = origin.timestampMs,
                    endedAt = destination.timestampMs,
                    source = TrackOrigin.MANUAL.code,
                ),
            )
            dao.insertPoints(manualPoints(id, origin, destination, path))
            finalizeManualTrack(id)
            ManualTrackResult.Saved(id)
        }
        if (result is ManualTrackResult.Saved) DebugLog.i(TAG, "manual track: ${activityType.name} inserted as #${result.trackId}")
        return result
    }

    /**
     * Rewrites a manual track to what the user now says it was — type, both ends, both times — in
     * place, keeping its id. **Only a manual row may be rewritten**: every other track's points are
     * a measurement or a file's, and this replaces them outright.
     *
     * The row is excluded from its own overlap check ([TrackDao.countTracksSpanning]); the fixes it
     * would collide with are the ones being replaced. Nothing else here differs from an insert, the
     * finalize pass included — the aggregates and the overrun verdict are functions of the points,
     * and these are new points.
     */
    suspend fun updateManualTrack(
        trackId: Long,
        activityType: ActivityType,
        origin: ManualEnd,
        destination: ManualEnd,
        path: List<Coordinate> = emptyList(),
    ): ManualTrackResult {
        val result = db.withTransaction {
            val existing = dao.track(trackId)
            if (existing == null || TrackOrigin.fromCode(existing.source) != TrackOrigin.MANUAL) {
                return@withTransaction ManualTrackResult.NotEditable
            }
            if (spanTaken(origin.timestampMs, destination.timestampMs, trackId)) {
                return@withTransaction ManualTrackResult.Overlapping
            }
            dao.deletePointsFor(trackId)
            dao.insertPoints(manualPoints(trackId, origin, destination, path))
            dao.setManualTrack(
                trackId, activityType.name, origin.timestampMs, destination.timestampMs,
            )
            finalizeManualTrack(trackId)
            ManualTrackResult.Saved(trackId)
        }
        if (result is ManualTrackResult.Saved) DebugLog.i(TAG, "manual track: #$trackId rewritten as ${activityType.name}")
        return result
    }

    /**
     * The finalize an entered trip gets: the aggregates, then the derivation repaired around it.
     * Runs inside the caller's transaction (Room's are re-entrant), so the row, its aggregates and
     * the stays either side of it commit together. [importTracks] does not use it: a whole file
     * answers with one reconciliation over the history at the end rather than a seam per track.
     */
    private suspend fun finalizeManualTrack(trackId: Long) {
        finalizeImportedTrack(trackId)
        derivation.reknit(listOf(trackId))
    }

    private suspend fun spanTaken(from: Long, to: Long, exceptTrackId: Long): Boolean =
        dao.countTracksSpanning(from, to, exceptTrackId) > 0 ||
            dao.countTracksOverlapping(from, to, exceptTrackId) > 0

    /**
     * A manual track's fixes: its two ends, with [path] timed between them ([ManualPath]). The ends
     * are stamped exactly at the row's own bounds, because [TrackBounds] then derives those same
     * bounds back from them: a fix stamped anywhere else would move the clock away from what the
     * user typed — which is why insert and rewrite build them in one place.
     */
    private fun manualPoints(trackId: Long, origin: ManualEnd, destination: ManualEnd, path: List<Coordinate>) =
        ManualPath.fixes(
            ManualPath.Fix(origin.at, origin.timestampMs),
            ManualPath.Fix(destination.at, destination.timestampMs),
            path,
            AndroidDistance,
        ).map { fix ->
            TrackPoint(
                trackId = trackId,
                latitude = fix.at.lat,
                longitude = fix.at.lon,
                altitude = null,
                accuracy = null,
                speed = null,
                bearing = null,
                timestamp = fix.timestampMs,
                segmentStart = false,
            )
        }

    /** The stored stops of kept tracks, grouped ([StopGroups]). */
    suspend fun stopGroups(): List<StopGroups.Group> {
        val members = dao.keptStops().map {
            val stop = it.stop
            StopGroups.Member(stop.trackId, stop.startTs, Coordinate(stop.lat, stop.lon), ActivityType.ofName(it.activityType))
        }
        return StopGroups.of(members, AndroidDistance)
    }

    /** Track [trackId]'s stored stops, in time order; none while it is open. */
    suspend fun stopsFor(trackId: Long): List<TrackStop> = dao.stopsFor(trackId)

    /**
     * Inserts a batch of backup tracks, points and all, under fresh ids in one transaction, so a
     * 3000-track restore commits (and wakes the observed timeline queries) dozens of times, not
     * thousands. No keep thresholds and no duplicate check: a restore targets an empty app (the UI
     * only offers it there).
     */
    suspend fun insertBackupTracks(batch: List<Pair<Track, List<TrackPoint>>>) {
        db.withTransaction {
            for ((track, points) in batch) {
                // Which fixes are the recorder's overrun, and where the clock sits over what
                // remains, are this code's verdicts rather than properties of the track — the rules
                // live here, not in the file, and a file written by older ones (or none) would
                // restore as-is until the next version bump swept it; so both are re-derived off the
                // in-memory points and applied before they are stored. The plan names points by
                // position, the only handle a restore has: the backup format stores no point ids,
                // so every parsed point carries id 0.
                val settled = settler.settleForInsert(track, points)
                val id = dao.insertTrack(
                    track.copy(
                        id = 0,
                        startedAt = settled.bounds.startedAt,
                        endedAt = if (track.endedAt == null) null else settled.bounds.endedAt,
                    ),
                )
                // Recounted from the restored fixes, through the one writer of those columns:
                // an aggregate on a track row is this code's answer about the points it holds,
                // never a file's, the same rule the GPX import states.
                settler.refreshStats(id, settled.points)
                if (track.endedAt != null) settler.refreshStops(track.copy(id = id), settled.points)
                dao.insertPoints(settled.points.map { it.copy(id = 0, trackId = id) })
            }
        }
    }

    /**
     * Reassign a finished track's activity (misdetected, or an imported GPX without a type). The
     * activity feeds two stored verdicts, both re-derived here rather than left for a sweep that may
     * be releases away: it chooses the overrun detector's tuning ([EdgeStayDetector.paramsFor]), so
     * a reassignment across the foot/vehicle line would leave the stored overrun as the *other* rule
     * found it; and it sets the jump ceiling ([TrackQuality.jumpCeiling]), so a drive Activity
     * Recognition took for walking arrives judged against a pedestrian's, most of its path rejected
     * as teleports — correcting the activity says that ceiling was wrong, and
     * [TrackQuality.jumpRestores] hands those fixes back, only ever back, never the reverse. Both
     * questions are asked of the derived values rather than of the group, so a third set of params
     * or ceiling needs no edit here; when neither moved, the retype is the plain column write it
     * always was. An open track is left to the recorder, which is still gating its fixes on the
     * activity it detects and settles the edges when it finishes.
     */
    suspend fun setActivityType(trackId: Long, activityType: ActivityType) {
        db.withTransaction {
            val track = dao.track(trackId) ?: return@withTransaction
            val retuned = settler.tuningChanges(track, to = activityType)
            // An unreadable stored activity has no ceiling to compare against, so nothing is withdrawn.
            val wasType = ActivityType.ofName(track.activityType)
            val raised = wasType != null &&
                TrackQuality.jumpCeiling(activityType) > TrackQuality.jumpCeiling(wasType)
            // The label decides the ceiling every arriving fix is gated on, so a row the recorder
            // has reopened must be refused before the write, not after it.
            val endedAt = track.endedAt ?: return@withTransaction
            dao.setActivityType(trackId, activityType.name)
            if (!retuned && !raised) return@withTransaction
            val retyped = track.copy(activityType = activityType.name)
            val stored = dao.allPointsFor(trackId)
            val restored = if (raised) settler.restoreJumps(trackId, stored, activityType) else null
            val jumpsRestored = restored != null
            // Run unconditionally once either rule is in play: restoring a fix moves the first or
            // last *good* point, which is where the overrun rule takes its bearings from.
            val applied = settler.settleAndRefresh(retyped, endedAt, restored ?: stored, totalsStale = jumpsRestored)
            // Not the free column write it looks like: either rule moves the track's bounds and
            // its first and last good coordinates, which are the whole of what a stay is derived
            // from. A retype that moved neither leaves the derivation alone.
            if (jumpsRestored || applied.changed) derivation.reknit(listOf(trackId))
        }
    }

    /**
     * The keep/discard/purge decision for a finished track. The rule itself lives in [KeepRule];
     * [stats] is the freshly recomputed aggregate, not the row — an open track's stored distance is
     * stale by design (the recorder doesn't write it per fix), so judging a crash-recovered track
     * on the row would discard real tracks as zero-length.
     */
    private fun keepVerdict(track: Track, startedAt: Long, endedAt: Long, stats: TrackStats.Stats): KeepRule.Verdict {
        val judged = keepVerdictOf(startedAt, endedAt, stats)
        val thresholds = judged.thresholds
        DebugLog.i(
            TAG,
            "track ${track.id} (${track.activityType}): ${stats.pointCount} pts, " +
                "${stats.distanceMeters.toInt()} m, ${judged.durationSec}s vs min " +
                "${thresholds.minLengthM} m / ${thresholds.minDurationSec}s" +
                (if (thresholds.minExtentM > 0) " / extent ${thresholds.minExtentM} m" else "") +
                " -> ${judged.verdict.name.lowercase()}",
        )
        return judged.verdict
    }

    private class KeepJudgement(val verdict: KeepRule.Verdict, val durationSec: Long, val thresholds: KeepRule.Thresholds)

    /** [keepVerdict]'s judgement without its log line, which records only the decisions written. */
    private fun keepVerdictOf(startedAt: Long, endedAt: Long, stats: TrackStats.Stats): KeepJudgement {
        val durationSec = (endedAt - startedAt) / 1000
        val thresholds = Settings.keepThresholds(appContext)
        return KeepJudgement(stats.keepVerdict(durationSec, thresholds), durationSec, thresholds)
    }

    /**
     * Closes a track, soft-deleting it instead if too short to be meaningful. Discarded tracks keep
     * their rows/points (excluded from the UI, stats, stays, and export) so the keep-thresholds can
     * be tuned against real data — except a track of [KeepRule.PURGE_MAX_POINTS] or fewer points in
     * total (good + ignored), hard-deleted outright: empty of information, nothing to review either.
     */
    private suspend fun closeOrDelete(track: Track, endedAt: Long, renameTo: ActivityType? = null) = db.withTransaction {
        // The carrier rename runs first, inside the finish transaction, so everything after — jump
        // restores, edge stays, stats, keep verdict — judges the track the witness proved, not the
        // label detection guessed. Which labels rename, and to what, is the domain's decision
        // (CarrierEvidence.renameFor); this only applies it. A later manual retype is the last word, as
        // everywhere, and this runs before the track is ever user-visible as finished, so the two cannot fight.
        val relabel = renameTo?.takeIf { it.name != track.activityType }
        if (relabel != null) {
            dao.setActivityType(track.id, relabel.name)
            DebugLog.i(TAG, "track ${track.id}: carrier evidence proven — finishing as ${relabel.name}")
        }
        val closing = if (relabel != null) track.copy(activityType = relabel.name) else track
        val stored = dao.allPointsFor(track.id)
        // The rename target's ceiling outranks the foot label's by construction, so the warm-up
        // fixes rejected before the confirmer had evidence come back here. Asked of the verdict and
        // not of [relabel]: a track closes once per stretch of movement, so by the second close the
        // column already reads the renamed label, and the fixes recorded since would keep the foot
        // ceiling's rejections with nothing left to hand them back.
        val points = renameTo?.let { settler.restoreJumps(track.id, stored, it) } ?: stored
        // Finishing is where the track's aggregates are computed for the first time — the recorder
        // writes none of them while it records — and where the recorder's overrun is taken off the
        // path. The overrun comes off *before* the keep verdict deliberately: a track is judged on
        // the journey it recorded, not on the minutes it spent parked at the end of it.
        val applied = settler.settleAndRefresh(closing, endedAt, points, totalsStale = true)
        when (keepVerdict(closing, applied.bounds.startedAt, applied.bounds.endedAt, applied.stats)) {
            // The only verdict that puts the track on the timeline, and so the only one the
            // derivation has anything to say about: an open track was never in it, and one
            // discarded or purged at birth never enters.
            KeepRule.Verdict.KEEP -> {
                dao.closeTrack(track.id, applied.bounds.endedAt)
                derivation.reknit(listOf(track.id))
            }

            KeepRule.Verdict.DISCARD -> dao.discardTrack(
                track.id,
                endedAt = applied.bounds.endedAt,
                discardedAt = endedAt,
                reason = DiscardReason.FILTERED.code,
            )

            KeepRule.Verdict.PURGE -> dao.purgeTrack(track.id)
        }
    }

    /**
     * [renameTo] is the carrier-evidence verdict, decided in the domain (`CarrierEvidence.renameFor`:
     * a proven carried journey on a foot label renames to UNKNOWN, "Moving") — this layer only
     * applies it, inside the finish transaction, with the warm-up jump flags restored under the new
     * label's ceiling. Null, the default and what every evidence-less path passes, leaves the finish
     * untouched by the evidence channel.
     */
    suspend fun finishTrack(trackId: Long, endedAt: Long, renameTo: ActivityType? = null) {
        val track = dao.track(trackId) ?: return
        closeOrDelete(track, endedAt, renameTo)
    }

    /**
     * The recorder naming the track it is still writing into — the column alone, since the finish
     * settles edges, ceilings and aggregates off whatever label it finds; [setActivityType] is the
     * other half, for a row that has finished.
     */
    suspend fun relabelOpenTrack(trackId: Long, activityType: ActivityType) {
        dao.setOpenTrackActivityType(trackId, activityType.name)
    }

    /**
     * User-initiated delete is a soft delete: the track moves to Recently deleted (restorable)
     * and is only hard-deleted by [purgeOldDiscarded] after the retention window.
     */
    suspend fun deleteTrack(trackId: Long): Boolean = deleteTracks(listOf(trackId))

    /** Deletes those of [trackIds] that are settled, as one write; false when none was. */
    suspend fun deleteTracks(trackIds: List<Long>): Boolean =
        db.withTransaction {
            val settled = trackIds.filter { closedTrack(it) != null }
            if (settled.isEmpty()) return@withTransaction false
            val now = System.currentTimeMillis()
            for (id in settled) dao.setDiscarded(id, now, DiscardReason.DELETED.code)
            derivation.reknit(settled)
            true
        }

    /**
     * A settled track, or null — which absent and being-recorded-into both are. A stop closes its
     * track, so a row the timeline is showing can go live again under the reader's finger, and a
     * mutation landing then would write over fixes still arriving. The surfaces don't offer those
     * actions on the recording track; this is the backstop for the moment between.
     */
    private suspend fun closedTrack(trackId: Long): Track? =
        dao.track(trackId)?.takeIf { it.endedAt != null }

    /**
     * Bring a discarded track back to the timeline (undoes a delete/discard within retention).
     * False when the track overlaps one already there, which leaves it discarded.
     */
    suspend fun restoreTrack(trackId: Long): Boolean = restoreTracks(listOf(trackId))

    /** [restoreTrack] for several tracks as one write: false when one overlaps, and then none is restored. */
    suspend fun restoreTracks(trackIds: List<Long>): Boolean = db.withTransaction {
        // Reopening clears the discard columns, so a discarded row is never the one the recorder holds.
        val tracks = trackIds.mapNotNull { id -> dao.track(id)?.takeIf { it.discardedAt != null } }
        if (tracks.any { spanTaken(it.startedAt, checkNotNull(it.endedAt), it.id) }) return@withTransaction false
        if (tracks.isEmpty()) return@withTransaction true
        for (track in tracks) dao.restoreTrack(track.id)
        derivation.reknit(tracks.map { it.id })
        true
    }

    suspend fun hasKeptTracks(): Boolean = dao.hasKeptTracks()

    suspend fun periodTaken(startMs: Long, endMs: Long): Boolean =
        dao.countTracksOverlapping(startMs, endMs, NO_TRACK) > 0

    fun observeHasKeptTracks(): Flow<Boolean> = dao.observeHasKeptTracks()

    fun observeAnyRows(): Flow<Boolean> = dao.observeAnyRows()

    suspend fun clearHistory() = withContext(Dispatchers.IO) { db.clearHistory() }

    /** Hard-delete what sits in Recently deleted, up to and including the row discarded at
     *  [through] — the bound the caller measured, rows being discarded while it decides. */
    suspend fun purgeDiscarded(through: Long) {
        val purged = dao.purgeDiscardedThrough(through)
        if (purged > 0) DebugLog.i(TAG, "cleared $purged track(s) from Recently deleted")
    }

    /**
     * Close the short stay between [earlierId] and [laterId]: a NEW track spans both (points copied
     * in order, a segment break marking the join) and the originals move to discarded — reviewable
     * and restorable from Settings → Recently deleted until the retention purge, not destroyed. The
     * derived stay disappears because the discarded originals leave the timeline. Returns the merged
     * track's id (null if either original is gone), which [unmergeTracks] needs to undo it.
     */
    suspend fun mergeTracks(earlierId: Long, laterId: Long): Long? {
        return db.withTransaction {
            val earlier = closedTrack(earlierId) ?: return@withTransaction null
            val later = closedTrack(laterId) ?: return@withTransaction null
            // The merged row copies these two columns from one side, so [TrackMerge.plan]'s
            // refusals are re-checked against the rows as they are now, not as the offer saw them.
            if (earlier.activityType != later.activityType || earlier.source != later.source) {
                return@withTransaction null
            }
            val mergedId = dao.insertTrack(
                Track(
                    activityType = earlier.activityType,
                    startedAt = earlier.startedAt,
                    endedAt = later.endedAt,
                    source = earlier.source,
                    startPlaceId = earlier.startPlaceId,
                    endPlaceId = later.endPlaceId,
                    hidesStayBefore = earlier.hidesStayBefore,
                    hidesStayAfter = later.hidesStayAfter,
                ),
            )
            dao.copyPointsInto(mergedId, earlierId)
            dao.copyPointsInto(mergedId, laterId)
            dao.firstPointAtOrAfter(mergedId, later.startedAt)?.let { dao.markSegmentStart(it) }
            // The originals' flags come along with their points, and the run through the rule below
            // settles them: the outer edges are re-derived, and the earlier track's overrun — now
            // buried mid-track, where no edge rule reaches it — is handed back to the path, which
            // is the merged track's own way through the stop it drove on from.
            val merged = dao.track(mergedId)!!
            // Recomputed, not summed: the merged track is one journey, so the ground between the
            // two halves counts like any other leg — a sum of the originals would leave it out.
            settler.settleAndRefresh(merged, merged.endedAt!!, dao.allPointsFor(mergedId), totalsStale = true)
            val now = System.currentTimeMillis()
            dao.setDiscarded(earlierId, now, DiscardReason.MERGED.code)
            dao.setDiscarded(laterId, now, DiscardReason.MERGED.code)
            derivation.reknit(listOf(mergedId, earlierId, laterId))
            mergedId
        }
    }

    /**
     * Hide each of [stays], stated on both facing ends, as one write. Returns those it hid: a stay
     * is left out, writing nothing, where either track is gone or another kept track lies between
     * them.
     */
    suspend fun hideStays(stays: List<HiddenStay>): List<HiddenStay> = db.withTransaction {
        stays.filter { hideable(it) }.onEach { stateHidden(it, hidden = true) }
    }

    private suspend fun hideable(stay: HiddenStay): Boolean {
        val before = closedTrack(stay.beforeId)?.takeIf { it.discardedAt == null } ?: return false
        return dao.keptTrackAfter(before.startedAt, listOf(stay.beforeId))?.id == stay.afterId
    }

    /** Undo a [hideStays]. */
    suspend fun unhideStays(stays: List<HiddenStay>) = db.withTransaction {
        for (stay in stays) stateHidden(stay, hidden = false)
    }

    private suspend fun stateHidden(stay: HiddenStay, hidden: Boolean) {
        dao.hideStayAfter(stay.beforeId, hidden)
        dao.hideStayBefore(stay.afterId, hidden)
        derivation.reknit(listOf(stay.beforeId, stay.afterId))
    }

    /**
     * The kept track ends stated to [here] and to any of [elsewhere], as coordinates — the stored
     * derivation files each under its place, and records only where it was.
     */
    suspend fun statedEnds(here: Long?, elsewhere: List<Long>): PlaceClusterer.Stated {
        val ids = listOfNotNull(here) + elsewhere
        // Chunked because nothing bounds how many places sit around one; halved because the query
        // binds the list twice. Keyed by track, since one stated at both ends can be in two chunks.
        val rows = HashMap<Long, TrackEndpoints>()
        for (chunk in ids.chunked(IDS_PER_STATEMENT / 2)) {
            for (track in dao.statedTo(chunk)) rows[track.id] = track
        }
        val wanted = elsewhere.toHashSet()
        val atHere = mutableListOf<EndpointFix>()
        val atElsewhere = mutableListOf<EndpointFix>()
        fun file(placeId: Long?, lat: Double?, lon: Double?, isStart: Boolean) {
            if (lat == null || lon == null) return
            when (placeId) {
                here -> atHere += EndpointFix(Coordinate(lat, lon), isStart)
                in wanted -> atElsewhere += EndpointFix(Coordinate(lat, lon), isStart)
            }
        }
        for (track in rows.values) {
            file(track.startPlaceId, track.startLat, track.startLon, isStart = true)
            file(track.endPlaceId, track.endLat, track.endLon, isStart = false)
        }
        return PlaceClusterer.Stated(atHere, atElsewhere)
    }

    /** What a [splitTrack] did, and all [unsplitTracks] needs to take it back. */
    data class Split(
        /** The new track that took everything from the cut onwards; the original row is the first
         *  half, keeping its id, even where a trim discarded it. */
        val secondId: Long,
        /** One half was discarded, which makes the cut a trim. */
        val trimmed: Boolean,
    )

    /** One half of a cut as [splitTrack] leaves it: settled, counted and judged by the keep rule. */
    data class SplitHalf(
        val startedAt: Long,
        val endedAt: Long,
        val goodPoints: Int,
        val distanceMeters: Double,
        val kept: Boolean,
    )

    data class SplitPreview(val plan: TrackSplit.Plan, val first: SplitHalf, val second: SplitHalf) {
        /** Exactly one half stays: the cut trims the trip. */
        val trims: Boolean get() = first.kept != second.kept

        /** Neither half would stay on the timeline: [splitTrack] refuses, deleting the trip being that action. */
        val dropsBoth: Boolean get() = !first.kept && !second.kept
    }

    /**
     * What [splitTrack] at [atTs] would leave, computed by the function the split writes from, so a
     * confirmation shows what lands. [points] are the track's, good and ignored, as the caller already
     * holds them — the write re-reads its own. Null where [splitTrack] would refuse for any reason
     * other than [SplitPreview.dropsBoth].
     */
    suspend fun previewSplit(trackId: Long, atTs: Long, points: List<TrackPoint>): SplitPreview? {
        val track = closedTrack(trackId) ?: return null
        return withContext(Dispatchers.Default) { previewOf(track, points, atTs) }
    }

    private fun previewOf(track: Track, points: List<TrackPoint>, atTs: Long): SplitPreview? {
        if (!TrackSplit.cuttable(track.source)) return null
        val endedAt = track.endedAt ?: return null
        val plan = TrackSplit.plan(points, atTs) ?: return null
        val (before, after) = points.partition { it.timestamp < atTs }
        return SplitPreview(
            plan = plan,
            first = halfOf(firstRowOf(track, plan), before),
            second = halfOf(secondRowOf(track, plan, endedAt), after),
        )
    }

    /** Settled as [TrackSettler.settleAndRefresh] will settle the stored half, and judged as a finish is. */
    private fun halfOf(half: Track, points: List<TrackPoint>): SplitHalf {
        val settled = settler.settleForInsert(half, points)
        val span = settled.bounds
        val stats = TrackStats.of(settled.points)
        val kept = keepVerdictOf(span.startedAt, span.endedAt, stats).verdict == KeepRule.Verdict.KEEP
        return SplitHalf(span.startedAt, span.endedAt, stats.pointCount, stats.distanceMeters, kept)
    }

    // Nothing states where the cut was.
    private fun firstRowOf(track: Track, plan: TrackSplit.Plan) =
        track.copy(endedAt = plan.firstEndTs, endPlaceId = null, hidesStayAfter = false)

    private fun secondRowOf(track: Track, plan: TrackSplit.Plan, endedAt: Long) = Track(
        activityType = track.activityType,
        startedAt = plan.secondStartTs,
        endedAt = endedAt,
        // The half is the same recording, cut: a split never introduces a writer.
        source = track.source,
        endPlaceId = track.endPlaceId,
        hidesStayAfter = track.hidesStayAfter,
    )

    /**
     * Cut one track in two at [atTs] — the user's own split, for a journey the recorder never broke.
     * The original row *becomes* the first half, keeping its id and start with its end pulled back to
     * the cut; everything from [atTs] onwards is rehomed onto one new track — *reassigned*, not
     * copied, deliberately unlike [mergeTracks]. A merge must copy and leave its originals in
     * Recently deleted (two rows become one; the originals are the only record of the pair), but a
     * split's fixes all survive on one row or the other, so a copied original would be a redundant
     * third row over a period two live tracks already cover — and restoring it (offered for
     * everything on that screen) would lay a duplicate journey over both halves. [unsplitTracks]
     * hands the fixes straight back.
     *
     * Each half is judged as [previewSplit] judged it, by the keep rule a finish uses: one that fails
     * it is discarded at the cut rather than purged, so the undo has a row to bring back — a cut near
     * an end is a trim. It is discarded as [DiscardReason.DELETED] because a return inside the stitch
     * window may reopen only a [DiscardReason.FILTERED] discard ([StitchRule]), which would put the
     * piece the user cut off back on the track. A segment break deliberately isn't marked: a break says
     * the recorder wasn't watching across a leg ([SegmentBreaks]), but here there is no leg — the
     * fixes either side of the cut land on different tracks, and that inter-track gap is exactly
     * what puts the stop on the timeline. Both halves do go through the overrun rule, so a cut at a
     * stop comes out right: each half's new inner edge runs into the stop and its fixes are flagged
     * [IgnoreReason.EDGE_STAY] there rather than dragging the line across the parked minutes —
     * asymmetrically, as [EdgeStayDetector] finds a stay of about a minute at a track's end but
     * needs several times that at its start, so a cut through a brief stop comes off the arrival
     * side while the departure side keeps its parked head on the path. Returns null — writing
     * nothing — if the track is gone, still recording, not [TrackSplit.cuttable], has no fix on one
     * side of the cut, or would lose both halves.
     */
    suspend fun splitTrack(trackId: Long, atTs: Long): Split? {
        return db.withTransaction {
            // An open track is still growing the edge the rule would cut.
            val track = closedTrack(trackId) ?: return@withTransaction null
            val endedAt = track.endedAt ?: return@withTransaction null
            val points = dao.allPointsFor(trackId)
            val preview = previewOf(track, points, atTs) ?: return@withTransaction null
            if (preview.dropsBoth) return@withTransaction null
            val plan = preview.plan
            val (before, after) = points.partition { it.timestamp < atTs }

            // Each half keeps the original's outer bound and takes the raw fix at the cut as its
            // inner one; settleAndRefresh below settles all four against the fixes each half keeps.
            // Built once and re-read below with its id: a second description of the same row could
            // disagree with this one, and `track.copy` would quietly carry the first half's
            // aggregates onto it — numbers that are not this row's and that nothing would contradict.
            val secondRow = secondRowOf(track, plan, endedAt)
            val secondId = dao.insertTrack(secondRow)
            dao.movePointsFrom(secondId, trackId, atTs)
            dao.closeTrackWithEnd(trackId, plan.firstEndTs, endPlaceId = null, hidesStayAfter = false)
            // The points are the lists already in hand: the move rewrote one column and left every
            // row id, timestamp and flag alone, so re-reading them would buy nothing.
            val first = firstRowOf(track, plan)
            val second = secondRow.copy(id = secondId)
            // Recomputed per half, not divided: each is its own journey now.
            settler.settleAndRefresh(first, plan.firstEndTs, before, totalsStale = true)
            settler.settleAndRefresh(second, endedAt, after, totalsStale = true)
            val now = System.currentTimeMillis()
            if (!preview.first.kept) dao.setDiscarded(trackId, now, DiscardReason.DELETED.code)
            if (!preview.second.kept) dao.setDiscarded(secondId, now, DiscardReason.DELETED.code)
            derivation.reknit(listOf(trackId, secondId))
            DebugLog.i(
                TAG,
                "track $trackId split at $atTs: ${before.size} points stay, " +
                    "${after.size} moved to new track $secondId" +
                    if (preview.trims) ", track ${if (preview.first.kept) secondId else trackId} discarded" else "",
            )
            Split(secondId = secondId, trimmed = preview.trims)
        }
    }

    /**
     * Undo a [splitTrack]: the second half's fixes go back onto [originalId], its now-empty row is
     * dropped, and the reunited track is re-derived — an exact inverse, since the overrun rule reads
     * the raw recording rather than its own output, so the pre-cut flags and bounds come back. The
     * reunited end is the later half's end, and the row holding it is the second half's until it is
     * purged — so it is read there rather than carried through the undo, where it would be a
     * snapshot taken before a sweep the snackbar can easily outlive.
     */
    suspend fun unsplitTracks(originalId: Long, split: Split) {
        db.withTransaction {
            val original = dao.track(originalId) ?: return@withTransaction
            // A second tap of the same undo has nothing left to take back; [closedTrack] also refuses
            // a later half reopened by a return within the stitch window, which it can be while it
            // holds the newest fix.
            val second = closedTrack(split.secondId) ?: return@withTransaction
            val rejoinedEnd = checkNotNull(second.endedAt)
            // A first half the cut discarded comes back with the rest.
            if (original.discardedAt != null) dao.restoreTrack(originalId)
            // Points first: purging the row while they still hang off it would cascade them away.
            dao.movePointsFrom(originalId, split.secondId, Long.MIN_VALUE)
            dao.purgeTrack(split.secondId)
            // Written here rather than left to the settle below, which only rewrites an end it
            // disagrees with — and where it agrees, the row would keep the cut's own end.
            dao.closeTrackWithEnd(originalId, rejoinedEnd, second.endPlaceId, second.hidesStayAfter)
            settler.settleAndRefresh(original, rejoinedEnd, dao.allPointsFor(originalId), totalsStale = true)
            derivation.reknit(listOf(originalId, split.secondId))
        }
    }

    /**
     * Undo a [mergeTracks]: drop the track it created (its points were copies) and bring the two
     * originals back to the timeline, which re-derives the stay between them.
     */
    suspend fun unmergeTracks(mergedId: Long, earlierId: Long, laterId: Long) {
        db.withTransaction {
            closedTrack(mergedId) ?: return@withTransaction
            dao.purgeTrack(mergedId)
            dao.restoreTrack(earlierId)
            dao.restoreTrack(laterId)
            derivation.reknit(listOf(mergedId, earlierId, laterId))
        }
    }

    /**
     * Hard-delete soft-deleted tracks older than the retention window — discarded tracks are kept
     * only long enough to tune the keep-thresholds against, not forever. Called on app open.
     */
    suspend fun purgeOldDiscarded(retentionDays: Int = DISCARDED_RETENTION_DAYS) {
        val cutoff = System.currentTimeMillis() - retentionDays * 86_400_000L
        val purged = dao.purgeDiscardedThrough(cutoff)
        if (purged > 0) DebugLog.i(TAG, "purged $purged discarded track(s) older than $retentionDays days")
    }

    /**
     * Closes tracks left open by a crash/kill (endedAt == null), using their last recorded point
     * as the end time, or deleting them if too short. [exceptTrackId] is the track currently being
     * recorded, which must be left untouched.
     */
    suspend fun finalizeDangling(exceptTrackId: Long?) {
        for (track in dao.openTracks()) {
            if (track.id == exceptTrackId) continue
            val endedAt = dao.lastPointTime(track.id) ?: track.startedAt
            closeOrDelete(track, endedAt)
        }
    }

    suspend fun track(trackId: Long): Track? = dao.track(trackId)

    /** The ids of the kept tracks the timeline holds directly before and after track [trackId]. */
    suspend fun keptTracksAround(trackId: Long): Pair<Long?, Long?> {
        val track = dao.track(trackId) ?: return null to null
        val self = listOf(trackId)
        return dao.keptTrackBefore(track.startedAt, self)?.id to
            track.endedAt?.let { dao.keptTrackAfter(it, self)?.id }
    }

    suspend fun allTrackIds(): List<Long> = dao.allTrackIds()

    /** Finished, kept tracks oldest-first — the backup export's track set. */
    suspend fun exportTracks(): List<Track> = dao.exportTracks()

    /**
     * A track's path: the good fixes, with any segment break stranded on an ignored one carried
     * onto the fix that resumes ([SegmentBreaks]). Loads every row to find those breaks, which the
     * good-only query can't see — a per-track read, not the recorder's hot path.
     */
    suspend fun pointsFor(trackId: Long): List<TrackPoint> =
        SegmentBreaks.goodWithCarriedBreaks(dao.allPointsFor(trackId))

    /**
     * Every fix of several tracks, keyed by track — the backup export's read. Keyed rather than
     * flat so no caller has to know what the query's `ORDER BY` groups by, which also leaves this
     * free to answer from more than one statement. A track with no fixes is absent, not empty.
     */
    suspend fun pointsForTracks(trackIds: List<Long>): Map<Long, List<TrackPoint>> =
        trackIds.chunked(IDS_PER_STATEMENT)
            .flatMap { dao.pointsForTracks(it) }
            .groupBy { it.trackId }

    /** [points]' altitudes as a reader is shown them, for a recording's fixes. */
    internal fun shownAltitudes(points: List<TrackPoint>): List<Double?> = SeaLevel.altitudes(points, TrackOrigin.RECORDED, geoid)

    /** A recording's fixes as stored so far, [held] read on from its last row. */
    internal suspend fun recordingFixes(trackId: Long, held: RecordingFixes?): RecordingFixes {
        val lastId = held?.lastId ?: return RecordingFixes.of(dao.allPointsFor(trackId))
        return held.plus(dao.allPointsAfter(trackId, lastId)) ?: RecordingFixes.of(dao.allPointsFor(trackId))
    }

    /**
     * One load of a track's points, split rather than queried once per slice: the slices are disjoint
     * parts of one ordered list, and separate reads would let a re-derivation land between two — the
     * new path drawn against the old overrun. Which slice a reason belongs to is decided here, not in
     * the screen; [TrackSettle] owns the ones that aren't a rejection. May read the geoid model from
     * disk, which can take seconds the first time.
     */
    suspend fun trackPointsFor(trackId: Long): TrackPoints {
        val all = dao.allPointsFor(trackId)
        val ignored = all.filter { it.ignored }
        // A reason this build doesn't know, or none at all, is shown as a rejection.
        val noisy = ignored.filter { IgnoreReason.fromCode(it.ignoreReason)?.isRejection != false }
        val edgeStay = ignored.filter { it.ignoreReason == IgnoreReason.EDGE_STAY.code }
        val good = SegmentBreaks.goodWithCarriedBreaks(all)
        return TrackPoints(
            all = all,
            good = good,
            noisy = noisy,
            edgeStay = edgeStay,
            shownAltitudes = SeaLevel.altitudes(good, TrackOrigin.fromCode(dao.track(trackId)?.source), geoid),
        )
    }

    /**
     * The import's whole finalize, bringing the track to the state a recorded one finishes in: imports
     * bypass live ingest filtering, so each stray leading point ([TrackQuality.leadingPointIsJump] —
     * the drive-start cold-start artifact) is flagged an ignored JUMP fix, looping while strays lead;
     * then the overrun comes off the edges and the missing aggregates are computed. Returns the dropped count.
     * Manual tracks finalize through here too: their writer ends them at their stops, so the overrun
     * stage skips them, and the aggregates are what they need.
     */
    suspend fun finalizeImportedTrack(trackId: Long): Int {
        var dropped = 0
        db.withTransaction {
            // Bounded: each pass ignores one leading point, so a handful covers any real run of
            // strays. The check reads only the leading prefix, so the loop is cheap.
            while (dropped < MAX_LEADING_STRAYS_DROPPED) {
                val head = dao.firstPointsFor(trackId, TrackQuality.LEADING_CHECK_POINT_COUNT)
                if (!TrackQuality.leadingPointIsJump(head)) break
                dao.setIgnored(head.first().id, IgnoreReason.JUMP.code)
                dropped++
            }
            // Unconditional, and inside the transaction: the imported rows have no aggregates yet,
            // so this runs whether or not a stray was dropped, and is the one point walk either
            // way. The overrun is derived from the same points, so it rides along rather than
            // re-reading them.
            val track = dao.track(trackId)
            val points = dao.allPointsFor(trackId)
            if (track?.endedAt == null) {
                // Still open: its edges aren't settled yet, and finishing it applies the rule.
                settler.refreshStats(trackId, points)
            } else {
                settler.settleAndRefresh(track, track.endedAt, points, totalsStale = true)
            }
        }
        return dropped
    }
}
