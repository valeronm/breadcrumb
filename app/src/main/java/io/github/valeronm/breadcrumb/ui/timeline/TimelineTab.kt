package io.github.valeronm.breadcrumb.ui.timeline

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.activityTotals
import io.github.valeronm.breadcrumb.domain.timeline.dayCategoryTotals
import io.github.valeronm.breadcrumb.domain.travel.TravelDeriver
import io.github.valeronm.breadcrumb.domain.travel.TravelNaming
import io.github.valeronm.breadcrumb.ui.DayHeading
import io.github.valeronm.breadcrumb.ui.DerivingState
import io.github.valeronm.breadcrumb.ui.EmptyState
import io.github.valeronm.breadcrumb.ui.FastScroller
import io.github.valeronm.breadcrumb.ui.LocalDateDialog
import io.github.valeronm.breadcrumb.ui.OperationProgressBar
import io.github.valeronm.breadcrumb.ui.RestoreOrImportButton
import io.github.valeronm.breadcrumb.ui.SweepStatus
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.UndoSnackbar
import io.github.valeronm.breadcrumb.ui.ViewSwitchRow
import io.github.valeronm.breadcrumb.ui.activityColor
import io.github.valeronm.breadcrumb.ui.activityIcon
import io.github.valeronm.breadcrumb.ui.categoryColor
import io.github.valeronm.breadcrumb.ui.format.activityLabel
import io.github.valeronm.breadcrumb.ui.format.distanceText
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.format.rememberDayLabel
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.gapBelowContent
import io.github.valeronm.breadcrumb.ui.groupedRowShape
import io.github.valeronm.breadcrumb.ui.headingScrollStops
import io.github.valeronm.breadcrumb.ui.icon
import io.github.valeronm.breadcrumb.ui.map.JourneyLineLoad
import io.github.valeronm.breadcrumb.ui.map.KeptMap
import io.github.valeronm.breadcrumb.ui.map.MapCard
import io.github.valeronm.breadcrumb.ui.map.MapLibreJourneyMap
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.rememberDrawnDay
import io.github.valeronm.breadcrumb.ui.map.rememberJourneyLines
import io.github.valeronm.breadcrumb.ui.map.rememberRecordingLine
import io.github.valeronm.breadcrumb.ui.map.rememberStayPlaces
import io.github.valeronm.breadcrumb.ui.rowCardColors
import io.github.valeronm.breadcrumb.ui.stickyHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import kotlin.time.Duration.Companion.milliseconds
import io.github.valeronm.breadcrumb.data.Settings as AppSettings

/**
 * The day whose rows top the Timeline's viewport, published for the top bar's add-trip action —
 * a trip added while looking at a day is usually a trip on it. Read on tap rather than observed:
 * a plain holder, not snapshot state, so scrolling recomposes nothing above the tab. [read]
 * returns null wherever there is no list to ask (the empty and restoring states).
 */
internal class TimelineViewedDay {
    var read: () -> LocalDate? = { null }
}

/**
 * A one-shot request to the Timeline from another screen. One slot for every kind, consumed by
 * the view that answers it and handed back empty through `onJumpShown`, so the value a view
 * composed with is never mistaken for one that arrived while it was up. A request identical to
 * one still pending is the same write and collapses into it — harmless, since every kind lands in
 * one place whether asked once or twice.
 */
internal sealed interface TimelineJump {
    /**
     * A request landing on one row, found by [matches]; where the row is gone (a re-derivation
     * moved it), the day holding [anchorMs] stands in.
     */
    sealed interface Row : TimelineJump {
        val anchorMs: Long

        fun matches(item: TimelineItem): Boolean
    }

    /** Land on this stay. */
    data class Visit(val stay: StayDeriver.Stay) : Row {
        override val anchorMs: Long get() = stay.start

        // Multi-day stays are sliced per day, but the first slice keeps the stay's original start.
        override fun matches(item: TimelineItem): Boolean =
            item is TimelineItem.StayItem &&
                item.stay.afterTrackId == stay.afterTrackId &&
                item.stay.start == stay.start
    }

    /**
     * Land on this gap at its departure end, or at its arrival end — a gap longer than a day is two
     * rows, one per end. [gap] may be the derivation's or either half the slicer cut from it: a half
     * keeps the real bound it holds, which is the one [anchorMs] reads.
     */
    data class Gap(val gap: StayDeriver.Gap, val atDeparture: Boolean) : Row {
        override val anchorMs: Long get() = gap.boundAt(departure = atDeparture)

        override fun matches(item: TimelineItem): Boolean =
            item is TimelineItem.GapItem &&
                item.gap.afterTrackId == gap.afterTrackId &&
                (if (atDeparture) item.holdsDeparture else item.holdsArrival)
    }

    /** Land on this trip's row. */
    data class TripRow(val trip: Trip) : Row {
        override val anchorMs: Long get() = trip.startedAt

        override fun matches(item: TimelineItem): Boolean =
            item is TimelineItem.TrackItem && item.trip.parts.any { it.id == trip.main.id }
    }

    /** Land on this day — a journey's day, or the map's parting day on a return to the list. */
    data class Day(val date: LocalDate) : TimelineJump

    /** Back to today — the open tab tapped again. */
    data object Home : TimelineJump
}

private enum class TimelinePage(@StringRes val labelRes: Int) {
    LIST(R.string.timeline_view_list),
    MAP(R.string.timeline_view_map),
}

/** One instance for the switch's sake: a list rebuilt per pass would recompose it per pass too. */
private val timelinePageLabels = TimelinePage.entries.map { it.labelRes }

/** The Timeline tab: the day-by-day list and one day on a map, two views under a [ViewSwitchRow]. */
@Composable
internal fun TimelineTab(
    /** Null while the derivation is still running — see [TrackListViewModel.timeline]. */
    items: List<TimelineItem>?,
    viewModel: TrackListViewModel,
    undo: UndoSnackbar,
    /** The request pending from another screen, if any — see [TimelineJump]. */
    jump: TimelineJump?,
    onJumpShown: () -> Unit,
    viewedDay: TimelineViewedDay,
    onOpen: (trackId: Long) -> Unit,
    onOpenTrip: (mainId: Long) -> Unit,
    onOpenPlace: (String) -> Unit,
    /** Open the journey detail — the band over a day inside one is the way in from here. */
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    onOpenGap: (afterTrackId: Long) -> Unit,
    onOpenStay: (afterTrackId: Long) -> Unit,
    onReplay: (TrackSummary) -> Unit,
    /** Open the Record tab — the recording row's tap, that being where the recording draws live. */
    onOpenRecording: () -> Unit,
    onOpenData: () -> Unit,
    keptMap: KeptMap,
) {
    // No list, no day — the empty and restoring branches below return before a real reader is
    // installed, and a closure left over from a previous composition would read dead state.
    viewedDay.read = { null }

    // Gated above the switch rather than per view: both views would show the same blank.
    val shown = shownTimeline(items, viewModel, onOpenData) ?: return

    // The two views are one timeline looked at two ways, so they share their day: a switch to the
    // map opens it on the day being read, and a return to the list lands on the day the map was
    // moved to. Saveable so the shared day survives process death; today until the list says
    // otherwise, the map answering "where was I" and today being the day that is usually about.
    var mapDay by rememberSaveable { mutableStateOf(LocalDate.now(timelineZone())) }
    // Which view is showing — a standing preference about how you read your timeline, persisted
    // as the Places tab's is: the two tabs wear the same switch, and the same choice should
    // survive the same way. A remembered map is never a map of some past day: the shared day
    // above resets to today on a fresh open. Only the switch itself writes the preference — a
    // date tapped into the map and a jump target landing on the list are errands, and a
    // recreation mid-errand returns to the preferred view.
    val context = LocalContext.current
    var page by remember {
        mutableStateOf(if (AppSettings.timelineViewMap(context)) TimelinePage.MAP else TimelinePage.LIST)
    }
    // The day the map was entered on. A return to the list scrolls only if the map moved off it —
    // a glance at the day being read and back must not cost the reading position. Every route to
    // the map rewrites it, so the initial value is never compared; it only has to be some day.
    var mapOpenedOn by rememberSaveable { mutableStateOf(mapDay) }
    // The map's parting request to the list, consumed by the same jump a journey tap sends.
    var mapDayTarget by remember { mutableStateOf<LocalDate?>(null) }

    // The list view's own reader; the holder handed in answers for whichever view is showing, so a
    // trip added while looking at a day's map starts on that day just as it does from the list.
    val listViewedDay = remember { TimelineViewedDay() }
    viewedDay.read = {
        if (page == TimelinePage.MAP) mapDay else listViewedDay.read()
    }
    // The holder outlives this tab (it belongs to the top bar's scope): a closure left behind
    // would pin the composition it captured after the tab is gone.
    DisposableEffect(viewedDay) {
        onDispose { viewedDay.read = { null } }
    }

    val switchTo = { selected: TimelinePage ->
        when (selected) {
            // Read before the switch composes anything: the reader answers for the list only
            // while it is on screen. Falls back to the map's last day when the list cannot
            // say (it is what the map held, which is as synced as the tab can be).
            TimelinePage.MAP -> {
                val day = listViewedDay.read() ?: mapDay
                mapDay = day
                mapOpenedOn = day
                page = TimelinePage.MAP
            }

            TimelinePage.LIST -> {
                if (mapDay != mapOpenedOn) mapDayTarget = mapDay
                page = TimelinePage.LIST
            }
        }
        AppSettings.setTimelineViewMap(context, selected == TimelinePage.MAP)
    }

    // The tab's half of a landing, taken before either view sees it and total over the kinds, so
    // which view a request is bound for is settled in one place. A Row or a Day is the list's to
    // consume — its effects only run while the list is composed, so a request arriving while the
    // map is showing would otherwise wait forever; straight to the list rather than through
    // [switchTo], since the request carries its own destination and the map's parting day would
    // race it. Home is the open tab tapped again, and the list answers it by running itself to its
    // top, leaving only the map's home — today — to be answered here, where the showing view is
    // known. [mapOpenedOn] deliberately stays put: home means today on both views, so a later
    // return to the list should land there too.
    SideEffect(jump) {
        when (jump) {
            is TimelineJump.Row, is TimelineJump.Day -> page = TimelinePage.LIST

            TimelineJump.Home ->
                if (page == TimelinePage.MAP) {
                    mapDay = LocalDate.now(timelineZone())
                    onJumpShown()
                }

            null -> Unit
        }
    }

    // The journey context both views draw — which days sit inside a trip, and where. Derived at
    // the tab rather than per view: a view is disposed on switching away and would rebuild the
    // index per switch (the reasoning PlacesTab keeps for its map dots).
    val awayDays = rememberAwayDays(viewModel)

    // Each view keeps its state across switches — above all the list's scroll position, which is
    // what makes "only if the map moved" above worth deciding.
    val viewStateHolder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        ViewSwitchRow(
            labelsRes = timelinePageLabels,
            selectedIndex = page.ordinal,
            modifier = Modifier.padding(horizontal = 16.dp),
            onSelect = { switchTo(TimelinePage.entries[it]) },
        )
        when (page) {
            TimelinePage.LIST -> viewStateHolder.SaveableStateProvider(TimelinePage.LIST) {
                TimelineListPage(
                    items = shown,
                    viewModel = viewModel,
                    undo = undo,
                    // One slot, two senders: a request from another screen outranks the map's
                    // parting day — it is the fresher intention, and the map's day is dropped
                    // with it rather than scrolled to a moment later.
                    jump = jump ?: mapDayTarget?.let(TimelineJump::Day),
                    onJumpShown = {
                        mapDayTarget = null
                        onJumpShown()
                    },
                    viewedDay = listViewedDay,
                    onOpen = onOpen,
                    onOpenTrip = onOpenTrip,
                    onOpenJourney = onOpenJourney,
                    onOpenGap = onOpenGap,
                    onOpenStay = onOpenStay,
                    onReplay = onReplay,
                    onOpenRecording = onOpenRecording,
                    awayDays = awayDays,
                )
            }

            TimelinePage.MAP -> viewStateHolder.SaveableStateProvider(TimelinePage.MAP) {
                TimelineMapPage(
                    items = shown,
                    viewModel = viewModel,
                    day = mapDay,
                    away = awayDays[mapDay],
                    onSelectDay = { mapDay = it },
                    onOpenPlace = onOpenPlace,
                    onOpenJourney = onOpenJourney,
                    keptMap = keptMap,
                )
            }
        }
    }
}

/** Draws the state that replaces the rows, and returns null while one does. */
@Composable
internal fun shownTimeline(
    items: List<TimelineItem>?,
    viewModel: TrackListViewModel,
    onOpenData: () -> Unit,
    stateModifier: Modifier = Modifier,
): List<TimelineItem>? {
    // Held on the empty/progress screen for the whole restore or import, not just while the list
    // is empty: the first inserted batch would otherwise replace this screen (and its progress
    // text) with a timeline that keeps re-deriving as tracks pour in. The finished timeline appears
    // at once.
    val restoreProgress by viewModel.importExport.restoreProgress.collectAsStateWithLifecycle()
    val googleImportProgress by viewModel.importExport.googleTimelineImportProgress.collectAsStateWithLifecycle()
    val recording by viewModel.recordingRow.collectAsStateWithLifecycle()
    // In priority order: a restore or import outranks everything, since that screen reports its
    // progress for the whole run; then "not derived yet"; then a history that really is empty.
    when {
        restoreProgress != null || googleImportProgress != null -> EmptyTracksState(viewModel, onOpenData, stateModifier)

        items == null -> DerivingState(stateModifier.fillMaxSize())

        // A recording alone is not an empty history: the list shows its row.
        items.isEmpty() && recording == null -> EmptyTracksState(viewModel, onOpenData, stateModifier)

        // The trailing stay closes at the recording's start.
        else -> return remember(items, recording) { recording?.let { listOf(it) + items } ?: items }
    }
    return null
}

@Composable
private fun TimelineListPage(
    items: List<TimelineItem>,
    viewModel: TrackListViewModel,
    undo: UndoSnackbar,
    jump: TimelineJump?,
    onJumpShown: () -> Unit,
    viewedDay: TimelineViewedDay,
    onOpen: (trackId: Long) -> Unit,
    onOpenTrip: (mainId: Long) -> Unit,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    onOpenGap: (afterTrackId: Long) -> Unit,
    onOpenStay: (afterTrackId: Long) -> Unit,
    onReplay: (TrackSummary) -> Unit,
    onOpenRecording: () -> Unit,
    awayDays: Map<LocalDate, AwayDay>,
) {
    val context = LocalContext.current

    val groups = remember(items) { groupTimelineByDay(items) }
    val listState = rememberLazyListState()
    val dayLabelOf = rememberDayLabel()
    val dayAnchors = remember(groups) { headingScrollStops(groups.map { it.date to it.items.size }) }
    // The topmost visible item's group: the last anchor at or above it — the anchors are parallel
    // to [groups], so the span arithmetic stays theirs alone. Run only when the holder is asked,
    // never per scroll frame.
    viewedDay.read = {
        val first = listState.firstVisibleItemIndex
        dayAnchors.indexOfLast { it.itemIndex <= first }.takeIf { it >= 0 }?.let { groups[it].date }
    }
    // The holder outlives this view (it belongs to the tab, which answers for it while the map is
    // showing): a closure left behind would pin the whole day-group derivation of a list no longer
    // on screen.
    DisposableEffect(viewedDay) {
        onDispose { viewedDay.read = { null } }
    }
    // The just-landed-on row's key: its card tints briefly so the eye finds it, then fades.
    // Watched through [snapshotFlow] rather than held as an effect's key, which would read it in
    // this function's own restart scope — the one the lazy list's intervals are built in, so a
    // highlight arriving and again fading would rebuild every day in the history. [collectLatest]
    // so a jump landing mid-fade restarts the fade rather than queueing behind it.
    var highlightKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { highlightKey }.filterNotNull().collectLatest {
            delay(1800.milliseconds)
            highlightKey = null
        }
    }
    // The request pending from elsewhere, answered against the rows as grouped — a landing needs
    // the anchors, so this re-runs when they change and the request is consumed once it has been
    // put on screen.
    val homeScroll = rememberCoroutineScope()
    LaunchedEffect(jump, groups) {
        when (jump) {
            null -> return@LaunchedEffect

            // Consumed as the scroll starts, not as it ends: the animation suspends, and a tab
            // switch cancelling it mid-way would otherwise leave the request pending to replay on
            // the way back, over the reading position it restores. Consuming it restarts this
            // effect, so the scroll runs in a scope of its own. animateScrollToItem jumps most
            // of the way and animates the last stretch, so this reads as a fast return from
            // anywhere in a multi-thousand-row history rather than a long fling.
            TimelineJump.Home -> {
                onJumpShown()
                homeScroll.launch { listState.animateScrollToItem(0) }
                return@LaunchedEffect
            }

            is TimelineJump.Row -> {
                val hit = groups.indices.firstNotNullOfOrNull { g ->
                    groups[g].items.indexOfFirst(jump::matches).takeIf { it >= 0 }?.let { g to it }
                }
                if (hit != null) {
                    val (g, i) = hit
                    val heading = dayAnchors[g].itemIndex
                    // The pinned heading covers the target, and a journey day's runs to several rows.
                    // scrollToItem lays the list out before returning.
                    listState.scrollToItem(heading + 1 + i)
                    listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == heading }
                        ?.let { listState.scrollBy(-it.size.toFloat()) }
                    highlightKey = groups[g].items[i].rowKey()
                } else {
                    // By instant, not by date: the target arrives from a place screen carrying no
                    // zone, and dating it on the device's clock would miss the day a foreign stay
                    // was filed under. Groups descend, so the first whose oldest row is at or
                    // before the target holds it.
                    groups.indexOfFirst { it.items.last().startedAt <= jump.anchorMs }
                        .takeIf { it >= 0 }
                        ?.let { listState.scrollToItem(dayAnchors[it].itemIndex) }
                }
            }

            // A journey's *latest* day, where the block starts as the eye meets it, the rows
            // running newest first. The exact day is looked for before the nearest one because the
            // dates are no longer monotonic: a westward crossing can put an earlier date on a later
            // row (leave Tokyo on the 18th, land in Honolulu on the 17th), so "the first group at
            // or before" can walk past the day that is actually there. It stays as the fallback
            // for a journey whose last day holds no rows at all.
            is TimelineJump.Day -> {
                val date = jump.date
                val group = groups.indexOfFirst { it.date == date }.takeIf { it >= 0 }
                    ?: groups.indexOfFirst { it.date <= date }.takeIf { it >= 0 }
                    ?: groups.lastIndex
                if (group >= 0) listState.scrollToItem(dayAnchors[group].itemIndex)
            }
        }
        onJumpShown()
    }
    val actions = timelineRowActions(
        viewModel, undo, onOpen, onOpenTrip, onReplay, onOpenRecording, onOpenStay, onOpenGap,
    )
    val look = SpineLook(MaterialTheme.colorScheme.background, newestOnTop = true, swipes = true)
    Box(Modifier.fillMaxSize()) {
        // Above the list, not inside it: dayAnchors counts lazy indices from zero, so a leading
        // item would put the fast scroller and the visit jump one row out for the sweep's
        // duration — and a progress banner that scrolls away is not much of one.
        Column(Modifier.fillMaxSize()) {
            SweepBanner(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // No padding at the top: content padding does not clip, so rows scroll *through* it
                // while the sticky header pins below it, leaving a strip where the day being left
                // behind shows above the day being read. The header's own top padding gives the
                // list its breathing room instead, and rows pass under an opaque header.
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                groups.forEach { group ->
                    val dayItems = group.items
                    val dayTracks = dayItems.trackParts()
                    val away = awayDays[group.date]
                    // Even above and below: the panel sits between two days' rows and belongs to neither edge.
                    stickyHeading(key = group.headingKey, padding = PaddingValues(vertical = 8.dp)) {
                        DayPanel(PaddingValues(start = 12.dp, top = 4.dp, end = 4.dp, bottom = 4.dp)) {
                            val label = dayLabelOf(group.date)
                            DayHeader(
                                label = label,
                                dayTracks = dayTracks,
                                dayItems = dayItems,
                                away = away,
                                onOpenJourney = onOpenJourney,
                            ) {
                                viewModel.importExport.shareTracks(dayTracks.map { it.id }) { intent ->
                                    if (intent != null) context.startActivity(intent)
                                }
                            }
                        }
                    }
                    items(dayItems, key = { it.rowKey() }) { item ->
                        SpineEntry(item, look, actions, highlighted = item.rowKey() == highlightKey)
                    }
                }
            }
        }
        FastScroller(
            state = listState,
            stops = dayAnchors,
            contentDescription = stringResource(R.string.timeline_scroll_to_day),
            label = { dayLabelOf(it) },
        )
    }
}

internal fun List<TimelineItem>.trackParts(): List<TrackSummary> =
    filterIsInstance<TimelineItem.TrackItem>().flatMap { it.trip.parts }

/**
 * Indexed once per emission rather than filtered per day step: filing is time-zone arithmetic per
 * row, and an arrow tap re-asking it of the whole history would pay O(history) for a handful of
 * rows. groupBy welds a crossing's repeated date into one entry, which is right here — the map
 * shows the whole date, however many runs the list cut it into.
 */
@Composable
internal fun rememberItemsByDay(items: List<TimelineItem>): Map<LocalDate, List<TimelineItem>> =
    remember(items) { items.groupBy { it.filedOn } }

/** [liveFixes] are the good fixes of the recording open on the day, if one is. */
internal class DayLines(val recorded: JourneyLineLoad, val live: JourneyLineLoad, val liveFixes: List<TrackPoint>?)

@Composable
internal fun rememberDayLines(
    viewModel: TrackListViewModel,
    dayItems: List<TimelineItem>,
    dayTracks: List<TrackSummary>,
): DayLines {
    val recorded = rememberJourneyLines(viewModel.journeyPolylines, dayTracks, clearOnReload = true)
    val recording = dayItems.firstNotNullOfOrNull { it as? TimelineItem.RecordingItem }
    val openTrackFixes by viewModel.openTrackFixes.collectAsStateWithLifecycle()
    val liveFixes = recording?.let { openTrackFixes?.takeIf { f -> f.trackId == it.trackId }?.good }
    val live = recording?.let { rememberRecordingLine(it, liveFixes) }
        ?: JourneyLineLoad(emptyList(), complete = true)
    return DayLines(recorded, live, liveFixes)
}

@Composable
internal fun rememberAwayDays(viewModel: TrackListViewModel): Map<LocalDate, AwayDay> {
    val travels by viewModel.travels.collectAsStateWithLifecycle()
    return remember(travels) { awayDaysOf(travels.orEmpty(), timelineZone()) }
}

/**
 * One day of the timeline on a map: its tracks colored by activity and the places its stays
 * resolved to, in the journey map's vocabulary — same lines, same pins, one day at a time.
 *
 * The lines are loaded per selected day rather than history-wide: a day is a handful of tracks,
 * and the polyline cache makes stepping back to a recent day a cache hit. The load restarts from
 * empty on a day switch so the frame taken for the new day never covers the old day's lines, while
 * the map keeps the last loaded day drawn until the new one is whole.
 */
@Composable
private fun TimelineMapPage(
    items: List<TimelineItem>,
    viewModel: TrackListViewModel,
    day: LocalDate,
    /** The journey [day] belongs to, if any — the same band and marker the list's header carries,
     *  so a day says where it stands in a trip whichever way it is being read. */
    away: AwayDay?,
    onSelectDay: (LocalDate) -> Unit,
    onOpenPlace: (String) -> Unit,
    /** Open the journey detail — the band over a day inside one is the way in, as on the list. */
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    keptMap: KeptMap,
) {
    val dayItems = rememberItemsByDay(items)[day].orEmpty()
    val dayTracks = remember(dayItems) { dayItems.trackParts() }
    val lines = rememberDayLines(viewModel, dayItems, dayTracks)
    val load = lines.recorded
    val live = lines.live
    val recording = dayItems.firstNotNullOfOrNull { it as? TimelineItem.RecordingItem }

    val placeSummaries by viewModel.places.collectAsStateWithLifecycle()
    val mergeableAnchors by viewModel.mergeableAnchors.collectAsStateWithLifecycle()
    val mapPlaces = rememberStayPlaces(dayItems, placeSummaries, mergeableAnchors)
    val empty = dayTracks.isEmpty() && mapPlaces.isEmpty() && recording == null
    val drawn = rememberDrawnDay(MapDay(day, load.lines, live.lines, mapPlaces, empty), ready = load.complete && live.complete)

    Column(Modifier.fillMaxSize()) {
        DaySelector(day, onSelect = onSelectDay)
        away?.let { TravelHeading(it, Modifier.padding(horizontal = 16.dp)) { onOpenJourney(it.summary) } }
        // The same figures the list's day header states, so the two views describe a day alike.
        // Zero-height on an empty day, whose message below says all there is to say.
        DayTotals(
            dayTracks = dayTracks,
            dayItems = dayItems,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
        // Read off the drawn day, so a day loading after an empty one opens its map whole rather than gliding in from nowhere.
        if (drawn.value.empty) {
            // The day, not the history, is empty — a bare basemap would read as a broken map.
            EmptyState(
                stringResource(R.string.timeline_map_empty_day),
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
            )
        } else {
            MapCard(Modifier.weight(1f).fillMaxWidth()) {
                MapLibreJourneyMap(
                    lines = drawn.value.lines,
                    liveLines = drawn.value.liveLines,
                    places = drawn.value.places,
                    frameKey = drawn.value.day,
                    linesComplete = drawn.complete,
                    liveComplete = drawn.complete,
                    onOpenPlace = onOpenPlace,
                    modifier = Modifier.fillMaxSize(),
                    kept = keptMap,
                )
            }
        }
    }
}

private data class MapDay(
    val day: LocalDate,
    val lines: List<JourneyLine>,
    val liveLines: List<JourneyLine>,
    val places: List<OverviewPlace>,
    val empty: Boolean,
)

/**
 * The map page's day: the arrows step it, the date itself opens a picker. The label is worded
 * exactly as the list's day headers are, so the two pages name a day the same way. The forward
 * arrow stops at today — the days ahead are empty by construction — while the picker is free to
 * jump anywhere, a hand-entered future trip being reachable that way. Neither goes before
 * [earliest], where one is given.
 */
@Composable
internal fun DaySelector(day: LocalDate, earliest: LocalDate? = null, onSelect: (LocalDate) -> Unit) {
    val today = LocalDate.now(timelineZone())
    val dayLabelOf = rememberDayLabel()
    var pickerOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onSelect(day.minusDays(1)) }, enabled = earliest == null || day > earliest) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.timeline_map_prev_day),
            )
        }
        TextButton(onClick = { pickerOpen = true }, modifier = Modifier.weight(1f)) {
            Text(
                dayLabelOf(day),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { onSelect(day.plusDays(1)) }, enabled = day < today) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.timeline_map_next_day),
            )
        }
    }
    if (pickerOpen) {
        // Composed only while open, so each opening starts the picker at the day being shown.
        LocalDateDialog(
            initial = day,
            confirmLabel = stringResource(R.string.common_ok),
            onConfirm = {
                pickerOpen = false
                onSelect(it)
            },
            onDismiss = { pickerOpen = false },
            days = earliest?.let { it..LocalDate.MAX },
        )
    }
}

/**
 * The journey a day belongs to. On the list it sits under the date and is **repeated on every day
 * of that journey**, which is the point there: a sticky header holds one row at a time, so a
 * heading that appeared once at the top of the block would scroll away and leave the days under it
 * unattributed. The map view shows the same heading for its one day, where nothing repeats.
 *
 * Named by where the journey was spent, falling back to the plain fact of being away when nothing in
 * it can be named. Nights and distance are not here — they would repeat on every header of a journey
 * to say something that does not change, and the Insights tab states them once.
 *
 * **How the nights were placed is deliberately not shown**: a journey resting partly on unplaced
 * nights looks the same as one placed throughout, because the difference is not something a reader
 * can act on.
 */
@Composable
internal fun TravelHeading(away: AwayDay, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        // The band is the journey's presence on this screen, so tapping it opens the journey —
        // same destination as the Insights row, from the other end.
        modifier = modifier.clickable(onClick = onOpen).padding(bottom = 2.dp),
    ) {
        // Shared with the Travel place category on purpose: a chip on a place and a heading over a
        // run of days are read in different places, and the same glyph means "a trip" in both.
        Icon(
            Icons.Filled.Luggage,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(14.dp),
        )
        // The day's place in the journey leads and the names follow: an unnamed journey still has
        // it to say, and a long name truncates before it does.
        val day = stringResource(R.string.timeline_away_day_of, away.ordinal, away.dayCount)
        val names = TravelNaming.title(away.summary.destinations)
        Text(
            if (names == null) day else "$day · $names",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ColumnScope.DayHeader(
    label: String,
    dayTracks: List<TrackSummary>,
    dayItems: List<TimelineItem>,
    away: AwayDay?,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    onShare: () -> Unit,
) {
    Row(
        // As tall with no share button as with one, so a date sits the same in every heading.
        modifier = Modifier.fillMaxWidth().heightIn(min = SHARE_BUTTON_SIZE),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DayHeading(label)
        // Share exports the day's tracks as GPX — nothing to offer on a day with only stays.
        if (dayTracks.isNotEmpty()) {
            // Compact: a full 48dp/24dp action on every header outweighs the content rows.
            IconButton(onClick = onShare, modifier = Modifier.size(SHARE_BUTTON_SIZE)) {
                Icon(
                    Icons.Filled.Share,
                    contentDescription = stringResource(R.string.timeline_share_day, label),
                    // Match the top bar's action-icon tint — plain onSurface reads too bright here.
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
    Column(Modifier.gapBelowContent(6.dp)) {
        away?.let { TravelHeading(it) { onOpenJourney(it.summary) } }
        DayTotals(dayTracks = dayTracks, dayItems = dayItems)
    }
}

private val SHARE_BUTTON_SIZE = 36.dp

/**
 * Spans the width the rows give to the gutter and the rail, so it shares no edge with them.
 * Nothing is drawn for a day with nothing to state.
 */
@Composable
internal fun DayPanel(padding: PaddingValues, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Layout(
        content = { Column(content = content) },
        modifier = modifier.padding(horizontal = 16.dp).background(rowCardColors(outlined = false).containerColor, groupedRowShape(0, 1)),
    ) { measurables, constraints ->
        val start = padding.calculateStartPadding(layoutDirection).roundToPx()
        val across = start + padding.calculateEndPadding(layoutDirection).roundToPx()
        val top = padding.calculateTopPadding().roundToPx()
        val along = top + padding.calculateBottomPadding().roundToPx()
        val placeable = measurables.single().measure(constraints.offset(-across, -along).copy(minWidth = 0, minHeight = 0))
        if (placeable.height == 0) {
            layout(0, 0) {}
        } else {
            layout(constraints.maxWidth, placeable.height + along) { placeable.placeRelative(start, top) }
        }
    }
}

/**
 * A day's totals — per-activity movement, then per-category time — shared by the list's day
 * headers and the map view's day so the two views state a day in the same figures.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DayTotals(
    dayTracks: List<TrackSummary>,
    dayItems: List<TimelineItem>,
    modifier: Modifier = Modifier,
) {
    val totals = remember(dayTracks) { activityTotals(dayTracks, System.currentTimeMillis()) }
    val categoryTotals = remember(dayItems) {
        dayCategoryTotals(dayItems, System.currentTimeMillis())
    }
    Column(modifier) {
        // Day totals per recorded activity, in the row style: tinted glyph + distance · duration.
        // Wrapping, whole figures at a time: a travel day holds a flight, a train, a walk and a
        // drive at once, and a row would crush whatever doesn't fit into a one-character column.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val context = LocalContext.current
            for (total in totals) {
                DayTotal(
                    icon = activityIcon(total.type),
                    description = activityLabel(context, total.activityType),
                    tint = activityColor(total.type),
                    text = "${distanceText(total.meters)} · ${durationText(total.durationMs)}",
                )
            }
        }
        // Where the day went, under what it covered — its own line rather than more of the one
        // above, so places and movement never interleave when either wraps.
        if (categoryTotals.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (total in categoryTotals) {
                    DayTotal(
                        icon = total.category.icon,
                        description = stringResource(total.category.labelRes),
                        // Group color, as the rows below wear it — the totals line then reads as the
                        // same palette the day's stays were drawn in.
                        tint = categoryColor(total.category),
                        text = durationText(total.durationMs),
                    )
                }
            }
        }
    }
}

/**
 * One figure in a day header's totals: a small tinted glyph and its number. Both lines are built from
 * this, so the glyph size, the gap and the type scale can't drift between them — they have to read as
 * one block, which is the whole reason the second line sits under the first.
 */
@Composable
private fun DayTotal(icon: ImageVector, description: String?, tint: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A day inside a travel: which one, and where in it.
 *
 * Two travels can share a boundary day (arrived home in the morning, left again that evening); the
 * later one wins it, which is also the one whose band the reader is scrolling into.
 */
internal class AwayDay(val summary: TravelNaming.Summary, val ordinal: Int, val dayCount: Int)

private fun awayDaysOf(travels: List<TravelNaming.Summary>, zone: ZoneId): Map<LocalDate, AwayDay> =
    buildMap {
        for (summary in travels) {
            val days = TravelDeriver.daysCovered(summary.travel, zone)
            days.forEachIndexed { index, date -> put(date, AwayDay(summary, index + 1, days.size)) }
        }
    }

/**
 * The zone to read a row in when nothing places it — an import with no usable endpoint, a stop in
 * the middle of an ocean, an atlas row this Android's tz database has never heard of. Resolved
 * per call rather than captured, so a device that changes zone mid-process moves with it.
 *
 * It is no longer *the* timeline zone: a row is sliced and read in the zone of the place it happened
 * in ([TimelineItem.zone]), which is the only way a stay abroad ends its day when that country's day
 * ended. What survives from when this was one global zone is the invariant behind it — whatever
 * clock a row's bounds were clamped to, every reader of those bounds must ask the same one.
 */
internal fun timelineZone(): ZoneId = ZoneId.systemDefault()

/** The clock to read a row on: the one it was sliced in, or the device's where nothing placed it.
 *  One reading, because a row dated on one clock and timed on another contradicts itself. */
internal val TimelineItem.clock: ZoneId get() = zone ?: timelineZone()

/**
 * The day a row is filed under. Filing takes **two** values — which instant, and on whose clock —
 * and pairing them is the whole of it: `filedAt` with the device's zone, or `startedAt` with the
 * row's own, both type-check and both are wrong. So the pairing is written once, here.
 */
internal val TimelineItem.filedOn: LocalDate get() = filedAt.toLocalDate(clock)

internal fun TimelineItem.rowKey(): String = when (this) {
    is TimelineItem.TrackItem -> "track:${trip.main.id}"
    is TimelineItem.RecordingItem -> "recording:$trackId"
    is TimelineItem.StayItem -> "stay:${stay.afterTrackId}:${stay.start}"
    is TimelineItem.GapItem -> "gap:${gap.start}"
}

/**
 * The Timeline's empty state, which also reports a restore or a Google Timeline import for as long
 * as one runs, wherever it was started.
 */
@Composable
internal fun restoringCount(done: Int, total: Int?): String =
    if (total == null) {
        pluralStringResource(R.plurals.timeline_restoring_count, done, done)
    } else {
        pluralStringResource(R.plurals.timeline_restoring_count_of, total, done, total)
    }

@Composable
internal fun googleImportingCount(done: Int, total: Int): String =
    pluralStringResource(R.plurals.timeline_google_importing_count_of, total, done, total)

@Composable
private fun EmptyTracksState(viewModel: TrackListViewModel, onOpenData: () -> Unit, modifier: Modifier) {
    val restoring by viewModel.importExport.restoreProgress.collectAsStateWithLifecycle()
    val importing by viewModel.importExport.googleTimelineImportProgress.collectAsStateWithLifecycle()
    val restore = restoring
    val import = importing
    val progress = restore ?: import
    val headline = when {
        restore != null -> R.string.timeline_restoring
        import != null -> R.string.timeline_google_importing
        else -> R.string.timeline_empty
    }
    val count = when {
        restore != null -> restoringCount(restore.tracksDone, restore.tracksTotal)

        import?.tracksTotal != null ->
            googleImportingCount(import.tracksDone, import.tracksTotal)

        else -> null
    }
    EmptyState(stringResource(headline), modifier.fillMaxSize().padding(24.dp)) {
        if (progress == null) {
            RestoreOrImportButton(viewModel, onOpenData)
            return@EmptyState
        }
        Spacer(Modifier.height(16.dp))
        count?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
        }
        OperationProgressBar(progress.tracksDone, progress.tracksTotal, Modifier.fillMaxWidth())
    }
}

/**
 * A history sweep, while it runs: distances and end times shift behind it as each track is
 * re-derived, so it says so instead of the list quietly rearranging itself. Determinate — a sweep
 * counts its work before starting it — and it removes itself when the sweep ends.
 *
 * It reads the sweep itself, and that is the point of it being a composable rather than a banner
 * the page hands progress to: a sweep emits a few times a second, and the page's own scope holds
 * the lazy list's content lambda, so a read up there re-runs the day groups over the whole history
 * once per tick. Here the emission restarts this and nothing else.
 */
@Composable
private fun SweepBanner(modifier: Modifier = Modifier) {
    val progress = SweepStatus.state.collectAsStateWithLifecycle().value ?: return
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(12.dp))
                // Short enough to sit beside the count on one line at phone widths; the weight
                // is the backstop, not the plan.
                Text(
                    stringResource(R.string.timeline_sweep),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "${progress.done} / ${progress.total}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(10.dp))
            OperationProgressBar(progress.done, progress.total, Modifier.fillMaxWidth())
        }
    }
}
