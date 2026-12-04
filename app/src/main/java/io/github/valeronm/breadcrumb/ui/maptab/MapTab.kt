package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.travel.TravelNaming
import io.github.valeronm.breadcrumb.ui.EmptyState
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.SheetSize
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.UndoSnackbar
import io.github.valeronm.breadcrumb.ui.map.CameraCarry
import io.github.valeronm.breadcrumb.ui.map.LocalSmoothTracks
import io.github.valeronm.breadcrumb.ui.map.MapLibreDayMap
import io.github.valeronm.breadcrumb.ui.map.MyLocationControl
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.liveFixOf
import io.github.valeronm.breadcrumb.ui.map.rememberDrawnDay
import io.github.valeronm.breadcrumb.ui.map.rememberMyLocation
import io.github.valeronm.breadcrumb.ui.map.rememberStayPlaces
import io.github.valeronm.breadcrumb.ui.places.isListed
import io.github.valeronm.breadcrumb.ui.timeline.DaySelector
import io.github.valeronm.breadcrumb.ui.timeline.DayTotals
import io.github.valeronm.breadcrumb.ui.timeline.TimelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.TravelHeading
import io.github.valeronm.breadcrumb.ui.timeline.rememberAwayDays
import io.github.valeronm.breadcrumb.ui.timeline.rememberDayLines
import io.github.valeronm.breadcrumb.ui.timeline.rememberItemsByDay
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

    val itemsByDay = rememberItemsByDay(shown)
    val dayItems = itemsByDay[day].orEmpty()
    val dayTracks = remember(dayItems) { dayItems.trackParts() }
    // Keyed on the day so a load never reads complete over the last day's lines.
    val lines = key(day) { rememberDayLines(viewModel, dayItems, dayTracks) }
    val load = lines.recorded
    val live = lines.live
    val awayDays = rememberAwayDays(viewModel)
    val summaries by viewModel.places.collectAsStateWithLifecycle()
    val mergeableAnchors by viewModel.mergeableAnchors.collectAsStateWithLifecycle()
    val places = rememberStayPlaces(dayItems, summaries, mergeableAnchors)
    val opening = !state.framing.pastOpening
    val frame = remember(load.lines, live.lines, places, summaries, opening) {
        mapTabFrame(
            lineCorners = (load.lines + live.lines).flatMap { it.corners?.toList().orEmpty() },
            dayPlaces = places.map { it.marker.location },
            // Drawn or not: a page opening on an empty day starts over the ground the history covers.
            allPlaces = summaries.orEmpty().filter { it.isListed }.map { it.anchor },
            opening = opening,
        )
    }

    var restingPx by remember { mutableIntStateOf(0) }
    val ready = summaries != null && load.complete && live.complete && restingPx > 0
    val drawn = rememberDrawnDay(DayDrawing(load.lines, live.lines, places, frame), ready)
    val smoothed = LocalSmoothTracks.current
    // After the shown day, so loading ahead never holds it up.
    LaunchedEffect(day, ready, smoothed) {
        if (!ready) return@LaunchedEffect
        for (near in listOf(day.minusDays(1), day.plusDays(1))) {
            for (track in itemsByDay[near].orEmpty().trackParts()) viewModel.journeyPolylines.lineFor(track, smoothed)
        }
    }
    // Held until the day is complete: a refit would otherwise take a frame still filling in.
    SideEffect(ready, day, restingPx, state.homeRequest) {
        if (ready) {
            state.framing = state.framing.framed(day, state.homeRequest)
            state.coveredPx = restingPx
        }
    }

    val myLocation = rememberMyLocation(viewModel::say)
    val liveFix = remember(lines.liveFixes) { lines.liveFixes?.let(::liveFixOf) }
    LaunchedEffect(liveFix) { myLocation.onLiveFix(liveFix) }
    val actions = timelineRowActions(
        viewModel, undo, onOpen, onOpenTrip, onReplay, onOpenRecording, onOpenStay, onOpenGap,
    )

    MapSheetPage(
        topBar = {},
        subject = day,
        // The tabs' own bar takes the navigation bar's inset.
        bottomInset = WindowInsets(0, 0, 0, 0),
        topInset = WindowInsets.statusBars,
        size = SheetSize.Stops(halfShare = 0.5f),
        onRestingHeight = { restingPx = it },
        map = { _, _, obscured ->
            MapLibreDayMap(
                lines = drawn.value.lines,
                liveLines = drawn.value.liveLines,
                places = drawn.value.places,
                frame = drawn.value.frame,
                frameKey = state.framing,
                frameComplete = drawn.complete,
                camera = state.camera,
                coveredPx = state.coveredPx,
                obscured = obscured,
                goTo = myLocation.goTo,
                mark = myLocation.mark,
                onUserMove = myLocation::onUserMove,
                onOpenPlace = onOpenPlace,
                modifier = Modifier.fillMaxSize(),
                corner = { MyLocationControl(myLocation) },
            )
        },
    ) { shownDay, sheet ->
        DayPager(shownDay, onTurn = { state.day = it }, Modifier.fillMaxSize()) { pageDay ->
            val pageItems = itemsByDay[pageDay].orEmpty()
            Column {
                // Only the shown day's date bar is measured as the peek: a neighbor's would move the
                // sheet mid-swipe, and the bar is the one part every day draws at one height.
                // Padded below as the handle is above, centering the bar between the sheet's top and the tab bar.
                Column((if (pageDay == shownDay) sheet.peek else Modifier).padding(bottom = 8.dp)) {
                    DaySelector(pageDay, earliest = FIRST_PAGED_DAY) { state.day = it }
                }
                awayDays[pageDay]?.let {
                    TravelHeading(it, Modifier.padding(horizontal = 16.dp)) { onOpenJourney(it.summary) }
                }
                DayTotals(
                    remember(pageItems) { pageItems.trackParts() },
                    pageItems,
                    Modifier.padding(start = 16.dp, top = 2.dp, end = 16.dp, bottom = 10.dp),
                )
                DayRows(pageItems, today = pageDay == LocalDate.now(timelineZone()), actions, sheet.endPadding)
            }
        }
    }
}

private data class DayDrawing(
    val lines: List<JourneyLine>,
    val liveLines: List<JourneyLine>,
    val places: List<OverviewPlace>,
    val frame: List<Coordinate>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayRows(items: List<TimelineItem>, today: Boolean, actions: TimelineRowActions, endPadding: Dp) {
    if (items.isEmpty()) {
        EmptyState(stringResource(R.string.timeline_map_empty_day), Modifier.fillMaxWidth().padding(24.dp))
        return
    }
    DaySpine(items, anchoredAtEnd = today, actions, endPadding, background = BottomSheetDefaults.ContainerColor)
}
