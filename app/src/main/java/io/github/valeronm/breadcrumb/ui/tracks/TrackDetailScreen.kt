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
import androidx.compose.material.icons.filled.Route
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
    val sheet = rememberTripSheet(tracks, openedId, openWhole, viewModel, canSplit = onSplit != null)
    val focus = sheet.trip.focus
    val trip = focus?.trip
    val summary = sheet.summary
    val loads = sheet.trip.loads
    val trackPoints = sheet.trackPoints
    val points = sheet.points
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
    val activity = sheet.activity
    val showExcluded = sheet.chips.showExcluded
    val shownMarkers = remember(trackPoints, showExcluded) {
        if (showExcluded) trackPoints?.noisy.orEmpty() else emptyList()
    }
    val shownOverruns = if (showExcluded) sheet.overruns else emptyList()

    MapSheetPage(
        topBar = {
            TopAppBar(
                colors = canvasTopBarColors(),
                title = { Text(trip?.let { activityLabel(context, it.main.activityType) } ?: stringResource(R.string.track_title)) },
                subtitle = { if (focus != null) TripSpanRow(focus.shownTrip, sheet.trip.zones) },
                navigationIcon = { BackNavIcon(onBack) },
                actions = {
                    if (focus != null) TripTopBarActions(focus.trip, onShowOnTimeline)
                },
            )
        },
        // A part's peek holds its graph, which needs the fixes.
        subject = focus.takeIf { loads != null },
        lowerKey = sheet.trip.lowerKey,
        peek = { shown -> TripSheetPeek(sheet, shown) },
        raised = { shown, endPadding -> TripSheetRaised(sheet, shown, endPadding, viewModel, onEditTrip, onDelete) },
        map = { peekKey, lowered, obscured ->
            when {
                loads == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                // A track without a drawable line still gets the map when it has noisy fixes to mark
                // or a trip around it.
                loads.values.none { it.good.size >= KeepRule.MIN_LINE_POINTS || it.noisy.isNotEmpty() } -> Text(
                    stringResource(R.string.track_too_few_points),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )

                else -> MapLibreTrackMap(
                    points = points.orEmpty(),
                    coloring = sheet.graph.lineColoring,
                    noisyPoints = shownMarkers,
                    activity = activity,
                    showLegend = summary != null,
                    noisyLegend = { if (shownMarkers.isNotEmpty()) NoisyLegend(shownMarkers) },
                    selectedIndex = { sheet.graph.selectedIndex },
                    debugStops = sheet.graph.debugStops,
                    overruns = shownOverruns,
                    endPlaces = route.places,
                    endLinks = route.links,
                    dashed = TrackOrigin.impliesMotion(summary?.source),
                    smoothed = sheet.chips.smoothed,
                    otherParts = otherParts,
                    wholeTrip = focus is TripFocus.Whole,
                    topStart = sheet.chips.content,
                    obscured = obscured,
                    frameKey = remember(peekKey, lowered) { peekKey to lowered },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
    )

    TripSheetDialogs(sheet, viewModel, onSplit, onDelete)
}

@Composable
internal fun TripTopBarActions(trip: Trip, onShowOnTimeline: ((Trip) -> Unit)?) {
    if (onShowOnTimeline != null) ShowOnTimelineAction { onShowOnTimeline(trip) }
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
    onShowOnTimeline: (() -> Unit)? = null,
    onAction: (TrackAction) -> Unit,
) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (chain != null && chain.first.chained) {
            TripSelector(chain.first, chain.second, focus, onShowWhole, onShowPart)
        }
        val rows = listOfNotNull<@Composable GroupedRowScope.() -> Unit>(
            onShowOnTimeline?.let { show -> { ActionRow(stringResource(R.string.common_show_on_timeline), Icons.Filled.Route, show) } },
        ) + actions.map { action -> { ActionRow(stringResource(action.labelRes()), action.icon()) { onAction(action) } } }
        if (rows.isNotEmpty()) GroupedRows(*rows.toTypedArray())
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
