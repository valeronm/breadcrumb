package io.github.valeronm.breadcrumb.ui.tracks

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.TrackPoints
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.places.RoutePlaces
import io.github.valeronm.breadcrumb.domain.timeline.Clocks
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripClocks
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.domain.tracks.IgnoreReason
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.SheetSize
import io.github.valeronm.breadcrumb.ui.StatHeaderRow
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.TripCard
import io.github.valeronm.breadcrumb.ui.TripPartLines
import io.github.valeronm.breadcrumb.ui.format.distanceText
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.format.speedText
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.groupedRowShape
import io.github.valeronm.breadcrumb.ui.icon
import io.github.valeronm.breadcrumb.ui.map.KeepEnd
import io.github.valeronm.breadcrumb.ui.map.LegendSurface
import io.github.valeronm.breadcrumb.ui.map.MapLibreTrackMap
import io.github.valeronm.breadcrumb.ui.map.TripPart
import io.github.valeronm.breadcrumb.ui.map.tripEnds
import io.github.valeronm.breadcrumb.ui.maptab.LowerKeys
import io.github.valeronm.breadcrumb.ui.maptab.TripPage
import io.github.valeronm.breadcrumb.ui.maptab.TripSelection
import io.github.valeronm.breadcrumb.ui.maptab.TripSheetPages
import io.github.valeronm.breadcrumb.ui.maptab.TripTurn
import io.github.valeronm.breadcrumb.ui.maptab.rememberTripSheets
import io.github.valeronm.breadcrumb.ui.maptab.shownTracks
import io.github.valeronm.breadcrumb.ui.maptab.tripTurn
import io.github.valeronm.breadcrumb.ui.rememberVanished
import io.github.valeronm.breadcrumb.ui.settings.ActionRow
import io.github.valeronm.breadcrumb.ui.settings.GroupedRowScope
import io.github.valeronm.breadcrumb.ui.settings.GroupedRows
import io.github.valeronm.breadcrumb.ui.timeline.spanText
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.util.avgSpeedKmh
import java.time.LocalDate

/**
 * A trip's page: its map fills the screen under the trip's sheet, which turns through [pages] as the Map tab's does.
 * It opens on [openedId], or on the whole trip it is part of where [openWhole]; a track no page opens is the page's
 * one trip. [tracks] are newest first, as the timeline holds them, and the sheet follows a part retyped out of its
 * trip.
 */
@Composable
internal fun TrackDetailScreen(
    tracks: List<TrackSummary>,
    pages: List<TripPage>,
    openedId: Long,
    openWhole: Boolean,
    viewModel: TrackListViewModel,
    onBack: () -> Unit,
    leaving: Boolean,
    /** Hears the day the page hands on ([dayLeftOn]) once it starts closing, not on each turn. */
    onLeaveDay: (LocalDate) -> Unit,
    /** The place the trip a track is part of set out from, where the timeline knows it. */
    placeLeft: (trackId: Long) -> Place?,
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
    /** Whether tracks joined end to start show as one trip; false where each is listed as a row of its own. */
    joinsTrips: Boolean,
    /** Whether a page whose track leaves [pages] turns to a neighbor still there, rather than closing the screen. */
    turnsFromGone: Boolean,
    underHeader: (@Composable (trackId: Long) -> Unit)?,
) {
    var selection by rememberSaveable(stateSaver = TripSelection.Saver) { mutableStateOf(TripSelection(openedId, openWhole)) }
    val turnTracks = if (joinsTrips) tracks else remember(tracks, selection.trackId) { shownTracks(tracks, selection.trackId, joinsTrips) }
    val turn = rememberTripTurn(pages, turnTracks, selection)
    // A day handed on after Show on timeline would override the jump to the trip's row.
    var shownOnTimeline by remember { mutableStateOf(false) }
    if (leaving && !shownOnTimeline) {
        LaunchedEffect(Unit) { dayLeftOn(pages, TripSelection(openedId, openWhole), selection)?.let(onLeaveDay) }
    }
    val sheets = rememberTripSheets(turn, tracks, viewModel, canSplit = onSplit != null, joinsTrips)
    val sheet = sheets[selection]
    val vanished = rememberVanished(selection, sheet?.trip?.present == true)
    // The turn from before the track left, whose neighbors the page can turn to.
    val heldTurn = remember { HeldTurn() }
    SideEffect { if (!vanished) heldTurn.turn = turn }
    LaunchedEffect(vanished) {
        if (!vanished) return@LaunchedEffect
        val next = heldTurn.turn?.takeIf { turnsFromGone }?.let { turnedFromGone(it, pages) }
        if (next != null) selection = next else onBack()
    }
    val focus = sheet?.trip?.focus
    val loads = sheet?.trip?.loads
    // A part's peek holds its graph, which needs the fixes. A trip turned to from another shows without them.
    var shownOnce by remember { mutableStateOf(false) }
    val shownTurn = turn?.takeIf { focus != null && (loads != null || shownOnce) }
    SideEffect(shownTurn != null) { if (shownTurn != null) shownOnce = true }
    val summary = sheet?.summary
    val subject = rememberSubjectTrack(sheet)
    val otherParts = remember(focus, loads, summary?.id) {
        focus?.trip?.parts.orEmpty().filter { it.id != summary?.id }.mapNotNull { part ->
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
    // A recording with no fix to start its line from shows where it set out from.
    val recording = focus != null && focus.trip.endedAt == null
    val endPlaces = remember(route, recording, placeLeft) {
        route.places.ifEmpty { if (recording) listOfNotNull(placeLeft(focus.trip.main.id)) else emptyList() }
    }
    val head = remember(focus, loads) { recordingHead(focus, { loads?.get(it)?.good }, AndroidDistance) }
    val showExcluded = sheet?.chips?.showExcluded == true
    val trackPoints = sheet?.trackPoints
    val shownMarkers = remember(trackPoints, showExcluded) {
        if (showExcluded) trackPoints?.noisy.orEmpty() else emptyList()
    }
    val shownOverruns = if (showExcluded) sheet.overruns else emptyList()
    val lowerKeys = remember { LowerKeys() }
    var restingPx by remember { mutableIntStateOf(0) }

    MapSheetPage(
        topBar = {},
        subject = shownTurn,
        lowerKey = lowerKeys.keyFor(sheet != null),
        topInset = WindowInsets.statusBars,
        size = SheetSize.WrapsInSteps,
        onRestingHeight = { restingPx = it },
        map = { _, lowered, obscured ->
            when {
                loads == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                // A track without a drawable line still gets the map when it has noisy fixes to mark
                // or a trip around it.
                !recording && loads.values.none { it.good.size >= KeepRule.MIN_LINE_POINTS || it.noisy.isNotEmpty() } -> Text(
                    stringResource(R.string.track_too_few_points),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )

                else -> MapLibreTrackMap(
                    subject = subject,
                    keepEnd = if (showsRecording(focus)) KeepEnd.UNLESS_MOVED else KeepEnd.NEVER,
                    head = head,
                    noisyPoints = shownMarkers,
                    activity = sheet.activity,
                    showLegend = true,
                    noisyLegend = { if (shownMarkers.isNotEmpty()) NoisyLegend(shownMarkers) },
                    overruns = shownOverruns,
                    endPlaces = endPlaces,
                    endLinks = route.links,
                    smoothed = sheet.chips.smoothed,
                    otherParts = otherParts,
                    wholeTrip = focus is TripFocus.Whole,
                    topStart = sheet.chips.content,
                    obscured = obscured,
                    // A trip turned to is framed whatever the camera was moved to over the last.
                    frameKey = remember(lowered, selection) { lowered to selection },
                    coveredPx = restingPx,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
    ) { shown, slots ->
        TripSheetPages(
            shown,
            sheets,
            slots,
            viewModel,
            onTurn = { selection = it.selection },
            onPick = {
                lowerKeys.picked()
                selection = it.selection
            },
            onClose = onBack,
            onEditTrip = onEditTrip,
            onDelete = onDelete,
            underHeader = underHeader,
            onShowOnTimeline = onShowOnTimeline?.let { show ->
                { trip ->
                    shownOnTimeline = true
                    show(trip)
                }
            },
        )
    }

    if (sheet != null) TripSheetDialogs(sheet, viewModel, onSplit, onDelete)
}

@Composable
internal fun rememberTripTurn(pages: List<TripPage>, tracks: List<TrackSummary>, selection: TripSelection): TripTurn? {
    // A lone page is never turned from, so its day is never read. The trip being recorded is no track yet: its day is its page's.
    val loneDay = remember(tracks, selection.trackId) { tracks.firstOrNull { it.id == selection.trackId }?.startedAt?.toLocalDate(timelineZone()) }
    val found = pages.firstOrNull { it.selection == selection }?.day ?: loneDay
    // A trip gone from both keeps its turn: its sheet is what tells a discarded trip from one still reaching the tracks.
    var lastDay by remember(selection) { mutableStateOf(found) }
    SideEffect(found) { if (found != null) lastDay = found }
    val day = found ?: lastDay
    return remember(pages, selection, day, tracks) { day?.let { tripTurn(pages, selection, it, tracks) } }
}

private class HeldTurn {
    var turn: TripTurn? = null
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

@Composable
internal fun TripSpanText(trip: Trip, zones: Clocks) {
    Text(spanText(trip.startedAt, trip.endedAt, zones), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun TrackStatsHeader(trip: Trip, until: Long?) {
    val durationS = until?.let { (it - trip.startedAt) / 1000.0 } ?: 0.0
    val avgKmh = avgSpeedKmh(trip.distanceMeters, durationS)
    StatHeaderRow(
        stringResource(R.string.common_stat_distance) to distanceText(trip.distanceMeters),
        stringResource(R.string.common_stat_duration) to durationText(trip.startedAt, until),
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

/** Null for the opened trip's own day: the list beneath scrolls to the header of any day handed on. */
internal fun dayLeftOn(pages: List<TripPage>, opened: TripSelection, shown: TripSelection): LocalDate? {
    val openedDay = pages.firstOrNull { it.selection == opened }?.day ?: return null
    return pages.firstOrNull { it.selection == shown }?.day?.takeIf { it != openedDay }
}
