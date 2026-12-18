package io.github.valeronm.breadcrumb.ui.maptab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule
import io.github.valeronm.breadcrumb.domain.travel.TravelNaming
import io.github.valeronm.breadcrumb.location.LocationRecordingService
import io.github.valeronm.breadcrumb.ui.EmptyState
import io.github.valeronm.breadcrumb.ui.LoweredBarGap
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.SheetRest
import io.github.valeronm.breadcrumb.ui.SheetSize
import io.github.valeronm.breadcrumb.ui.SheetSlots
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.UndoSnackbar
import io.github.valeronm.breadcrumb.ui.map.CameraCarry
import io.github.valeronm.breadcrumb.ui.map.FollowKeeper
import io.github.valeronm.breadcrumb.ui.map.KeptMap
import io.github.valeronm.breadcrumb.ui.map.LocalSmoothTracks
import io.github.valeronm.breadcrumb.ui.map.MapInset
import io.github.valeronm.breadcrumb.ui.map.MapLibreDayMap
import io.github.valeronm.breadcrumb.ui.map.MyLocationControl
import io.github.valeronm.breadcrumb.ui.map.OpenOverlay
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.SubjectTrack
import io.github.valeronm.breadcrumb.ui.map.liveFixOf
import io.github.valeronm.breadcrumb.ui.map.rememberDrawnDay
import io.github.valeronm.breadcrumb.ui.map.rememberMyLocation
import io.github.valeronm.breadcrumb.ui.map.rememberStayPlaces
import io.github.valeronm.breadcrumb.ui.places.isListed
import io.github.valeronm.breadcrumb.ui.record.SetupState
import io.github.valeronm.breadcrumb.ui.record.SetupStep
import io.github.valeronm.breadcrumb.ui.rememberVanished
import io.github.valeronm.breadcrumb.ui.timeline.AwayDay
import io.github.valeronm.breadcrumb.ui.timeline.DaySelector
import io.github.valeronm.breadcrumb.ui.timeline.DaySummary
import io.github.valeronm.breadcrumb.ui.timeline.GapDetail
import io.github.valeronm.breadcrumb.ui.timeline.GapPageRows
import io.github.valeronm.breadcrumb.ui.timeline.GapSheetState
import io.github.valeronm.breadcrumb.ui.timeline.GapState
import io.github.valeronm.breadcrumb.ui.timeline.GapWrites
import io.github.valeronm.breadcrumb.ui.timeline.HistoryShown
import io.github.valeronm.breadcrumb.ui.timeline.HistoryStandIn
import io.github.valeronm.breadcrumb.ui.timeline.SharedDay
import io.github.valeronm.breadcrumb.ui.timeline.SpineRecorderWait
import io.github.valeronm.breadcrumb.ui.timeline.SpineStartTrip
import io.github.valeronm.breadcrumb.ui.timeline.StayDetail
import io.github.valeronm.breadcrumb.ui.timeline.StayPageRows
import io.github.valeronm.breadcrumb.ui.timeline.StaySheetDialogs
import io.github.valeronm.breadcrumb.ui.timeline.StaySheetState
import io.github.valeronm.breadcrumb.ui.timeline.StayState
import io.github.valeronm.breadcrumb.ui.timeline.StayWrites
import io.github.valeronm.breadcrumb.ui.timeline.TimelineJump
import io.github.valeronm.breadcrumb.ui.timeline.TimelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.historyDays
import io.github.valeronm.breadcrumb.ui.timeline.rememberAwayDays
import io.github.valeronm.breadcrumb.ui.timeline.rememberDayLines
import io.github.valeronm.breadcrumb.ui.timeline.rememberGapOverlay
import io.github.valeronm.breadcrumb.ui.timeline.rememberGapSheetActions
import io.github.valeronm.breadcrumb.ui.timeline.rememberHistoryShown
import io.github.valeronm.breadcrumb.ui.timeline.rememberItemsByDay
import io.github.valeronm.breadcrumb.ui.timeline.rememberStayMapContent
import io.github.valeronm.breadcrumb.ui.timeline.stayHasMiddle
import io.github.valeronm.breadcrumb.ui.timeline.timelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.trackParts
import io.github.valeronm.breadcrumb.ui.tracks.TripDraft
import io.github.valeronm.breadcrumb.ui.tracks.TripSheet
import io.github.valeronm.breadcrumb.ui.tracks.TripSheetDialogs
import io.github.valeronm.breadcrumb.ui.tracks.rememberSubjectTrack
import io.github.valeronm.breadcrumb.ui.tracks.rememberTripWrites
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

/** What the tab keeps while another tab is shown. */
internal class MapTabState(val map: KeptMap, shared: SharedDay) : FollowKeeper {
    var day: LocalDate by shared::day

    var framing by mutableStateOf(MapFraming())
    var coveredPx by mutableIntStateOf(0)
    val camera = CameraCarry()

    val rest = SheetRest()
    var homeRequest by mutableIntStateOf(0)
        private set

    /** Whether My location follows the recording, as the tab was left. */
    override var following by mutableStateOf(false)

    /** Counts the stops of following the recording, by a tap or the recording ending; each fits the map's frame again. */
    var refitRequest by mutableIntStateOf(0)
        private set

    override fun refit() {
        refitRequest++
    }

    /** What is opened over the day, in the day's place on the sheet. */
    var opened by mutableStateOf<Opened?>(null)
        private set

    val selection: TripSelection? get() = (opened as? Opened.Trip)?.selection

    fun openTrip(selection: TripSelection) {
        opened = Opened.Trip(selection)
    }

    fun openStay(afterTrackId: Long) {
        opened = Opened.Stay(afterTrackId)
    }

    fun openGap(afterTrackId: Long) {
        opened = Opened.Gap(afterTrackId)
    }

    fun home() {
        opened = null
        day = LocalDate.now(timelineZone())
        homeRequest++
    }

    fun turnTo(page: TripPage) {
        opened = Opened.Trip(page.selection)
        day = page.day
    }

    fun land(landing: MapLanding) {
        day = landing.day
        opened = landing.opened
    }

    /** Whether a trip or stay was open to close. */
    fun close(): Boolean = (opened != null).also { opened = null }
}

/** A trip, a stay or a gap opened over the Map tab's day, one at a time. */
internal sealed interface Opened {
    data class Trip(val selection: TripSelection) : Opened

    data class Stay(val afterTrackId: Long) : Opened

    data class Gap(val afterTrackId: Long) : Opened
}

@Composable
internal fun MapTab(
    items: List<TimelineItem>?,
    viewModel: TrackListViewModel,
    autoOn: Boolean,
    setup: SetupState,
    onTurnOn: () -> Unit,
    onGrantSetupStep: (SetupStep) -> Unit,
    state: MapTabState,
    undo: UndoSnackbar,
    onOpenPlace: (String) -> Unit,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    stayWrites: StayWrites,
    gapWrites: GapWrites,
    onReplay: (TrackSummary) -> Unit,
    onOpenData: () -> Unit,
    onEditTrip: (TripDraft) -> Unit,
    onOpenSettings: () -> Unit,
    onAddTrip: (day: LocalDate) -> Unit,
    onOpenMissing: (() -> Unit)?,
    /** A jump meant for the Timeline, landed here in the map layout — see [mapLanding]. */
    jump: TimelineJump?,
    onJumpShown: () -> Unit,
) {
    // The map and its sheet stand with no history at all: the switch that starts one floats over the map.
    val historyShown = rememberHistoryShown(items, viewModel)
    val pending = historyShown as? HistoryShown.StandIn
    val hasRows = pending == null
    val shown = (historyShown as? HistoryShown.Rows)?.items.orEmpty()
    val standIn: (@Composable () -> Unit)? = pending?.let { { HistoryStandIn(it, viewModel, onOpenData, Modifier.fillMaxWidth()) } }
    val day = dayShown(state.day, hasRows, today = LocalDate.now(timelineZone()))

    val itemsByDay = rememberItemsByDay(shown)
    LaunchedEffect(jump, hasRows) {
        if (jump == null || !hasRows) return@LaunchedEffect
        mapLanding(jump, itemsByDay, LocalDate.now(timelineZone()))?.let(state::land)
        onJumpShown()
    }
    val history = remember(itemsByDay) { historyDays(itemsByDay) }
    val dayItems = itemsByDay[day].orEmpty()
    val dayTracks = remember(dayItems) { dayItems.trackParts() }
    val lines = rememberDayLines(viewModel, dayItems, dayTracks)
    val load = lines.recorded
    val live = lines.live
    // Collected only with rows: while a restore or import fills the history these feed nothing on screen, and each
    // would redo its work over the whole history per inserted batch. Places stay, framing the map on the history.
    val awayDays = if (hasRows) rememberAwayDays(viewModel) else emptyMap()
    val summaries by viewModel.places.collectAsStateWithLifecycle()
    val mergeableAnchors = if (hasRows) viewModel.mergeableAnchors.collectAsStateWithLifecycle().value else emptySet()
    val places = rememberStayPlaces(dayItems, summaries, mergeableAnchors)
    val selection = state.selection
    val pages = remember(itemsByDay) { tripPages(itemsByDay) }
    val tracks = if (hasRows) viewModel.tracks.collectAsStateWithLifecycle().value else emptyList()
    val turn = remember(pages, selection, day, tracks) { selection?.let { tripTurn(pages, it, day, tracks) } }
    val sheets = rememberTripSheets(turn, tracks, viewModel, canSplit = true)
    val tripSheet = sheets[selection]
    val vanished = rememberVanished(selection, tripSheet?.trip?.present == true)
    LaunchedEffect(vanished) { if (vanished) state.close() }
    val stayId = (state.opened as? Opened.Stay)?.afterTrackId
    val stayFlow = remember(stayId) { stayId?.let(viewModel::stayDetail) ?: flowOf(null) }
    val stayState by stayFlow.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(stayState == StayState.Gone) { if (stayState == StayState.Gone) state.close() }
    val openStay = stayState as? StayDetail
    val gapId = (state.opened as? Opened.Gap)?.afterTrackId
    val gapFlow = remember(gapId) { gapId?.let(viewModel::gapDetail) ?: flowOf(null) }
    val gapState by gapFlow.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(gapState == GapState.Gone) { if (gapState == GapState.Gone) state.close() }
    val openGap = gapState as? GapDetail
    val gapSheet = remember(gapId) { GapSheetState() }
    val gapActions = rememberGapSheetActions(openGap, gapSheet, viewModel, gapWrites)
    val saving by viewModel.savingManualTrack.collectAsStateWithLifecycle()
    BackHandler(enabled = state.opened != null) { state.close() }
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
    val openShown = tripShown || openStay != null || openGap != null
    val restKey = state.opened.takeIf { openShown }
    // Drawn over the muted day as the stay's page draws it, the touching trips fading into their muted lines here.
    val stayMap = openStay?.let { rememberStayMapContent(it, viewModel) }
    val gapOverlay = openGap?.let { rememberGapOverlay(it, gapSheet.proposal, viewModel) }
    val openOverlay: OpenOverlay? = stayMap?.overlay ?: gapOverlay
    val openPlaces = stayMap?.field?.places ?: gapOverlay?.places
    val emphasis = remember(openFocus, dayItems, stayMap?.overlay, stayMap?.field, gapOverlay) {
        openFocus?.let { tripEmphasis(it, dayItems) }
            ?: stayMap?.let { stayEmphasis(it.overlay, it.field.places) }
            ?: gapOverlay?.let(::gapEmphasis)
    }
    val subject = rememberSubjectTrack(openTrip)?.takeIf { it.points.size >= KeepRule.MIN_LINE_POINTS }
    val split = remember(load.lines, emphasis, subject != null) { dayLineSplit(load.lines, emphasis, drawnFromFixes = subject != null) }
    // The recording opened over the day is drawn as the subject, from the fixes its sheet reads.
    val liveSplit = remember(live.lines, emphasis, subject != null) { dayLineSplit(live.lines, emphasis, drawnFromFixes = subject != null) }
    val shownLive = liveSplit.shown
    val mutedLive = liveSplit.muted
    val opening = !state.framing.pastOpening
    val touching = openOverlay?.touching?.tracks.orEmpty()
    val muted = remember(split.muted, mutedLive, touching) { mutedUnderStay(split.muted, mutedLive, touching) }
    val shownPlaces = remember(places, openPlaces) { openPlaces?.let { stayDayPlaces(places, it) } ?: places }
    val unmutedPlaces = emphasis?.placeKeys
    val frame = remember(split, liveSplit, places, emphasis, summaries, opening) {
        emphasis?.framed ?: mapTabFrame(
            lineCorners = (split.framed + liveSplit.framed).flatMap { it.corners?.toList().orEmpty() },
            dayPlaces = places.filter { emphasis == null || it.key in emphasis.placeKeys }.map { it.marker.location },
            // Drawn or not: a page opening on an empty day starts over the ground the history covers.
            allPlaces = summaries.orEmpty().filter { it.isListed }.map { it.anchor },
            opening = opening,
        )
    }

    var restingPx by remember { mutableIntStateOf(0) }
    var restedFor by remember { mutableStateOf<Opened?>(null) }
    // While deriving, `shown` is empty, so the day's tracks would count as loaded and `frame` would fit the whole history.
    val ready = historyShown != HistoryShown.Deriving && summaries != null && load.complete && live.complete && restingPx > 0
    val drawing = DayDrawing(split.shown, shownLive, muted, mutedLive, subject, shownPlaces, unmutedPlaces, frame, openOverlay)
    val drawn = rememberDrawnDay(drawing, ready)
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
            state.framing = state.framing.framed(day, state.homeRequest, emphasis)
            state.coveredPx = restingPx
        }
    }

    val myLocation = rememberMyLocation(viewModel::say, keeper = state)
    val liveFix = remember(lines.liveFixes) { lines.liveFixes?.let { liveFixOf(it, AndroidDistance) } }
    LaunchedEffect(liveFix) { myLocation.onLiveFix(liveFix) }
    val liveOpened = selection.takeIf { openFocus?.trip?.endedAt == null && tripShown }
    DisposableEffect(liveOpened) {
        if (liveOpened != null) myLocation.followLive()
        onDispose { if (liveOpened != null) myLocation.leaveLive() }
    }
    // The day's frame and the recording's own hold its head; another trip's, a stay's or a gap's frame does not.
    val framedHead = liveFix?.at?.takeIf { !openShown || liveOpened != null }
    val actions = timelineRowActions(
        viewModel,
        undo,
        onOpen = { state.openTrip(TripSelection(it, whole = false)) },
        onOpenTrip = { state.openTrip(TripSelection(it, whole = true)) },
        onReplay,
        onOpenStay = state::openStay,
        onOpenGap = state::openGap,
    )
    val writes = rememberTripWrites(viewModel, undo, state::close)
    val staySheet = remember { StaySheetState() }
    val creditLine = remember { CreditLine() }
    var offerPx by remember { mutableIntStateOf(0) }
    var actionsPx by remember { mutableIntStateOf(0) }
    val recorder = rememberMapRecorder(autoOn, setup.complete)
    val readyNote = if (recorder.ready) stringResource(R.string.maptab_ready_for_trip) else null
    val lowerKeys = remember { LowerKeys() }

    MapSheetPage(
        topBar = {},
        subject = when {
            awaited -> null
            turn != null && tripShown -> Shown.OpenTrip(turn, sheets)
            openStay != null -> Shown.OpenStay(openStay)
            openGap != null -> Shown.OpenGap(openGap)
            else -> Shown.Day(day)
        },
        lowerKey = lowerKeys.keyFor(openTrip != null) ?: gapSheet.lowerKey.takeIf { openGap != null },
        // The tabs' own bar takes the navigation bar's inset.
        bottomInset = WindowInsets(0, 0, 0, 0),
        topInset = WindowInsets.statusBars,
        size = when {
            openShown -> SheetSize.WrapsInSteps
            else -> SheetSize.Stops(halfShare = 0.5f)
        },
        hasMiddle = stayHasMiddle(openStay),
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
                // Stopping following frames the map again, as the reset button does.
                frameKey = state.framing to state.refitRequest,
                frameComplete = drawn.complete,
                camera = state.camera,
                kept = state.map,
                coveredPx = state.coveredPx,
                obscured = { creditLine.insets(obscured(), opened = openShown).let { it.copy(top = it.top + offerPx, topEnd = it.top + actionsPx) } },
                goTo = myLocation.goTo,
                mark = myLocation.mark,
                liveHead = framedHead,
                keepLiveHead = !myLocation.following,
                onUserMove = myLocation::onUserMove,
                onOpenPlace = onOpenPlace,
                modifier = Modifier.fillMaxSize(),
                opened = drawn.value.opened,
                topStart = stayMap?.chip,
                corner = { MyLocationControl(myLocation) },
            )
            // Laid over the map rather than above it, which would resize it as the card comes and goes.
            Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().onSizeChanged { offerPx = it.height }) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                    RecordingOfferCard(recorder.offer, setup, onTurnOn, onGrantSetupStep, Modifier.padding(start = MapInset, top = 8.dp, bottom = 8.dp))
                }
                // Holds the card clear of the panel and the frame below its first button.
                Spacer(Modifier.size(MapTabActionsReserve))
            }
            MapTabActions(
                onOpenSettings,
                { onAddTrip(state.day) },
                onOpenMissing,
                Modifier.align(Alignment.TopEnd).statusBarsPadding().onSizeChanged { actionsPx = it.height },
            )
        },
    ) { subject, sheet ->
        DayOrTrip(
            trip = subject as? Shown.Open,
            day = {
                val todayEnd = TodayEnd(readyNote, standIn) { background ->
                    recorder.fixWait?.let { SpineRecorderWait(it, background) }
                    if (recorder.canStart) SpineStartTrip(background) { LocationRecordingService.instance?.startByHand() }
                }
                DayPages(day, history, state, itemsByDay, awayDays, actions, sheet, onOpenJourney, todayEnd)
            },
        ) { open ->
            when (open) {
                is Shown.OpenTrip -> TripSheetPages(
                    open.turn,
                    open.sheets,
                    sheet,
                    viewModel,
                    onTurn = state::turnTo,
                    onPick = { page ->
                        lowerKeys.picked()
                        state.turnTo(page)
                    },
                    onClose = { state.close() },
                    onEditTrip = onEditTrip,
                    onDelete = writes.onDelete,
                    onShowOnTimeline = null,
                )

                is Shown.OpenStay -> StayPageRows(open.detail, sheet, viewModel, stayWrites, staySheet, onOpenPlace, onClose = { state.close() }, onShowOnTimeline = null)

                is Shown.OpenGap -> GapPageRows(open.detail, sheet, gapSheet, gapActions, saving, onOpenPlace, onClose = { state.close() }, onShowOnTimeline = null)
            }
        }
    }
    if (tripSheet != null) TripSheetDialogs(tripSheet, viewModel, writes.onSplit, writes.onDelete)
    StaySheetDialogs(openStay, staySheet, stayWrites)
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

/** What the tab's sheet is about: the day, or the trip or stay opened over it. */
private sealed interface Shown {
    data class Day(val day: LocalDate) : Shown

    sealed interface Open : Shown

    class OpenTrip(val turn: TripTurn, val sheets: Map<TripSelection, TripSheet>) : Open

    class OpenStay(val detail: StayDetail) : Open

    class OpenGap(val detail: GapDetail) : Open
}

@Composable
private fun DayPages(
    shownDay: LocalDate,
    history: ClosedRange<LocalDate>?,
    state: MapTabState,
    itemsByDay: Map<LocalDate, List<TimelineItem>>,
    awayDays: Map<LocalDate, AwayDay>,
    actions: TimelineRowActions,
    sheet: SheetSlots,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    todayEnd: TodayEnd,
) {
    DayPager(shownDay, history, onTurn = { state.day = it }, Modifier.fillMaxSize()) { pageDay ->
        val pageItems = itemsByDay[pageDay].orEmpty()
        Column {
            // Only the shown day's date bar is measured as the peek: a neighbor's would move the
            // sheet mid-swipe, and the bar is the one part every day draws at one height.
            Column((if (pageDay == shownDay) sheet.peek else Modifier).padding(bottom = LoweredBarGap)) {
                DaySelector(pageDay, history) { state.day = it }
            }
            DayRows(pageItems, todayEnd.takeIf { pageDay == LocalDate.now(timelineZone()) }, actions, sheet.endPadding) {
                DaySummary(awayDays[pageDay], pageItems, onOpenJourney)
            }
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
    val opened: OpenOverlay?,
)

/**
 * What only today's page carries: the [note] on its stay still going, what [standIn] for a history with no rows yet,
 * and the [openEnd] the day runs on into.
 */
internal class TodayEnd(
    val note: String?,
    val standIn: (@Composable () -> Unit)?,
    val openEnd: @Composable (background: Color) -> Unit,
)

/** A history with no rows to show is shown on today, where its stand-in is, whatever day was chosen. */
internal fun dayShown(chosen: LocalDate, hasRows: Boolean, today: LocalDate): LocalDate = if (hasRows) chosen else today

/** A day's rows, with [today] given only to today's page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayRows(
    items: List<TimelineItem>,
    today: TodayEnd?,
    actions: TimelineRowActions,
    endPadding: Dp,
    summary: @Composable () -> Unit,
) {
    val background = BottomSheetDefaults.ContainerColor
    if (items.isEmpty()) {
        Column {
            summary()
            val standIn = today?.standIn
            if (standIn != null) standIn() else EmptyState(stringResource(R.string.timeline_map_empty_day), Modifier.fillMaxWidth().padding(24.dp))
            today?.openEnd?.invoke(background)
        }
        return
    }
    DaySpine(items, anchoredAtEnd = today != null, actions, endPadding, background, today?.note, openEnd = today?.openEnd, header = summary)
}
