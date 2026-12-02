package io.github.valeronm.breadcrumb.ui.tracks

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.TrackPoints
import io.github.valeronm.breadcrumb.data.TrackQuality
import io.github.valeronm.breadcrumb.data.TrackRepository
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.RoutePlaces
import io.github.valeronm.breadcrumb.domain.timeline.Clocks
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripChains
import io.github.valeronm.breadcrumb.domain.timeline.TripClocks
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.domain.tracks.IgnoreReason
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.domain.tracks.PathSmoother
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.domain.tracks.TrackSettle
import io.github.valeronm.breadcrumb.domain.tracks.TrackSplit
import io.github.valeronm.breadcrumb.ui.ActivityTypeSheet
import io.github.valeronm.breadcrumb.ui.BackNavIcon
import io.github.valeronm.breadcrumb.ui.DebugTools
import io.github.valeronm.breadcrumb.ui.MapFilterChip
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.MarkCaption
import io.github.valeronm.breadcrumb.ui.OriginCaption
import io.github.valeronm.breadcrumb.ui.ShowOnTimelineAction
import io.github.valeronm.breadcrumb.ui.StatHeaderRow
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.TripCard
import io.github.valeronm.breadcrumb.ui.TripPartLines
import io.github.valeronm.breadcrumb.ui.canvasTopBarColors
import io.github.valeronm.breadcrumb.ui.format.LocalMeasures
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.activityLabel
import io.github.valeronm.breadcrumb.ui.format.distanceText
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.fineDistanceText
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.format.speedText
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.groupedRowShape
import io.github.valeronm.breadcrumb.ui.icon
import io.github.valeronm.breadcrumb.ui.map.ColorMode
import io.github.valeronm.breadcrumb.ui.map.ColorModeSelector
import io.github.valeronm.breadcrumb.ui.map.Legend
import io.github.valeronm.breadcrumb.ui.map.LegendSurface
import io.github.valeronm.breadcrumb.ui.map.LocalSmoothTracks
import io.github.valeronm.breadcrumb.ui.map.MapLibreTrackMap
import io.github.valeronm.breadcrumb.ui.map.PlottedPoints
import io.github.valeronm.breadcrumb.ui.map.TripPart
import io.github.valeronm.breadcrumb.ui.map.availableColorModes
import io.github.valeronm.breadcrumb.ui.map.isMapDark
import io.github.valeronm.breadcrumb.ui.map.mapActivityArgb
import io.github.valeronm.breadcrumb.ui.map.plottedSeries
import io.github.valeronm.breadcrumb.ui.map.rememberDebugStops
import io.github.valeronm.breadcrumb.ui.map.solidColoring
import io.github.valeronm.breadcrumb.ui.map.trackColoring
import io.github.valeronm.breadcrumb.ui.map.tripEnds
import io.github.valeronm.breadcrumb.ui.mark
import io.github.valeronm.breadcrumb.ui.settings.ActionRow
import io.github.valeronm.breadcrumb.ui.settings.GroupedRowScope
import io.github.valeronm.breadcrumb.ui.settings.GroupedRows
import io.github.valeronm.breadcrumb.ui.theme.LocalDarkTheme
import io.github.valeronm.breadcrumb.ui.timeline.annotatedStringResource
import io.github.valeronm.breadcrumb.ui.timeline.appendTime
import io.github.valeronm.breadcrumb.ui.timeline.markedTime
import io.github.valeronm.breadcrumb.ui.timeline.spanText
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.zoneShiftColor
import io.github.valeronm.breadcrumb.util.avgSpeedKmh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * A track's page, switching in place between the parts of the trip it is in and the whole trip;
 * [openWhole] opens on the trip [openedId] is part of. [tracks] are newest first, as the timeline
 * holds them, and the page follows a part retyped out of its trip.
 */
@Composable
internal fun TrackDetailScreen(
    tracks: List<TrackSummary>,
    openedId: Long,
    openWhole: Boolean,
    viewModel: TrackListViewModel,
    onBack: () -> Unit,
    /**
     * Cut a track at the given timestamp — a split, or a trim where one half is not kept; the caller
     * performs it, offers the undo and closes this screen. Null where splitting doesn't apply, and
     * required rather than defaulted so that a new caller has to say which it is instead of
     * inheriting silence.
     */
    onSplit: ((trackId: Long, atTs: Long) -> Unit)?,
    /** Delete these tracks, one part or the whole trip; the caller offers the undo and closes this screen. */
    onDelete: ((trackIds: List<Long>) -> Unit)?,
    /** Open the trip form on a track. Null where the caller has nowhere to open it, and
     *  undefaulted for the reason [onSplit] is. */
    onEditTrip: ((TripDraft) -> Unit)?,
    /** Null for a track that is not on the timeline, and undefaulted for the reason [onSplit] is. */
    onShowOnTimeline: ((Trip) -> Unit)?,
) {
    val context = LocalContext.current
    var shownId by rememberSaveable(openedId, openWhole) { mutableLongStateOf(openedId) }
    var whole by rememberSaveable(openedId, openWhole) { mutableStateOf(openWhole) }
    val resolved = remember(tracks, shownId, whole) { TripChains.focus(tracks, shownId, whole) }
    // A part deleted from this page still draws while the page slides out.
    var lastFocus by remember(openedId, openWhole) { mutableStateOf<TripFocus?>(null) }
    SideEffect { if (resolved != null) lastFocus = resolved }
    val focus = resolved ?: lastFocus
    val trip = focus?.trip
    val summary = (focus as? TripFocus.Part)?.part
    // Nothing observes `track_points` (such a query would re-run on every GPS fix), so the parts'
    // rows are the key that tells this screen a retype re-derived a part's points
    // (`TrackRepository.setActivityType`).
    val loads by produceState<Map<Long, TrackPoints>?>(null, trip?.parts) {
        val parts = trip?.parts ?: return@produceState
        value = withContext(Dispatchers.IO) {
            parts.map { part -> async { part.id to viewModel.getTrackPoints(part.id) } }.awaitAll().toMap()
        }
    }
    val trackPoints = summary?.let { loads?.get(it.id) }
    val altitudes = trackPoints?.shownAltitudes.orEmpty()
    // Clocks kept from an earlier, shorter trip would miss the new parts.
    val chain by produceState<Pair<Trip, TripClocks>?>(null, trip) {
        value = trip?.let { it to viewModel.clocksOfTrip(it) }
    }
    // The clocks the shown ends ran on, so opening a row does not change the times it showed.
    // Seeded with the reader's until the derivation answers — a track that never left home is
    // already right, and one that did corrects itself in the time the query takes.
    val reader = timelineZone()
    val zones = chain?.let { (shownTrip, clocks) ->
        if (summary == null) clocks.ends else clocks.parts.getOrNull(shownTrip.parts.indexOfFirst { it.id == summary.id })
    } ?: Clocks.both(reader)
    val startZone = zones.start
    val points = trackPoints?.good
    val stayPoints = trackPoints?.edgeStay.orEmpty()
    val debugStops by rememberDebugStops(trackPoints, summary?.source)
    // Recording that ran on past the stop at either edge: the stored fixes grouped back into one
    // run per edge, each hanging off the good fix that ends the track.
    val overruns = remember(points, stayPoints) {
        TrackSettle.overruns(points.orEmpty(), stayPoints)
    }
    val otherParts = remember(trip, loads, summary?.id) {
        trip?.parts.orEmpty().filter { it.id != summary?.id }.mapNotNull { part ->
            loads?.get(part.id)?.let { TripPart(it.good, TrackOrigin.impliesMotion(part.source)) }
        }
    }
    // The places this journey set out from and arrived at. Off the stored rows rather than the
    // derived summaries: a pin and its reach are all the rule and the map read, and neither has
    // anything to learn from a visit count worth waiting for the clustering over.
    //
    // A plain remember rather than a background walk: this reads two fixes and prunes the places on
    // their coordinates, so a dispatcher hop would cost more than the work.
    val storedPlaces by viewModel.storedPlaces.collectAsStateWithLifecycle()
    val route = remember(focus, loads, storedPlaces) { routeOf(focus, loads, storedPlaces) }
    // The one seam walk this screen's derived series come from, keyed on the points alone — it is
    // the same distances whatever metric is displayed, and the graph and the map's colors are both
    // built from it. Switching the metric then re-runs only the ramp, not an ellipsoidal distance
    // per point.
    val seams = remember(points) { TrackQuality.seams(points.orEmpty()) }
    val activity = remember(trip) { trip?.let { ActivityType.ofName(it.main.activityType) } }
    val source = TrackOrigin.fromCode(summary?.source)
    val colorModes = remember(points, altitudes, source) { availableColorModes(points.orEmpty(), altitudes, source) }
    var selectedMode by remember { mutableStateOf(ColorMode.SPEED) }
    // The points arrive after the first composition, so a mode can be selected and then turn out to
    // have nothing behind it — on a track opened from a metric the last one had.
    val colorMode = if (selectedMode in colorModes) selectedMode else colorModes.firstOrNull() ?: ColorMode.SPEED
    val mapChips = tripMapChips(
        visit = summary?.id,
        // A track with no drawable line shows its excluded points by default: they are all there is to see.
        excludedByDefault = points?.let { it.size < KeepRule.MIN_LINE_POINTS } == true,
        hasExcluded = trackPoints?.noisy?.isNotEmpty() == true || overruns.isNotEmpty(),
        smoothable = focus?.shownTrip?.parts.orEmpty().any { PathSmoother.moves(TrackOrigin.impliesMotion(it.source)) },
    )
    val showExcluded = mapChips.showExcluded
    val shownMarkers = remember(trackPoints, showExcluded) {
        if (showExcluded) trackPoints?.noisy.orEmpty() else emptyList()
    }
    val shownOverruns = if (showExcluded) overruns else emptyList()
    val smoothed = mapChips.smoothed
    // Point picked on the metric graph, highlighted on the map. An index into the list above, so it
    // is keyed on that list: one kept across a reload names a different fix than the user tapped.
    var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
    var choosingType by remember(summary?.id) { mutableStateOf(false) }
    var showSplitDialog by remember(summary?.id) { mutableStateOf(false) }
    // The fix a gesture last ended on, and what a cut there does, worked out off the main thread —
    // a newer gesture's key cancels the older's work. Indices into the same list as the selection,
    // so keyed alike.
    var offeredCut by remember(points) { mutableStateOf<Int?>(null) }
    val cutState by produceState<CutState?>(null, offeredCut, trackPoints) {
        value = null
        val index = offeredCut ?: return@produceState
        val part = summary ?: return@produceState
        val all = trackPoints?.all ?: return@produceState
        val cutTs = points?.getOrNull(index)?.timestamp ?: return@produceState
        value = CutState(index, viewModel.previewSplit(part.id, cutTs, all))
    }
    // Whether this track can be cut at all — a caller that handles the split, a track that has
    // finished, since a still-recording one's last edge is still moving, and a cuttable writer.
    val splittable = onSplit != null && summary?.endedAt != null && TrackSplit.cuttable(summary.source)
    val darkTheme = LocalDarkTheme.current
    // No modes means no graph, no chips and a line in the activity's color — a manual track's typed
    // fixes carry no metric at all, and which writers can say that is availableColorModes's call.
    val measures = LocalMeasures.current
    val metric = remember(seams, altitudes, colorMode, activity, darkTheme, measures, colorModes, smoothed) {
        if (colorModes.isEmpty()) {
            null
        } else {
            trackColoring(plottedSeries(PlottedPoints(seams, altitudes), colorMode, measures, TrackOrigin.impliesMotion(summary?.source), smoothed), activity, darkTheme)
        }
    }
    val graph = remember(seams, metric) { metric?.let { metricGraphData(seams, it) } }
    val lineArgb = mapActivityArgb(activity, isMapDark())
    val scrubbed = remember(graph, points, source, lineArgb) { scrubberDataOf(graph, points.orEmpty(), source, lineArgb) }
    val lineColoring = remember(metric, points, lineArgb) { metric ?: solidColoring(points.orEmpty().size, lineArgb) }

    MapSheetPage(
        topBar = {
            TopAppBar(
                colors = canvasTopBarColors(),
                title = { Text(trip?.let { activityLabel(context, it.main.activityType) } ?: stringResource(R.string.track_title)) },
                subtitle = { if (focus != null) TripSpanRow(focus.shownTrip, zones) },
                navigationIcon = { BackNavIcon(onBack) },
                actions = {
                    if (focus != null) TripTopBarActions(focus.trip, onShowOnTimeline)
                },
            )
        },
        // A part's peek holds its graph, which needs the fixes.
        subject = focus.takeIf { loads != null },
        lowerKey = remember(whole, shownId) { whole to shownId },
        peek = { shown ->
            PeekCard { TrackStatsHeader(shown.shownTrip) }
            if (shown is TripFocus.Part) {
                if (colorModes.size > 1) ColorModeSelector(colorMode, colorModes) { selectedMode = it }
                if (scrubbed != null) {
                    PeekCard {
                        TrackScrubber(
                            data = scrubbed,
                            zone = startZone,
                            selectedIndex = selectedIndex,
                            onSelect = { selectedIndex = it },
                            // The cut is offered on the scrubber, beside the fix it would cut at; what
                            // it does is worked out here, with the track it is about, and the plot
                            // renders the offer it is handed.
                            cut = cutState,
                            onCutOffered = { index: Int -> offeredCut = index }.takeIf { splittable },
                            onCut = { showSplitDialog = true },
                            stops = debugStops,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        raised = { shown, endPadding ->
            val actions = remember(shown, onEditTrip != null, onDelete != null) {
                pageActions(shown, canOpenForm = onEditTrip != null, canDelete = onDelete != null)
            }
            TrackSheetRows(
                focus = shown,
                chain = chain,
                actions = actions,
                onShowWhole = { whole = true },
                onShowPart = {
                    shownId = it
                    whole = false
                },
            ) { action ->
                val part = (shown as? TripFocus.Part)?.part
                when (action) {
                    TrackAction.CHANGE_TYPE -> choosingType = true

                    TrackAction.EDIT_TRIP -> if (part != null) onEditTrip?.invoke(tripDraftOf(part, points, storedPlaces, startZone))

                    TrackAction.SHARE -> if (part != null) {
                        viewModel.importExport.shareTracks(listOf(part.id)) { intent ->
                            if (intent != null) context.startActivity(intent)
                        }
                    }

                    TrackAction.DELETE, TrackAction.DELETE_PART -> onDelete?.invoke(shown.shownTrip.parts.map { it.id })
                }
            }
            Spacer(Modifier.height(endPadding))
        },
        map = { peekKey, lowered, obscured ->
            val all = loads
            when {
                all == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                // A track without a drawable line still gets the map when it has noisy fixes to mark
                // or a trip around it.
                all.values.none { it.good.size >= KeepRule.MIN_LINE_POINTS || it.noisy.isNotEmpty() } -> Text(
                    stringResource(R.string.track_too_few_points),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )

                else -> MapLibreTrackMap(
                    points = points.orEmpty(),
                    coloring = lineColoring,
                    noisyPoints = shownMarkers,
                    activity = activity,
                    showLegend = summary != null,
                    noisyLegend = { if (shownMarkers.isNotEmpty()) NoisyLegend(shownMarkers) },
                    selectedIndex = { selectedIndex },
                    debugStops = debugStops,
                    overruns = shownOverruns,
                    endPlaces = route.places,
                    endLinks = route.links,
                    dashed = TrackOrigin.impliesMotion(summary?.source),
                    smoothed = smoothed,
                    otherParts = otherParts,
                    wholeTrip = focus is TripFocus.Whole,
                    topStart = mapChips.content,
                    obscured = obscured,
                    frameKey = remember(peekKey, lowered) { peekKey to lowered },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
    )

    if (choosingType && summary != null) {
        ActivityTypeSheet(
            options = ActivityType.entries.filter { it.recording && it != ActivityType.UNKNOWN },
            selected = activity,
            onDismiss = { choosingType = false },
        ) { option ->
            // Selecting applies immediately: the summary flow re-emits and the title, icon, colors
            // and speed scale all follow — and so does the drawn path, on a choice that re-derives
            // the overrun (see the point load above).
            viewModel.setTrackActivity(summary.id, option)
        }
    }

    CutConfirmation(
        // Read only while the dialog is up, so a gesture's result recomposes no more than the graph.
        preview = if (showSplitDialog) cutState?.preview else null,
        original = summary,
        zone = startZone,
        onSplit = summary?.let { part -> onSplit?.let { split -> { atTs: Long -> split(part.id, atTs) } } },
        onDelete = summary?.let { part -> onDelete?.let { delete -> { delete(listOf(part.id)) } } },
        onDismiss = { showSplitDialog = false },
    )
}

@Composable
internal fun TripTopBarActions(trip: Trip, onShowOnTimeline: ((Trip) -> Unit)?) {
    if (onShowOnTimeline != null) ShowOnTimelineAction { onShowOnTimeline(trip) }
}

/** What the trip map's debug chips decide for a visit, and the chips themselves, null where none shows. */
private class TripMapChips(val showExcluded: Boolean, val smoothed: Boolean, val content: (@Composable ColumnScope.() -> Unit)?)

/**
 * The trip map's chips for excluded points and smoothing, which change what the page draws for one [visit]. They
 * are debug tools, so a choice in one counts only while they show; otherwise excluded points follow
 * [excludedByDefault] and smoothing follows the setting.
 */
@Composable
private fun tripMapChips(visit: Long?, excludedByDefault: Boolean, hasExcluded: Boolean, smoothable: Boolean): TripMapChips {
    val chips = DebugTools.enabled
    var showExcludedOverride by remember(visit) { mutableStateOf<Boolean?>(null) }
    var smoothedOverride by remember(visit) { mutableStateOf<Boolean?>(null) }
    val showExcluded = showExcludedOverride.takeIf { chips } ?: excludedByDefault
    val smoothed = smoothedOverride.takeIf { chips } ?: LocalSmoothTracks.current
    val smoothingChip = chips && smoothable
    val excludedChip = chips && hasExcluded
    val content: (@Composable ColumnScope.() -> Unit)? = if (!smoothingChip && !excludedChip) {
        null
    } else {
        {
            if (smoothingChip) {
                MapFilterChip(selected = smoothed, label = stringResource(R.string.track_filter_smoothed)) {
                    smoothedOverride = !smoothed
                }
            }
            if (excludedChip) {
                MapFilterChip(selected = showExcluded, label = stringResource(R.string.track_filter_excluded)) {
                    showExcludedOverride = !showExcluded
                }
            }
        }
    }
    return TripMapChips(showExcluded, smoothed, content)
}

private fun routeOf(focus: TripFocus?, loads: Map<Long, TrackPoints>?, places: List<Place>): RoutePlaces.Route {
    val parts = focus?.shownTrip?.parts.orEmpty()
    return RoutePlaces.route(
        tripEnds(parts.map { loads?.get(it.id)?.good.orEmpty() }),
        places,
        AndroidDistance,
        startPlaceId = parts.firstOrNull()?.startPlaceId,
        endPlaceId = parts.lastOrNull()?.endPlaceId,
    )
}

/**
 * Confirm a cut as what it does, off the [preview] the scrubber's offer already worked out — the
 * function the split writes from, so what this shows is what lands. A cut keeping both halves is a
 * split; one keeping a single half is a trim of the [original] trip, stated as how much shorter it
 * gets at that end, the discarded half being only how a trim is stored; one keeping neither does
 * nothing deleting the trip doesn't, so that is what it offers.
 */
@Composable
private fun CutConfirmation(
    preview: TrackRepository.SplitPreview?,
    original: TrackSummary?,
    /** The clock the cut and the halves are stated on — the track's start, as the graph's axis
     *  is: a cut is a point on that axis, not an arrival. */
    zone: ZoneId,
    onSplit: ((Long) -> Unit)?,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    if (preview == null || original == null || onSplit == null) return
    val originalEnd = original.endedAt ?: return
    val reader = timelineZone()
    val shiftColor = zoneShiftColor
    // All of these resolve before the builders below, none of which is a composable scope.
    val readerClock = LocalReaderClock.current

    @Composable
    fun Span(half: TrackRepository.SplitHalf) {
        val distance = fineDistanceText(half.distanceMeters)
        Text(
            buildAnnotatedString {
                appendTime(half.startedAt, zone, reader, shiftColor, readerClock)
                append(" – ")
                appendTime(half.endedAt, zone, reader, shiftColor, readerClock)
                append(" · $distance")
            },
        )
    }

    @Composable
    fun Note(text: String) = Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val trimmedStart = preview.trims && !preview.first.kept
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.ContentCut, contentDescription = null) },
        title = {
            Text(
                when {
                    preview.dropsBoth -> AnnotatedString(stringResource(R.string.track_split_drops_both_title))

                    preview.trims -> AnnotatedString(
                        stringResource(if (trimmedStart) R.string.track_trim_start_title else R.string.track_trim_end_title),
                    )

                    else -> annotatedStringResource(
                        R.string.track_split_at,
                        markedTime(preview.plan.cutTs, zone, reader, shiftColor, readerClock),
                    )
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    preview.dropsBoth -> {
                        Span(preview.first)
                        Span(preview.second)
                        Note(stringResource(R.string.track_split_drops_both_explainer))
                    }

                    preview.trims -> {
                        val trip = if (trimmedStart) preview.second else preview.first
                        Span(trip)
                        val shorter = fineDistanceText((original.distanceMeters - trip.distanceMeters).coerceAtLeast(0.0))
                        val moved = if (trimmedStart) trip.startedAt - original.startedAt else originalEnd - trip.endedAt
                        // Under a minute the duration would print as "0m", so only the distance is said.
                        val change = StayDeriver.reportable(moved)?.let { movedMs ->
                            stringResource(
                                if (trimmedStart) R.string.track_trim_starts_later else R.string.track_trim_ends_earlier,
                                durationText(movedMs),
                                shorter,
                            )
                        } ?: stringResource(
                            if (trimmedStart) R.string.track_trim_shorter_start else R.string.track_trim_shorter_end,
                            shorter,
                        )
                        Text(change)
                        Note(stringResource(R.string.track_trim_explainer))
                    }

                    else -> {
                        Span(preview.first)
                        // The time the two trips leave between them, stated only where the
                        // timeline's stay row would print a duration.
                        StayDeriver.reportable(preview.second.startedAt - preview.first.endedAt)?.let {
                            Note(stringResource(R.string.track_split_gap, durationText(it)))
                        }
                        Span(preview.second)
                        Note(stringResource(R.string.track_split_explainer))
                    }
                }
            }
        },
        confirmButton = {
            when {
                !preview.dropsBoth -> TextButton(onClick = {
                    onDismiss()
                    onSplit(preview.plan.cutTs)
                }) {
                    Text(stringResource(if (preview.trims) R.string.track_trim_confirm else R.string.track_split_confirm))
                }

                onDelete != null -> TextButton(onClick = {
                    onDismiss()
                    onDelete()
                }) { Text(stringResource(R.string.common_delete)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

// Chip colors match the marker drawables (ic_marker_noisy / _jump / _gnss) and so stay literal —
// they answer to those files, not to the theme. Only the wording is a resource.
private fun noisyLegendEntry(reason: IgnoreReason?): Pair<Int, Color> = when (reason) {
    IgnoreReason.JUMP -> R.string.ignore_reason_jump to Color(0xFFE53935)

    IgnoreReason.NO_GNSS -> R.string.ignore_reason_no_gnss to Color(0xFFAB47BC)

    // Unreachable ([TrackPoints.noisy]).
    IgnoreReason.ACCURACY, IgnoreReason.EDGE_STAY, IgnoreReason.STATIONARY, null ->
        R.string.ignore_reason_accuracy to Color(0xFFFF8F00)
}

/** Legend for the excluded-point markers: one row per reason present in [noisyPoints]. */
@Composable
private fun NoisyLegend(noisyPoints: List<TrackPoint>) {
    val entries = remember(noisyPoints) {
        noisyPoints.map { noisyLegendEntry(IgnoreReason.fromCode(it.ignoreReason)) }.distinct()
    }
    LegendSurface {
        for ((labelRes, color) in entries) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/**
 * This manual track as the trip form's input: its first and last fixes and the bounds they were
 * stamped at, under whatever the user calls those spots, the road shape between them, and its type.
 *
 * The times come from the *row*, not from the points, though a manual track has them equal by
 * construction — the row's bounds are the declaration, the points a restatement of it. A track still
 * recording has no arrival to state and hands over none; the form asks for one.
 */
private fun tripDraftOf(
    summary: TrackSummary,
    points: List<TrackPoint>?,
    places: List<Place>,
    zone: ZoneId,
): TripDraft {
    fun endAt(point: TrackPoint?, atMs: Long, statedPlaceId: Long?) = TripDraftEnd(
        at = point?.let { Coordinate(it.latitude, it.longitude) },
        // The user's own name for the spot where a place holds this end — so the card reads as the
        // timeline does, and committing creates nothing: the place that would claim the pin is the
        // one the name came from.
        placeName = point?.let { RoutePlaces.holding(it, places, AndroidDistance, statedPlaceId)?.label },
        timeMs = atMs,
    )
    return TripDraft(
        day = summary.startedAt.toLocalDate(zone),
        origin = endAt(points?.firstOrNull(), summary.startedAt, summary.startPlaceId),
        destination = summary.endedAt?.let { endAt(points?.lastOrNull(), it, summary.endPlaceId) },
        editing = EditedTrip(
            summary.id,
            path = ManualPath.shapeOf(points.orEmpty().map { Coordinate(it.latitude, it.longitude) }),
        ),
        activity = ActivityType.ofName(summary.activityType),
    )
}

/** [spanText] for [trip], beside its writer's mark, or its count of parts where it has several. */
@Composable
internal fun TripSpanRow(trip: Trip, zones: Clocks) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            spanText(trip.startedAt, trip.endedAt, zones),
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trip.chained) {
            MarkCaption(pluralStringResource(R.plurals.track_part_count, trip.parts.size, trip.parts.size))
        } else {
            OriginCaption(trip.main.mark)
        }
    }
}

@Composable
private fun PeekCard(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = groupedRowShape(0, 1), content = content)
}

@Composable
internal fun TrackStatsHeader(trip: Trip) {
    val durationS = trip.endedAt?.let { (it - trip.startedAt) / 1000.0 } ?: 0.0
    val avgKmh = avgSpeedKmh(trip.distanceMeters, durationS)
    StatHeaderRow(
        stringResource(R.string.common_stat_distance) to distanceText(trip.distanceMeters),
        stringResource(R.string.common_stat_duration) to durationText(trip.startedAt, trip.endedAt),
        stringResource(R.string.track_stat_avg_speed) to
            if (avgKmh > 0) speedText(avgKmh) else stringResource(R.string.common_no_value),
    )
}

@Composable
internal fun TrackSheetRows(
    focus: TripFocus,
    chain: Pair<Trip, TripClocks>?,
    actions: List<TrackAction>,
    onShowWhole: () -> Unit,
    onShowPart: (Long) -> Unit,
    onAction: (TrackAction) -> Unit,
) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (chain != null && chain.first.chained) {
            TripSelector(chain.first, chain.second, focus, onShowWhole, onShowPart)
        }
        if (actions.isNotEmpty()) {
            GroupedRows(
                *actions.map<TrackAction, @Composable GroupedRowScope.() -> Unit> { action ->
                    { ActionRow(stringResource(action.labelRes()), action.icon()) { onAction(action) } }
                }.toTypedArray(),
            )
        }
    }
}

@StringRes
private fun TrackAction.labelRes(): Int = when (this) {
    TrackAction.CHANGE_TYPE -> R.string.track_change_type
    TrackAction.EDIT_TRIP -> R.string.track_edit_trip
    TrackAction.SHARE -> R.string.track_share_gpx
    TrackAction.DELETE -> R.string.common_delete
    TrackAction.DELETE_PART -> R.string.track_delete_part
}

private fun TrackAction.icon(): ImageVector = when (this) {
    TrackAction.CHANGE_TYPE, TrackAction.EDIT_TRIP -> Icons.Filled.Edit
    TrackAction.SHARE -> Icons.Filled.Share
    TrackAction.DELETE, TrackAction.DELETE_PART -> Icons.Filled.Delete
}

/** [clocks] are [trip]'s, part for part. */
@Composable
internal fun TripSelector(trip: Trip, clocks: TripClocks, focus: TripFocus, onShowWhole: () -> Unit, onShowPart: (Long) -> Unit) {
    val shownPartId = (focus as? TripFocus.Part)?.part?.id
    TripCard(
        trip = trip,
        clocks = clocks,
        shape = groupedRowShape(0, 1),
        selected = focus is TripFocus.Whole,
        onClick = onShowWhole,
        below = { TripPartLines(trip, clocks, onOpen = onShowPart, selected = { it.id == shownPartId }) },
    )
}
