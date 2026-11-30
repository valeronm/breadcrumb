package io.github.valeronm.breadcrumb.data.export

import android.content.Context
import android.net.Uri
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.Settings
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.data.db.PlaceIdentity
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceClusterer
import io.github.valeronm.breadcrumb.domain.places.PlaceOrigin
import java.io.InputStreamReader
import java.io.Reader

/**
 * Loads a Google Timeline export beside the history already kept. A trip a kept track overlaps is
 * skipped, and so is one its own fixes leave without a line ([GoogleTimelineTracks.hasLine]). A
 * Google place becomes a row only where a loaded trip starts or ends, or when it is a home or a
 * work, since that category is all an unvisited row carries. A place an earlier import made,
 * found by Google's id, and a home or a work the history already holds take the trip ends Google
 * joined to their own, and those rows are not written.
 */
internal object GoogleTimelineImporter {

    /** [PlaceIdentity.provider] of the identities an import gives its places, whose
     *  [PlaceIdentity.externalId] is Google's place id. */
    const val PROVIDER = "google"

    /** [overlapping] counts the trips a kept track covered, [skipped] the entries that could not be read. */
    class Summary(val tracks: Int, val places: Int, val overlapping: Int, val skipped: Int)

    /** Returns the counts, or null if the stream couldn't be opened; throws on a file that is not
     *  this format or holds no readable trip. */
    suspend fun importFrom(
        context: Context,
        repositories: BackupRepositories,
        uri: Uri,
        placeLabel: (PlaceCategory) -> String,
        onProgress: (tracksDone: Int, tracksTotal: Int?) -> Unit,
    ): Summary? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { raw ->
            InputStreamReader(raw, Charsets.UTF_8).buffered(BackupExporter.STREAM_BUFFER).use { reader ->
                val maxAccuracyM = Settings.accuracyGateM(context).toFloat()
                import(reader, repositories, placeLabel, maxAccuracyM, System.currentTimeMillis(), onProgress)
            }
        }
    }

    // Each parameter is an independent input from the caller.
    @Suppress("LongParameterList")
    internal suspend fun import(
        reader: Reader,
        repositories: BackupRepositories,
        placeLabel: (PlaceCategory) -> String,
        maxAccuracyM: Float,
        nowMs: Long,
        onProgress: (tracksDone: Int, tracksTotal: Int?) -> Unit = { _, _ -> },
    ): Summary {
        val export = GoogleTimelineParser.parse(reader)
        require(export.activities.isNotEmpty()) { "no readable trip in the Google Timeline export" }
        // Planned against the history as it stands. Each batch checks again as it inserts, since a trip
        // entered while the import runs can take a period first.
        val (free, overlapping) = export.activities.partition { !repositories.tracks.periodTaken(it.startMs, it.endMs) }
        val loaded = free.filter { GoogleTimelineTracks.hasLine(export, it, maxAccuracyM) }
        val ends = GoogleTimelineTracks.Ends(export.visits)
        val candidates = GoogleTimelinePlaces.places(export.visits)
        val rowOf = GoogleTimelinePlaces.matchExisting(
            candidates,
            repositories.places.allPlaces(),
            repositories.places.identitiesOf(PROVIDER),
            AndroidDistance,
        ).toMutableMap()
        var placesMade = 0
        suspend fun make(wanted: List<GoogleTimelinePlaces.Candidate>) {
            val fresh = wanted.filter { it.placeId !in rowOf }
            if (fresh.isEmpty()) return
            val rows = fresh.map {
                Place(
                    label = it.category?.let(placeLabel),
                    lat = it.lat,
                    lon = it.lon,
                    createdAt = nowMs,
                    radiusM = PlaceClusterer.DEFAULT_RADIUS_M,
                    category = it.category?.code,
                    source = PlaceOrigin.GOOGLE_TIMELINE.code,
                ) to listOf(PlaceIdentity(PROVIDER, it.placeId, placeId = 0))
            }
            rowOf += fresh.map { it.placeId }.zip(repositories.places.restorePlaces(rows))
            placesMade += fresh.size
        }
        // A home or a work stands with no trip there. Any other place is made in the transaction of the
        // first trip loaded there, so a trip skipped late leaves no place behind.
        make(candidates.filter { it.category != null })
        val byId = candidates.associateBy { it.placeId }
        val total = loaded.size
        var done = 0
        var takenLate = 0
        onProgress(0, total)
        for (batch in loaded.sortedBy { it.startMs }.chunked(BackupImporter.INSERT_BATCH)) {
            val taken = repositories.tracks.insertWhereFree(batch, { it.startMs to it.endMs }) { trips ->
                make(trips.flatMap { listOfNotNull(ends.startOf(it), ends.endOf(it)) }.distinct().mapNotNull(byId::get))
                GoogleTimelineTracks.build(export, rowOf::get, maxAccuracyM, activities = trips).toList()
            }
            takenLate += taken.size
            done += batch.size
            onProgress(done, total)
        }
        val inserted = total - takenLate
        // The places are seeds, and one pass over every track costs less than a repair per batch.
        repositories.derivation.reconcile(stale = inserted > 0)
        return Summary(inserted, placesMade, overlapping.size + takenLate, export.skipped)
    }
}
