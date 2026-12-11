package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.JourneyPolylines
import io.github.valeronm.breadcrumb.data.LineKey
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.data.lineKeys
import io.github.valeronm.breadcrumb.data.recordingLineOf
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style

/**
 * A whole journey on one map: every track's path colored by its activity and cased as
 * the track map's line is ([casedJourneyLines]), with the journey's places drawn over them as the
 * all-places map draws its field ([MapLibrePlacesMap]).
 *
 * No per-metric ramp here — one line per track, one color per activity, which is the web viewer's
 * overview convention.
 *
 * The camera frames what is shown once per [frameKey], the day selection, once [linesComplete] and [liveComplete]
 * are both true; a map styled before then opens on what had arrived. Lines arriving in between redraw the sources
 * under a camera that stays put, and so does a recording that starts later.
 */
@Composable
internal fun MapLibreJourneyMap(
    lines: List<JourneyLine>,
    places: List<OverviewPlace>,
    frameKey: Any,
    linesComplete: Boolean,
    /** Reports a tapped place's detail key, as the all-places map does. */
    onOpenPlace: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Drawn over [lines] from a source of their own, since they change on every fix and [lines] would rebuild with them. */
    liveLines: List<JourneyLine> = emptyList(),
    liveComplete: Boolean = true,
    kept: KeptMap? = null,
) {
    MapLibreStyledMap(
        modifier = modifier,
        kept = kept,
        frame = { frameUpdate(it, framePositions(lines + liveLines, places), singlePointZoom = 13.0, bearing = NORTH) },
        frameComplete = linesComplete && liveComplete,
        frameKey = frameKey,
        frameCovers = liveLines.map { it.corners },
        onClick = { map, at -> overviewPlaceKeyNear(map, at)?.also(onOpenPlace) != null },
        onStyleLoaded = { ctx, style, dark -> addJourneyLayers(ctx, style, dark) },
        styled = { JourneyFeeds(lines, liveLines, places) },
    )
}

/** A map's own layers, added [under] the lines a journey map draws in full or [over] them and under its place pins. */
internal class JourneyExtras(val under: (Style) -> Unit = {}, val over: (Style) -> Unit = {})

/**
 * With [muting], the map can also draw lines and places muted ([MutedJourneyFeeds], and [JourneyFeeds] with `unmuted`
 * or `highlightKey`).
 */
internal fun addJourneyLayers(ctx: Context, style: Style, dark: Boolean, muting: Boolean = false, extras: JourneyExtras = JourneyExtras()) {
    // Under the lines: a reach is the ground a place claims, and the route crosses it.
    addOverviewCircles(style, dark, OVERVIEW_CIRCLE_ZOOM)
    if (muting) {
        addCasedLines(style, JOURNEY_MUTED_LINES)
        addCasedLines(style, JOURNEY_MUTED_LIVE_LINES)
    }
    extras.under(style)
    addCasedLines(style, JOURNEY_LINES)
    addCasedLines(style, JOURNEY_LIVE_LINES)
    extras.over(style)
    addOverviewLayers(ctx, style, dark, highlights = muting)
}

/** [lines] and [liveLines] faded under what [JourneyFeeds] draws, each from a source of its own as there. */
@Composable
internal fun StyledMap.MutedJourneyFeeds(lines: List<JourneyLine>, liveLines: List<JourneyLine>) {
    // Each source prunes its own lines from what it keeps prepared.
    val preparedLines = remember { HashMap<JourneyLine, CasedLine>() }
    val preparedLive = remember { HashMap<JourneyLine, CasedLine>() }
    CasedLineBuild(JOURNEY_MUTED_LINES, lines) { mutedJourneyLines(lines, dark, preparedLines) }
    CasedLineBuild(JOURNEY_MUTED_LIVE_LINES, liveLines) { mutedJourneyLines(liveLines, dark, preparedLive) }
}

/** [lines] muted, oldest first as [casedJourneyLines]. */
internal fun mutedJourneyLines(
    lines: List<JourneyLine>,
    dark: Boolean,
    prepared: MutableMap<JourneyLine, CasedLine> = HashMap(),
): List<CasedLine> {
    val keep = mutedKeep(dark)
    val land = landArgb(dark)
    return casedJourneyLines(lines, { mapActivityArgb(ActivityType.ofName(it), dark) }, prepared).map { it.muted(keep, land) }
}

/**
 * With [unmuted], every place outside it is drawn muted, and with [highlightKey], every place but that one, whose circle
 * a map draws as its own ([StayFeeds]). [subject]'s line is drawn among [lines], from their source: a source swaps its
 * own lines with no frame between, where a line handed from one source to another is gone until the second has it laid
 * out.
 */
@Composable
internal fun StyledMap.JourneyFeeds(
    lines: List<JourneyLine>,
    liveLines: List<JourneyLine>,
    places: List<OverviewPlace>,
    unmuted: Set<String>? = null,
    subject: SubjectTrack? = null,
    highlightKey: String? = null,
) {
    // The lines stream in a few tracks at a time, and each build would otherwise prepare every track again.
    val prepared = remember { HashMap<JourneyLine, CasedLine>() }
    val colorOf = { activityType: String -> mapActivityArgb(ActivityType.ofName(activityType), dark) }
    val subjectColors = subjectTrackColors(subject)
    CasedLineBuild(JOURNEY_LINES, lines, subject?.points, subjectColors, subject?.path) {
        casedJourneyLines(lines, colorOf, prepared) + listOfNotNull(subject?.casedLine(subjectColors))
    }
    CasedLineBuild(JOURNEY_LIVE_LINES, liveLines) { liveLines.map { CasedLine(it, colorOf(it.activityType)) } }
    OverviewCirclesFeed(if (highlightKey == null) places else places.filter { it.key != highlightKey })
    OverviewPlacesFeed(places, highlightKey, unmuted)
}

/**
 * Each line's bounding corners plus the place pins — enough for a bounds fit without feeding
 * the camera every vertex.
 */
private fun framePositions(lines: List<JourneyLine>, places: List<OverviewPlace>): List<LatLng> {
    val positions = ArrayList<LatLng>(lines.size * 2 + places.size)
    for (line in lines) {
        val (southWest, northEast) = line.corners ?: continue
        positions += southWest.toLatLng()
        positions += northEast.toLatLng()
    }
    for (place in places) positions += place.marker.location.toLatLng()
    return positions
}

/**
 * The lines of every track a [rememberJourneyLines] load was asked for that have arrived, and whether all have.
 */
internal class JourneyLineLoad(val lines: List<JourneyLine>, val complete: Boolean)

/**
 * The lines of [tracks] as [JourneyPolylines.linesFor] emits them. The load is keyed on the tracks' [lineKeys] rather
 * than the list, so an emission that changed no track doesn't restart it and reset the map mid-fill. With
 * [clearOnReload], a restarted load starts from no lines rather than the last load's.
 *
 * [JourneyLineLoad.complete] holds only for lines loaded under the current keys, since the composition that changes
 * them still holds the last load's lines.
 */
@Composable
internal fun rememberJourneyLines(
    polylines: JourneyPolylines,
    tracks: List<TrackSummary>,
    clearOnReload: Boolean,
): JourneyLineLoad {
    val smoothed = LocalSmoothTracks.current
    val keys = remember(tracks, smoothed) { lineKeys(tracks, smoothed) }
    val loaded by produceState(LoadedLines(keys, emptyList()), keys) {
        polylines.linesFor(tracks, smoothed).collect { value = LoadedLines(keys, it) }
    }
    val current = loaded.keys == keys
    val lines = if (current || !clearOnReload) loaded.lines else emptyList()
    return JourneyLineLoad(lines, complete = current && lines.size == tracks.size)
}

private class LoadedLines(val keys: List<LineKey>, val lines: List<JourneyLine>)

/**
 * The line of the track [recording] is writing through [fixes] ([TrackListViewModel.openTrackFixes]): [JourneyLineLoad.complete]
 * once the first line is built, or found to have no fix to draw. Built off the main thread, since smoothing re-runs
 * over the whole track.
 */
@Composable
internal fun rememberRecordingLine(recording: TimelineItem.RecordingItem, fixes: List<TrackPoint>?): JourneyLineLoad {
    val smoothed = LocalSmoothTracks.current
    val latest = rememberUpdatedState(fixes)
    var load by remember(recording.trackId) { mutableStateOf(JourneyLineLoad(emptyList(), complete = false)) }
    LaunchedEffect(recording, smoothed) {
        // Conflated rather than restarted per fix: on a long track a build the next fix cancels would never land.
        snapshotFlow { latest.value }.filterNotNull().conflate().collect { good ->
            val line = withContext(Dispatchers.Default) { recordingLineOf(recording, good, smoothed) }
            load = JourneyLineLoad(listOfNotNull(line.takeIf { it.fixCount > 0 }), complete = true)
        }
    }
    return load
}

/**
 * [lines] as the cased lines a many-track map draws, oldest first so a later track covers an earlier one where they
 * cross: each in its activity's color ([colorOf]), a run per watched stretch. A line already in [prepared] is reused
 * whatever [colorOf] now says, so a [prepared] map belongs to one [colorOf]; it holds only [lines] afterward.
 */
internal fun casedJourneyLines(
    lines: List<JourneyLine>,
    colorOf: (activityType: String) -> Int,
    prepared: MutableMap<JourneyLine, CasedLine>,
): List<CasedLine> {
    val drawn = lines.sortedBy { it.startedAt }.map { line ->
        prepared.getOrPut(line) { CasedLine(line, colorOf(line.activityType)) }
    }
    prepared.keys.retainAll(lines.toSet())
    return drawn
}

private const val JOURNEY_LINES = "journey-lines"
private const val JOURNEY_LIVE_LINES = "journey-live-lines"
private const val JOURNEY_MUTED_LINES = "journey-muted-lines"
private const val JOURNEY_MUTED_LIVE_LINES = "journey-muted-live-lines"
