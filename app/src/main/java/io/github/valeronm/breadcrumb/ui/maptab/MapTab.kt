package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.travel.TravelNaming
import io.github.valeronm.breadcrumb.ui.EmptyState
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.UndoSnackbar
import io.github.valeronm.breadcrumb.ui.groupedRowShape
import io.github.valeronm.breadcrumb.ui.map.CameraCarry
import io.github.valeronm.breadcrumb.ui.map.MapLibreDayMap
import io.github.valeronm.breadcrumb.ui.map.MyLocationControl
import io.github.valeronm.breadcrumb.ui.map.rememberMyLocation
import io.github.valeronm.breadcrumb.ui.map.stayKeysOf
import io.github.valeronm.breadcrumb.ui.places.PlacesFilterChips
import io.github.valeronm.breadcrumb.ui.places.longAgoCutoff
import io.github.valeronm.breadcrumb.ui.places.overviewPlacesOf
import io.github.valeronm.breadcrumb.ui.places.rememberPlacesChips
import io.github.valeronm.breadcrumb.ui.timeline.DaySelector
import io.github.valeronm.breadcrumb.ui.timeline.DayTotals
import io.github.valeronm.breadcrumb.ui.timeline.ROW_SEAM
import io.github.valeronm.breadcrumb.ui.timeline.TimelineItemRow
import io.github.valeronm.breadcrumb.ui.timeline.TimelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.TravelHeading
import io.github.valeronm.breadcrumb.ui.timeline.rememberAwayDays
import io.github.valeronm.breadcrumb.ui.timeline.rememberDayItems
import io.github.valeronm.breadcrumb.ui.timeline.rememberDayLines
import io.github.valeronm.breadcrumb.ui.timeline.rowKey
import io.github.valeronm.breadcrumb.ui.timeline.shownTimeline
import io.github.valeronm.breadcrumb.ui.timeline.timelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.trackParts
import java.time.LocalDate

/** What the tab keeps while another tab is shown. */
internal class MapTabState {
    var day: LocalDate by mutableStateOf(LocalDate.now(timelineZone()))
    var framing by mutableStateOf(MapFraming())
    var coveredPx by mutableIntStateOf(0)
    val camera = CameraCarry()
    var homeRequest by mutableIntStateOf(0)
        private set

    fun home() {
        day = LocalDate.now(timelineZone())
        homeRequest++
    }
}

@Composable
internal fun MapTab(
    items: List<TimelineItem>?,
    viewModel: TrackListViewModel,
    state: MapTabState,
    undo: UndoSnackbar,
    onOpen: (trackId: Long) -> Unit,
    onOpenTrip: (mainId: Long) -> Unit,
    onOpenPlace: (String) -> Unit,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    onOpenGap: (afterTrackId: Long) -> Unit,
    onOpenStay: (afterTrackId: Long) -> Unit,
    onReplay: (TrackSummary) -> Unit,
    onOpenRecording: () -> Unit,
    onOpenData: () -> Unit,
) {
    // The tab has no top bar, so whatever it shows keeps clear of the status bar itself.
    val shown = shownTimeline(items, viewModel, onOpenData, Modifier.statusBarsPadding()) ?: return
    val day = state.day

    val dayItems = rememberDayItems(shown, day)
    val dayTracks = remember(dayItems) { dayItems.trackParts() }
    // Keyed on the day so a load never reads complete over the last day's lines.
    val lines = key(day) { rememberDayLines(viewModel, dayItems, dayTracks) }
    val load = lines.recorded
    val live = lines.live
    val awayDays = rememberAwayDays(viewModel)
    val chips = rememberPlacesChips()
    val summaries by viewModel.places.collectAsStateWithLifecycle()
    val mergeableAnchors by viewModel.mergeableAnchors.collectAsStateWithLifecycle()
    val dayKeys = remember(dayItems) { stayKeysOf(dayItems) }
    val drawn = remember(summaries, chips.showRareStops, chips.showLongAgo, dayKeys) {
        mapTabPlaces(summaries.orEmpty(), chips.showRareStops, chips.showLongAgo, longAgoCutoff(), dayKeys)
    }
    val places = remember(drawn, mergeableAnchors) { overviewPlacesOf(drawn, mergeableAnchors) }
    val opening = !state.framing.pastOpening
    val frame = remember(load.lines, live.lines, drawn, dayKeys, opening) {
        mapTabFrame(
            lineCorners = (load.lines + live.lines).flatMap { it.corners?.toList().orEmpty() },
            dayPlaces = drawn.filter { it.key in dayKeys }.map { it.anchor },
            allPlaces = drawn.map { it.anchor },
            opening = opening,
        )
    }

    var restingPx by remember { mutableIntStateOf(0) }
    val ready = summaries != null && load.complete && live.complete && restingPx > 0
    // Held until the day is complete: a refit would otherwise take a frame still filling in.
    SideEffect(ready, day, restingPx, state.homeRequest) {
        if (ready) {
            state.framing = state.framing.framed(day, state.homeRequest)
            state.coveredPx = restingPx
        }
    }

    val myLocation = rememberMyLocation(viewModel::say)
    val actions = timelineRowActions(
        viewModel, undo, onOpen, onOpenTrip, onReplay, onOpenRecording, onOpenStay, onOpenGap,
    )

    MapSheetPage(
        topBar = {},
        subject = day,
        // The tabs' own bar takes the navigation bar's inset.
        bottomInset = WindowInsets(0, 0, 0, 0),
        topInset = WindowInsets.statusBars,
        raisedShare = 0.5f,
        onRestingHeight = { restingPx = it },
        peek = { shownDay ->
            DaySelector(shownDay) { state.day = it }
            awayDays[shownDay]?.let {
                TravelHeading(it, Modifier.padding(horizontal = 16.dp)) { onOpenJourney(it.summary) }
            }
            DayTotals(dayTracks, dayItems, Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        },
        raised = { DayRows(dayItems, actions) },
        map = { _, _, obscured ->
            MapLibreDayMap(
                lines = load.lines,
                liveLines = live.lines,
                places = places,
                frame = frame,
                frameKey = state.framing,
                camera = state.camera,
                coveredPx = state.coveredPx,
                obscured = obscured,
                goTo = myLocation.goTo,
                onOpenPlace = onOpenPlace,
                modifier = Modifier.fillMaxSize(),
                topStart = { PlacesFilterChips(chips) },
                corner = { MyLocationControl(myLocation) },
            )
        },
    )
}

@Composable
private fun DayRows(items: List<TimelineItem>, actions: TimelineRowActions) {
    if (items.isEmpty()) {
        EmptyState(stringResource(R.string.timeline_map_empty_day), Modifier.fillMaxWidth().padding(24.dp))
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ROW_SEAM),
    ) {
        itemsIndexed(items, key = { _, item -> item.rowKey() }) { index, item ->
            TimelineItemRow(item, groupedRowShape(index, items.size), highlighted = false, actions)
        }
    }
}
