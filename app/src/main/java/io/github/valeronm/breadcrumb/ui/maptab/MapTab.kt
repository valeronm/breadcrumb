package io.github.valeronm.breadcrumb.ui.maptab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.layout.layout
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
import io.github.valeronm.breadcrumb.domain.travel.TravelNaming
import io.github.valeronm.breadcrumb.ui.EmptyState
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.SheetRest
import io.github.valeronm.breadcrumb.ui.SheetSize
import io.github.valeronm.breadcrumb.ui.SheetSlots
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.UndoSnackbar
import io.github.valeronm.breadcrumb.ui.format.activityLabel
import io.github.valeronm.breadcrumb.ui.gapBelowContent
import io.github.valeronm.breadcrumb.ui.map.CameraCarry
import io.github.valeronm.breadcrumb.ui.map.KeptMap
import io.github.valeronm.breadcrumb.ui.map.LocalSmoothTracks
import io.github.valeronm.breadcrumb.ui.map.MapLibreDayMap
import io.github.valeronm.breadcrumb.ui.map.MyLocationControl
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.SubjectTrack
import io.github.valeronm.breadcrumb.ui.map.liveFixOf
import io.github.valeronm.breadcrumb.ui.map.rememberDrawnDay
import io.github.valeronm.breadcrumb.ui.map.rememberMyLocation
import io.github.valeronm.breadcrumb.ui.map.rememberStayPlaces
import io.github.valeronm.breadcrumb.ui.places.isListed
import io.github.valeronm.breadcrumb.ui.rememberVanished
import io.github.valeronm.breadcrumb.ui.timeline.AwayDay
import io.github.valeronm.breadcrumb.ui.timeline.DayPanel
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
import io.github.valeronm.breadcrumb.ui.tracks.TripSpanText
import io.github.valeronm.breadcrumb.ui.tracks.rememberSubjectTrack
import io.github.valeronm.breadcrumb.ui.tracks.rememberTripSheet
import io.github.valeronm.breadcrumb.ui.tracks.rememberTripWrites
import java.time.LocalDate

/** What the tab keeps while another tab is shown. */
internal class MapTabState(val map: KeptMap) {
    var day: LocalDate by mutableStateOf(LocalDate.now(timelineZone()))
    var framing by mutableStateOf(MapFraming())
    var coveredPx by mutableIntStateOf(0)
    val camera = CameraCarry()

    val rest = SheetRest()
    var homeRequest by mutableIntStateOf(0)
        private set

    /** The trip opened over the day, in the day's place on the sheet. */
    var selection by mutableStateOf<TripSelection?>(null)

    fun home() {
        selection = null
        day = LocalDate.now(timelineZone())
        homeRequest++
    }

    fun turnTo(page: TripPage) {
        selection = page.selection
        day = page.day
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
    val pages = remember(itemsByDay) { tripPages(itemsByDay) }
    val turn = remember(pages, selection, day) { selection?.let { tripTurn(pages, it, day) } }
    // Held for the pages either side too: a page slides in with its graph, and the one turned from is not read again.
    // Track summaries rather than the resolved timeline, which also re-emits for derivation changes that leave track
    // rows unchanged.
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val sheets = turn?.near.orEmpty().associate { page ->
        page.selection to key(page.selection) { rememberTripSheet(tracks, page.selection.trackId, page.selection.whole, viewModel, canSplit = true) }
    }
    val tripSheet = sheets[selection]
    val vanished = rememberVanished(selection, tripSheet?.trip?.present == true)
    LaunchedEffect(vanished) { if (vanished) state.closeTrip() }
    BackHandler(enabled = selection != null) { state.closeTrip() }
    // A part's peek holds its graph, which needs the fixes: the day stays until they are read. A trip turned to from
    // another shows without them, and so does the one the tab is returned to, whose sheet waits below the page for
    // them: the day's would otherwise show first and glide into the trip's.
    var tripWasShown by remember { mutableStateOf(state.selection != null) }
    var returnedTo by remember { mutableStateOf(state.selection) }
    val awaited = returnedTo != null && returnedTo == selection && tripSheet?.trip?.loads == null
    SideEffect(awaited) { if (!awaited) returnedTo = null }
    val openTrip = tripSheet?.takeIf { it.trip.loads != null || tripWasShown }
    val openFocus = openTrip?.trip?.focus
    val tripShown = openFocus != null
    SideEffect(tripShown) { tripWasShown = tripShown }
    val restKey = selection.takeIf { tripShown }
    val emphasis = remember(openFocus, dayItems) { openFocus?.let { tripEmphasis(it, dayItems) } }
    val subject = rememberSubjectTrack(openTrip)?.takeIf { it.points.size >= KeepRule.MIN_LINE_POINTS }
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
    var restedFor by remember { mutableStateOf<TripSelection?>(null) }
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
    SideEffect(ready, day, restingPx, state.homeRequest, emphasis, restedFor, restKey) {
        if (ready && restedFor == restKey) {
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
    val lowerKeys = remember { LowerKeys() }

    MapSheetPage(
        topBar = {},
        subject = when {
            awaited -> null
            turn != null && tripShown -> Shown.OpenTrip(turn, sheets)
            else -> Shown.Day(day)
        },
        lowerKey = lowerKeys.keyFor(selection, openTrip?.trip?.lowerKey),
        // The tabs' own bar takes the navigation bar's inset.
        bottomInset = WindowInsets(0, 0, 0, 0),
        topInset = WindowInsets.statusBars,
        size = if (tripShown) SheetSize.WrapsInSteps else SheetSize.Stops(halfShare = 0.5f),
        onRestingHeight = {
            restingPx = it
            restedFor = restKey
        },
        restKey = restKey,
        rest = state.rest,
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
                kept = state.map,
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
            TurnPager(open.turn.index, open.turn.pages.size, onTurn = { state.turnTo(open.turn.pages[it]) }, ahead = TripTurn.AHEAD) { at ->
                val tripSheet = open.sheets[open.turn.pages[at].selection]
                val focus = tripSheet?.trip?.focus ?: return@TurnPager
                // Only the shown trip is measured, as the sheet's rests and as its height: a neighbor's would move the sheet
                // mid-swipe, and a taller one held ahead would leave empty sheet under this one's rows.
                val shown = at == open.turn.index
                Column(Modifier.keepsSidewaysScroll().then(if (shown) Modifier else NoHeight)) {
                    Column(if (shown) sheet.middle else Modifier) {
                        Column((if (shown) sheet.peek else Modifier).padding(bottom = LoweredBarGap)) {
                            TripHeader(
                                focus,
                                tripSheet.trip.zones,
                                onPrevious = open.turn.pages.getOrNull(at - 1)?.let { { state.turnTo(it) } },
                                onNext = open.turn.pages.getOrNull(at + 1)?.let { { state.turnTo(it) } },
                                onClose = { state.closeTrip() },
                            )
                        }
                        TripSheetPeek(tripSheet, focus)
                    }
                    TripSheetRaised(
                        tripSheet,
                        focus,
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

    class OpenTrip(val turn: TripTurn, val sheets: Map<TripSelection, TripSheet>) : Shown
}

/**
 * What the trip page's top bar states, for a sheet on a page with none, between arrows to the trips either side;
 * an arrow with no trip to turn to is given null.
 */
@Composable
internal fun TripHeader(focus: TripFocus, zones: Clocks, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, onClose: () -> Unit) {
    val context = LocalContext.current
    Row(Modifier.padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.timeline_map_prev_trip))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(activityLabel(context, focus.trip.main.activityType), style = MaterialTheme.typography.titleLarge)
            ProvideTextStyle(MaterialTheme.typography.bodyMedium) { TripSpanText(focus.shownTrip, zones) }
        }
        IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.timeline_map_next_trip))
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
            Column((if (pageDay == shownDay) sheet.peek else Modifier).padding(bottom = LoweredBarGap)) {
                DaySelector(pageDay, earliest = FIRST_PAGED_DAY) { state.day = it }
            }
            DayPanel(PaddingValues(horizontal = 12.dp, vertical = 8.dp), Modifier.gapBelowContent(10.dp)) {
                awayDays[pageDay]?.let { away -> TravelHeading(away) { onOpenJourney(away.summary) } }
                DayTotals(remember(pageItems) { pageItems.trackParts() }, pageItems)
            }
            DayRows(pageItems, today = pageDay == LocalDate.now(timelineZone()), actions, sheet.endPadding)
        }
    }
}

private val NoHeight = Modifier.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, 0) { placeable.place(0, 0) }
}

/** Below the bar a lowered sheet shows, as the handle is above it, centering the bar between the sheet's top and the tab bar. */
private val LoweredBarGap = 8.dp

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
