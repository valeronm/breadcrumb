package io.github.valeronm.breadcrumb.ui.maptab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.timeline.Clocks
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.domain.travel.TravelNaming
import io.github.valeronm.breadcrumb.ui.EmptyState
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.SheetSize
import io.github.valeronm.breadcrumb.ui.SheetSlots
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.UndoSnackbar
import io.github.valeronm.breadcrumb.ui.format.activityLabel
import io.github.valeronm.breadcrumb.ui.map.CameraCarry
import io.github.valeronm.breadcrumb.ui.map.LocalSmoothTracks
import io.github.valeronm.breadcrumb.ui.map.MapLibreDayMap
import io.github.valeronm.breadcrumb.ui.map.MyLocationControl
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.SubjectTrack
import io.github.valeronm.breadcrumb.ui.map.TrackPath
import io.github.valeronm.breadcrumb.ui.map.liveFixOf
import io.github.valeronm.breadcrumb.ui.map.rememberDrawnDay
import io.github.valeronm.breadcrumb.ui.map.rememberMyLocation
import io.github.valeronm.breadcrumb.ui.map.rememberStayPlaces
import io.github.valeronm.breadcrumb.ui.places.isListed
import io.github.valeronm.breadcrumb.ui.rememberVanished
import io.github.valeronm.breadcrumb.ui.timeline.AwayDay
import io.github.valeronm.breadcrumb.ui.timeline.DaySelector
import io.github.valeronm.breadcrumb.ui.timeline.DayTotals
import io.github.valeronm.breadcrumb.ui.timeline.TimelineJump
import io.github.valeronm.breadcrumb.ui.timeline.TimelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.TravelHeading
import io.github.valeronm.breadcrumb.ui.timeline.rememberAwayDays
import io.github.valeronm.breadcrumb.ui.timeline.rememberDayLines
import io.github.valeronm.breadcrumb.ui.timeline.rememberItemsByDay
import io.github.valeronm.breadcrumb.ui.timeline.shownTimeline
import io.github.valeronm.breadcrumb.ui.timeline.timelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.trackParts
import io.github.valeronm.breadcrumb.ui.tracks.TripDraft
import io.github.valeronm.breadcrumb.ui.tracks.TripSheet
import io.github.valeronm.breadcrumb.ui.tracks.TripSheetDialogs
import io.github.valeronm.breadcrumb.ui.tracks.TripSheetPeek
import io.github.valeronm.breadcrumb.ui.tracks.TripSheetRaised
import io.github.valeronm.breadcrumb.ui.tracks.TripSpanRow
import io.github.valeronm.breadcrumb.ui.tracks.rememberTripSheet
import io.github.valeronm.breadcrumb.ui.tracks.rememberTripWrites
import java.time.LocalDate

/** What the tab keeps while another tab is shown. */
internal class MapTabState {
    var day: LocalDate by mutableStateOf(LocalDate.now(timelineZone()))
    var framing by mutableStateOf(MapFraming())
    var coveredPx by mutableIntStateOf(0)
    val camera = CameraCarry()
    var homeRequest by mutableIntStateOf(0)
        private set

    /** The trip opened over the day, in the day's place on the sheet. */
    var selection by mutableStateOf<TripSelection?>(null)

    fun home() {
        selection = null
        day = LocalDate.now(timelineZone())
        homeRequest++
    }

    /** Whether a trip was open to close. */
    fun closeTrip(): Boolean = (selection != null).also { selection = null }
}

@Composable
internal fun MapTab(
    items: List<TimelineItem>?,
    viewModel: TrackListViewModel,
    state: MapTabState,
    undo: UndoSnackbar,
    onOpenPlace: (String) -> Unit,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    onOpenGap: (afterTrackId: Long) -> Unit,
    onOpenStay: (afterTrackId: Long) -> Unit,
    onReplay: (TrackSummary) -> Unit,
    onOpenRecording: () -> Unit,
    onOpenData: () -> Unit,
    onEditTrip: (TripDraft) -> Unit,
    onShowOnTimeline: (TimelineJump) -> Unit,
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
    val selection = state.selection
    val tripSheet = selection?.let { key(it) { rememberOpenTrip(it, viewModel) } }
    val vanished = rememberVanished(selection, tripSheet?.trip?.present == true)
    LaunchedEffect(vanished) { if (vanished) state.closeTrip() }
    BackHandler(enabled = selection != null) { state.closeTrip() }
    // A part's peek holds its graph, which needs the fixes: the day stays until they are read.
    val openTrip = tripSheet?.takeIf { it.trip.loads != null }
    val openFocus = openTrip?.trip?.focus
    val tripShown = openFocus != null
    val emphasis = remember(openFocus, dayItems) { openFocus?.let { tripEmphasis(it, dayItems) } }
    val subject = rememberSubjectTrack(openTrip)
    val split = remember(load.lines, emphasis, subject != null) { dayLineSplit(load.lines, emphasis, drawnFromFixes = subject != null) }
    val shownLive = if (emphasis == null) live.lines else emptyList()
    val mutedLive = if (emphasis == null) emptyList() else live.lines
    val opening = !state.framing.pastOpening
    val frame = remember(split, shownLive, places, emphasis, summaries, opening) {
        mapTabFrame(
            lineCorners = (split.framed + shownLive).flatMap { it.corners?.toList().orEmpty() },
            dayPlaces = places.filter { emphasis == null || it.key in emphasis.placeKeys }.map { it.marker.location },
            // Drawn or not: a page opening on an empty day starts over the ground the history covers.
            allPlaces = summaries.orEmpty().filter { it.isListed }.map { it.anchor },
            opening = opening,
        )
    }

    var restingPx by remember { mutableIntStateOf(0) }
    var restedUnderTrip by remember { mutableStateOf(false) }
    val ready = summaries != null && load.complete && live.complete && restingPx > 0
    val drawn = rememberDrawnDay(DayDrawing(split.shown, shownLive, split.muted, mutedLive, subject, places, emphasis?.placeKeys, frame), ready)
    val smoothed = LocalSmoothTracks.current
    // After the shown day, so loading ahead never holds it up.
    LaunchedEffect(day, ready, smoothed) {
        if (!ready) return@LaunchedEffect
        for (near in listOf(day.minusDays(1), day.plusDays(1))) {
            for (track in itemsByDay[near].orEmpty().trackParts()) viewModel.journeyPolylines.lineFor(track, smoothed)
        }
    }
    // Held until the day is complete: a refit would otherwise take a frame still filling in. Held too until the sheet
    // rests at the height of what it now shows, which a frame fitted sooner would be fitted again for.
    SideEffect(ready, day, restingPx, state.homeRequest, emphasis, restedUnderTrip) {
        if (ready && restedUnderTrip == (emphasis != null)) {
            state.framing = state.framing.framed(day, state.homeRequest, emphasis?.trackIds.orEmpty())
            state.coveredPx = restingPx
        }
    }

    val myLocation = rememberMyLocation(viewModel::say)
    val liveFix = remember(lines.liveFixes) { lines.liveFixes?.let(::liveFixOf) }
    LaunchedEffect(liveFix) { myLocation.onLiveFix(liveFix) }
    val actions = timelineRowActions(
        viewModel,
        undo,
        onOpen = { state.selection = TripSelection(it, whole = false) },
        onOpenTrip = { state.selection = TripSelection(it, whole = true) },
        onReplay,
        onOpenRecording,
        onOpenStay,
        onOpenGap,
    )
    val writes = rememberTripWrites(viewModel, undo, state::closeTrip)
    val creditLine = remember { CreditLine() }

    MapSheetPage(
        topBar = {},
        subject = if (openTrip != null && openFocus != null) Shown.OpenTrip(openTrip, openFocus) else Shown.Day(day),
        lowerKey = openTrip?.trip?.lowerKey,
        // The tabs' own bar takes the navigation bar's inset.
        bottomInset = WindowInsets(0, 0, 0, 0),
        topInset = WindowInsets.statusBars,
        size = if (tripShown) SheetSize.Wraps else SheetSize.Stops(halfShare = 0.5f),
        onRestingHeight = {
            restingPx = it
            restedUnderTrip = tripShown
        },
        map = { _, _, obscured ->
            MapLibreDayMap(
                lines = drawn.value.lines,
                liveLines = drawn.value.liveLines,
                mutedLines = drawn.value.mutedLines,
                mutedLiveLines = drawn.value.mutedLiveLines,
                unmutedPlaces = drawn.value.unmutedPlaces,
                subject = drawn.value.subject,
                places = drawn.value.places,
                frame = drawn.value.frame,
                frameKey = state.framing,
                frameComplete = drawn.complete,
                camera = state.camera,
                coveredPx = state.coveredPx,
                obscured = { creditLine.insets(obscured(), tripOpen = tripShown) },
                goTo = myLocation.goTo,
                mark = myLocation.mark,
                onUserMove = myLocation::onUserMove,
                onOpenPlace = onOpenPlace,
                modifier = Modifier.fillMaxSize(),
                corner = { MyLocationControl(myLocation) },
            )
        },
    ) { subject, sheet ->
        DayOrTrip(
            trip = subject as? Shown.OpenTrip,
            day = { DayPages(day, state, itemsByDay, awayDays, actions, sheet, onOpenJourney) },
        ) { open ->
            Column(sheet.peek) {
                TripHeader(open.focus, open.sheet.trip.zones, onClose = { state.closeTrip() })
                TripSheetPeek(open.sheet, open.focus)
            }
            TripSheetRaised(
                open.sheet,
                open.focus,
                sheet.endPadding,
                viewModel,
                onEditTrip = onEditTrip,
                onDelete = writes.onDelete,
                onShowOnTimeline = { trip ->
                    state.closeTrip()
                    onShowOnTimeline(TimelineJump.TripRow(trip))
                },
            )
        }
    }
    if (tripSheet != null) TripSheetDialogs(tripSheet, viewModel, writes.onSplit, writes.onDelete)
}

private const val DAY_STATE_KEY = "day"

/**
 * The sheet's rows: the [day]'s, or those of the [trip] opened in its place. The day's rows leave composition under an
 * open trip, and are where they were scrolled to when it closes.
 */
@Composable
internal fun <T : Any> DayOrTrip(trip: T?, day: @Composable () -> Unit, tripRows: @Composable (T) -> Unit) {
    val dayState = rememberSaveableStateHolder()
    if (trip == null) dayState.SaveableStateProvider(DAY_STATE_KEY, day) else tripRows(trip)
}

/** What the tab's sheet is about: the day, or the trip opened over it. */
private sealed interface Shown {
    data class Day(val day: LocalDate) : Shown

    class OpenTrip(val sheet: TripSheet, val focus: TripFocus) : Shown
}

@Composable
private fun rememberOpenTrip(selection: TripSelection, viewModel: TrackListViewModel): TripSheet {
    // Uses track summaries rather than the resolved timeline, which also re-emits for derivation
    // changes that leave track rows unchanged.
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    return rememberTripSheet(tracks, selection.trackId, selection.whole, viewModel, canSplit = true)
}

/**
 * The part [sheet] shows, as the map draws it from its fixes: in the graph's coloring, with its detected stops and
 * the graph's picked fix. Null with the whole trip shown, or a part too short to draw a line.
 */
@Composable
private fun rememberSubjectTrack(sheet: TripSheet?): SubjectTrack? {
    val points = sheet?.points ?: return null
    val coloring = sheet.graph.lineColoring
    val stops = sheet.graph.debugStops
    val activity = sheet.activity
    val dashed = TrackOrigin.impliesMotion(sheet.summary?.source)
    val smoothed = sheet.chips.smoothed
    val path = remember(points, activity, dashed, smoothed) { TrackPath(points, activity, dashed, smoothed) }
    // The picked fix is state keyed on the fixes, as this is, so the sheet remembered here reads the live one.
    return remember(points, coloring, stops, path) {
        if (points.size < KeepRule.MIN_LINE_POINTS) null else SubjectTrack(points, coloring, path, stops) { sheet.graph.selectedIndex }
    }
}

/** What the trip page's top bar states, for a sheet on a page with none. */
@Composable
private fun TripHeader(focus: TripFocus, zones: Clocks, onClose: () -> Unit) {
    val context = LocalContext.current
    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(activityLabel(context, focus.trip.main.activityType), style = MaterialTheme.typography.titleLarge)
            ProvideTextStyle(MaterialTheme.typography.bodyMedium) { TripSpanRow(focus.shownTrip, zones) }
        }
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_close)) }
    }
}

@Composable
private fun DayPages(
    shownDay: LocalDate,
    state: MapTabState,
    itemsByDay: Map<LocalDate, List<TimelineItem>>,
    awayDays: Map<LocalDate, AwayDay>,
    actions: TimelineRowActions,
    sheet: SheetSlots,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
) {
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

private data class DayDrawing(
    val lines: List<JourneyLine>,
    val liveLines: List<JourneyLine>,
    val mutedLines: List<JourneyLine>,
    val mutedLiveLines: List<JourneyLine>,
    val subject: SubjectTrack?,
    val places: List<OverviewPlace>,
    val unmutedPlaces: Set<String>?,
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
