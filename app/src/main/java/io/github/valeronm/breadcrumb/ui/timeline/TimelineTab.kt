package io.github.valeronm.breadcrumb.ui.timeline

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.timeline.DayFigure
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.dayFigures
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.sqrt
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
    sharedDay: SharedDay,
    onOpen: (trackId: Long) -> Unit,
    onOpenTrip: (mainId: Long) -> Unit,
    onOpenPlace: (String) -> Unit,
    /** Open the journey detail — the pill on a day inside one is the way in from here. */
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    onOpenGap: (afterTrackId: Long) -> Unit,
    onOpenStay: (afterTrackId: Long) -> Unit,
    onReplay: (TrackSummary) -> Unit,
    onOpenData: () -> Unit,
    keptMap: KeptMap,
) {
    // No list, no day — the empty and restoring branches below return before a real reader is
    // installed, and a closure left over from a previous composition would read dead state.
    viewedDay.read = { null }

    // Gated above the switch rather than per view: both views would show the same blank.
    val shown = shownTimeline(items, viewModel, onOpenData) ?: return

    // Which view is showing — a standing preference about how you read your timeline, persisted
    // as the Places tab's is: the two tabs wear the same switch, and the same choice should
    // survive the same way. A remembered map is never a map of some past day: the shared day
    // resets to today on a fresh open. Only the switch itself writes the preference — a
    // date tapped into the map and a jump target landing on the list are errands, and a
    // recreation mid-errand returns to the preferred view.
    val context = LocalContext.current
    var page by remember {
        mutableStateOf(if (AppSettings.timelineViewMap(context)) TimelinePage.MAP else TimelinePage.LIST)
    }
    // The holder handed in answers for whichever view is showing, so a trip added while looking at
    // a day's map starts on that day just as it does from the list.
    viewedDay.read = {
        if (page == TimelinePage.MAP) sharedDay.day else sharedDay.list.read()
    }
    // The holder outlives this tab (it belongs to the top bar's scope): a closure left behind
    // would pin the composition it captured after the tab is gone.
    DisposableEffect(viewedDay) {
        onDispose { viewedDay.read = { null } }
    }

    val switchTo = { selected: TimelinePage ->
        if (selected == TimelinePage.MAP) sharedDay.leaveList()
        page = selected
        AppSettings.setTimelineViewMap(context, selected == TimelinePage.MAP)
    }

    // The tab's half of a landing, taken before either view sees it and total over the kinds, so
    // which view a request is bound for is settled in one place. A Row or a Day is the list's to
    // consume — its effects only run while the list is composed, so a request arriving while the
    // map is showing would otherwise wait forever; straight to the list rather than through
    // [switchTo], since the request carries its own destination and the map's parting day would
    // race it. Home is the open tab tapped again, and the list answers it by running itself to its
    // top, leaving only the map's home — today — to be answered here, where the showing view is
    // known. Home means today on every view, and moving the shared day there is what lands a later
    // return to the list on today too.
    SideEffect(jump) {
        when (jump) {
            is TimelineJump.Row, is TimelineJump.Day -> page = TimelinePage.LIST

            TimelineJump.Home ->
                if (page == TimelinePage.MAP) {
                    sharedDay.day = LocalDate.now(timelineZone())
                    onJumpShown()
                }

            null -> Unit
        }
    }

    // The journey context both views draw — which days sit inside a trip, and where. Derived at
    // the tab rather than per view: a view is disposed on switching away and would rebuild the
    // index per switch (the reasoning PlacesTab keeps for its map dots).
    val awayDays = rememberAwayDays(viewModel)

    // Each view keeps its state across switches, above all the list's scroll position.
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
                // The day a map moved to while the list was away.
                var mapDayTarget by remember { mutableStateOf(sharedDay.returnToList()) }
                // A trip page over the list moves the day while the list is still composed beneath it.
                LaunchedEffect(sharedDay.day) { sharedDay.returnToList()?.let { mapDayTarget = it } }
                TimelineListPage(
                    items = shown,
                    actions = timelineRowActions(viewModel, undo, onOpen, onOpenTrip, onReplay, onOpenStay, onOpenGap),
                    onShareDay = { tracks ->
                        viewModel.importExport.shareTracks(tracks.map { it.id }) { intent ->
                            if (intent != null) context.startActivity(intent)
                        }
                    },
                    // One slot, two senders: a request from another screen outranks the map's
                    // parting day — it is the fresher intention, and the map's day is dropped
                    // with it rather than scrolled to a moment later.
                    jump = jump ?: mapDayTarget?.let(TimelineJump::Day),
                    onJumpShown = {
                        mapDayTarget = null
                        onJumpShown()
                    },
                    viewedDay = sharedDay.list,
                    onOpenJourney = onOpenJourney,
                    awayDays = awayDays,
                )
            }

            TimelinePage.MAP -> viewStateHolder.SaveableStateProvider(TimelinePage.MAP) {
                TimelineMapPage(
                    items = shown,
                    viewModel = viewModel,
                    day = sharedDay.day,
                    away = awayDays[sharedDay.day],
                    onSelectDay = { sharedDay.day = it },
                    onOpenPlace = onOpenPlace,
                    onOpenJourney = onOpenJourney,
                    keptMap = keptMap,
                )
            }
        }
    }
}

/** The history as a screen can show it: its rows, or the state that stands in for them. */
internal sealed interface HistoryShown {
    data class Rows(val items: List<TimelineItem>) : HistoryShown

    sealed interface StandIn : HistoryShown

    data object Deriving : StandIn

    /** Nothing recorded, or a restore or import filling it, whose progress [EmptyTracksState] reports. */
    data object Empty : StandIn
}

@Composable
internal fun rememberHistoryShown(items: List<TimelineItem>?, viewModel: TrackListViewModel): HistoryShown {
    // Held on the empty/progress screen for the whole restore or import, not just while the list
    // is empty: the first inserted batch would otherwise replace this screen (and its progress
    // text) with a timeline that keeps re-deriving as tracks pour in. The finished timeline appears
    // at once.
    // Whether a run is going, not its progress: the progress ticks per track, and reading it here would
    // recompose the whole caller on every tick. [EmptyTracksState] reads it in its own scope.
    val filling by remember(viewModel) {
        val ops = viewModel.importExport
        combine(ops.restoreProgress, ops.googleTimelineImportProgress) { restore, import -> restore != null || import != null }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val recording by viewModel.recordingRow.collectAsStateWithLifecycle()
    // In priority order: a restore or import outranks everything, since that screen reports its
    // progress for the whole run; then "not derived yet"; then a history that really is empty.
    return when {
        filling -> HistoryShown.Empty

        items == null -> HistoryShown.Deriving

        // A recording alone is not an empty history: the list shows its row.
        items.isEmpty() && recording == null -> HistoryShown.Empty

        else -> HistoryShown.Rows(remember(items, recording) { withRecording(items, recording) })
    }
}

/** Draws the state that replaces the rows, and returns null while one does. */
@Composable
internal fun shownTimeline(items: List<TimelineItem>?, viewModel: TrackListViewModel, onOpenData: () -> Unit): List<TimelineItem>? {
    when (val shown = rememberHistoryShown(items, viewModel)) {
        is HistoryShown.Rows -> return shown.items
        is HistoryShown.StandIn -> HistoryStandIn(shown, viewModel, onOpenData, Modifier.fillMaxSize())
    }
    return null
}

/** What stands in for the rows while [shown] holds none. */
@Composable
internal fun HistoryStandIn(shown: HistoryShown.StandIn, viewModel: TrackListViewModel, onOpenData: () -> Unit, modifier: Modifier) {
    when (shown) {
        HistoryShown.Deriving -> DerivingState(modifier.padding(24.dp))
        HistoryShown.Empty -> EmptyTracksState(viewModel, onOpenData, modifier.padding(24.dp))
    }
}

/** The trailing stay in [items] closes at the [recording]'s start. */
internal fun withRecording(items: List<TimelineItem>, recording: TimelineItem.RecordingItem?): List<TimelineItem> =
    recording?.let { listOf(it) + items } ?: items

@Composable
internal fun TimelineListPage(
    items: List<TimelineItem>,
    actions: TimelineRowActions,
    onShareDay: (List<TrackSummary>) -> Unit,
    jump: TimelineJump?,
    onJumpShown: () -> Unit,
    viewedDay: TimelineViewedDay,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    awayDays: Map<LocalDate, AwayDay>,
) {
    val groups = remember(items) { groupTimelineByDay(items) }
    val listState = rememberLazyListState()
    val dayLabelOf = rememberDayLabel()
    val dayAnchors = remember(groups) { headingScrollStops(groups.map { it.date to DAY_LEADING_ITEMS + it.items.size }) }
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
                    // The pinned heading covers the target. scrollToItem lays the list out before returning.
                    listState.scrollToItem(heading + 1 + DAY_LEADING_ITEMS + i)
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
                    stickyHeading(key = group.headingKey, padding = PaddingValues()) {
                        val label = dayLabelOf(group.date)
                        DayHeader(label = label, dayTracks = dayTracks) { onShareDay(dayTracks) }
                    }
                    // Outside the pinned heading, so the day's figures scroll away with its rows.
                    item(key = group.summaryKey) { DaySummary(away, dayItems, onOpenJourney) }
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

/** The days from the oldest row's to the newest's, of rows grouped by [rememberItemsByDay]; null where there are none. */
internal fun historyDays(itemsByDay: Map<LocalDate, *>): ClosedRange<LocalDate>? =
    itemsByDay.keys.minOrNull()?.let { it..itemsByDay.keys.max() }

/**
 * The days a day selector steps among and its picker offers: from the history's first to today, or to a later day a row
 * is filed under, which a clock ahead of this one can have written. Today alone where there is no history.
 */
internal fun selectableDays(history: ClosedRange<LocalDate>?, today: LocalDate): ClosedRange<LocalDate> =
    (history?.start ?: today)..maxOf(today, history?.endInclusive ?: today)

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
    /** The journey [day] belongs to, if any — the same pill the list's header carries,
     *  so a day says where it stands in a trip whichever way it is being read. */
    away: AwayDay?,
    onSelectDay: (LocalDate) -> Unit,
    onOpenPlace: (String) -> Unit,
    /** Open the journey detail — the pill on a day inside one is the way in, as on the list. */
    onOpenJourney: (TravelNaming.Summary) -> Unit,
    keptMap: KeptMap,
) {
    val itemsByDay = rememberItemsByDay(items)
    val dayItems = itemsByDay[day].orEmpty()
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
        DaySelector(day, remember(itemsByDay) { historyDays(itemsByDay) }, onSelect = onSelectDay)
        // Draws nothing on an empty day, whose message below says all there is to say.
        // Keyed, so a card opened on one day is not open on the next.
        key(day) { DaySummary(away, dayItems, onOpenJourney) }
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
 * exactly as the list's day headers are, so the two pages name a day the same way. Both keep to
 * [selectableDays] of [history].
 */
@Composable
internal fun DaySelector(day: LocalDate, history: ClosedRange<LocalDate>?, onSelect: (LocalDate) -> Unit) {
    val days = selectableDays(history, LocalDate.now(timelineZone()))
    val dayLabelOf = rememberDayLabel()
    var pickerOpen by remember { mutableStateOf(false) }
    DayBar {
        IconButton(onClick = { onSelect(day.minusDays(1)) }, enabled = day > days.start) {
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
        IconButton(onClick = { onSelect(day.plusDays(1)) }, enabled = day < days.endInclusive) {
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
            days = days,
        )
    }
}

/**
 * The journey a day belongs to, as a pill leading the day's figures, **repeated on every day of that
 * journey**, so a day reached by a jump or the fast scroller shows its journey without scrolling up to
 * where the journey began.
 *
 * Only the day's place in the journey: the names, nights and distance would repeat on every day to
 * say something that does not change, and the journey a tap opens states them once.
 *
 * **How the nights were placed is deliberately not shown**: a journey resting partly on unplaced
 * nights looks the same as one placed throughout, because the difference is not something a reader
 * can act on.
 */
@Composable
private fun TravelPill(away: AwayDay, onOpen: () -> Unit) {
    Row(
        Modifier
            .dayPill(rowCardColors(outlined = false).containerColor, onClick = onOpen)
            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Shared with the Travel place category on purpose: a chip on a place and a pill over a run
        // of days are read in different places, and the same glyph means "a trip" in both.
        Icon(
            Icons.Filled.Luggage,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(14.dp),
        )
        Text(
            stringResource(R.string.timeline_away_day_of, away.ordinal, away.dayCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun DayHeader(label: String, dayTracks: List<TrackSummary>, onShare: () -> Unit) {
    // A slot as wide as the share button balances it, keeping the date centered on a day with no share.
    DayBar {
        Spacer(Modifier.size(SHARE_BUTTON_SIZE))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { DayHeading(label, maxLines = 1) }
        Box(Modifier.size(SHARE_BUTTON_SIZE)) {
            // Share exports the day's tracks as GPX — nothing to offer on a day with only stays.
            if (dayTracks.isNotEmpty()) {
                // A small glyph: a full 24 dp icon on every header outweighs the content rows.
                IconButton(onClick = onShare) {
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
    }
}

private val SHARE_BUTTON_SIZE = 48.dp

// The day's summary, between its pinned heading and its rows: every lazy index after it counts it.
private const val DAY_LEADING_ITEMS = 1

/** A fixed height keeps the summary below it in place when the tab's view is switched. */
@Composable
private fun DayBar(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * One row: the journey pill, then the day's figures in a pill trimmed to them. Opened, the figures take
 * a line of their own under the journey pill. Nothing is drawn for a day with neither.
 */
@Composable
internal fun DaySummary(
    away: AwayDay?,
    dayItems: List<TimelineItem>,
    onOpenJourney: (TravelNaming.Summary) -> Unit,
) {
    val figures = remember(dayItems) { dayFigures(dayItems, System.currentTimeMillis()) }
    if (away == null && figures.isEmpty()) return
    // Not saved: the figures go back to their line once their day scrolls away or is turned from.
    var expanded by remember { mutableStateOf(false) }
    // 0 is side by side, 1 stacked; the figures' own resize runs over the same length.
    val stacked by animateFloatAsState(if (expanded) 1f else 0f, tween(FIGURES_ANIMATION_MS), label = "day summary arrangement")
    Layout(
        contents = listOf(
            { away?.let { TravelPill(it) { onOpenJourney(it.summary) } } },
            { if (figures.isNotEmpty()) DayFigures(figures, expanded = expanded, onToggle = { expanded = !expanded }) },
        ),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
    ) { (pillSlot, figuresSlot), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val pill = pillSlot.firstOrNull()?.measure(loose)
        val gap = SUMMARY_GAP.roundToPx()
        // Folding narrows the room beside the pill with the move, not at the tap, which would cut the
        // figures' shrink short.
        val besideWidth = if (pill == null) width else (width - pill.width - gap).coerceAtLeast(0)
        val figuresWidth = if (expanded) width else lerp(besideWidth, width, stacked)
        val line = figuresSlot.firstOrNull()?.measure(loose.copy(maxWidth = figuresWidth))
        if (pill == null) {
            layout(width, line?.height ?: 0) { line?.place((width - line.width) / 2, 0) }
        } else {
            val besideStart = (width - pill.width - (line?.let { gap + it.width } ?: 0)) / 2
            val lineTop = lerp(0, pill.height + SUMMARY_LINE_GAP.roundToPx(), stacked)
            layout(width, maxOf(pill.height, lineTop + (line?.height ?: 0))) {
                pill.place(lerp(besideStart, (width - pill.width) / 2, stacked), 0)
                line?.place(lerp(besideStart + pill.width + gap, (width - line.width) / 2, stacked), lineTop)
            }
        }
    }
}

private val SUMMARY_GAP = 8.dp
private val SUMMARY_LINE_GAP = 6.dp

/** Both pills on a day's summary row must look alike. */
private fun Modifier.dayPill(color: Color, onClickLabel: String? = null, onClick: () -> Unit) =
    clip(CircleShape).background(color).clickable(onClickLabel = onClickLabel, onClick = onClick)

/**
 * One line of the day's figures, longest first, holding those that fit whole: a figure cut short would
 * read as a different time. A tap opens every figure, each trip's distance beside its time.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayFigures(figures: List<DayFigure>, expanded: Boolean, onToggle: () -> Unit) {
    AnimatedContent(
        targetState = expanded,
        modifier = Modifier.dayPill(
            rowCardColors(outlined = false).containerColor,
            onClickLabel = stringResource(if (expanded) R.string.timeline_day_figures_line else R.string.timeline_day_figures_all),
            onClick = onToggle,
        ),
        transitionSpec = {
            fadeIn(tween(FIGURES_ANIMATION_MS)) togetherWith fadeOut(tween(FIGURES_ANIMATION_MS)) using
                SizeTransform(clip = false) { _, _ -> tween(FIGURES_ANIMATION_MS) }
        },
        contentAlignment = Alignment.Center,
        label = "day figures",
    ) { open ->
        Row(Modifier.pillPadding(start = 12.dp, end = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(
                Modifier.weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                maxLines = if (open) Int.MAX_VALUE else 1,
            ) {
                for (figure in figures) DayFigureEntry(figure, withDistance = open)
            }
            Icon(
                if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp).size(16.dp),
            )
        }
    }
}

// One length for the move, the resize and the fade, so they start and end together.
private const val FIGURES_ANIMATION_MS = 300

/**
 * Padding for content inside a pill whose ends are half its height: at least [start] and [end], and
 * wide enough that the content's corners stay inside the rounded ends however many lines it holds.
 */
internal fun Modifier.pillPadding(start: Dp, end: Dp, vertical: Dp) = layout { measurable, constraints ->
    val top = vertical.roundToPx()
    val minStart = start.roundToPx()
    val minEnd = end.roundToPx()
    var left = minStart
    var right = minEnd
    // An inset narrows the content, which can wrap it taller and call for a deeper inset.
    var settled = false
    repeat(PILL_PADDING_PASSES) {
        if (settled) return@repeat
        val inner = if (constraints.hasBoundedWidth) (constraints.maxWidth - left - right).coerceAtLeast(0) else Constraints.Infinity
        val inset = ceil(pillContentInset((measurable.maxIntrinsicHeight(inner) + 2 * top).toFloat(), top.toFloat())).toInt()
        settled = maxOf(minStart, inset) == left && maxOf(minEnd, inset) == right
        left = maxOf(minStart, inset)
        right = maxOf(minEnd, inset)
    }
    val placeable = measurable.measure(constraints.offset(horizontal = -(left + right), vertical = -2 * top))
    val width = constraints.constrainWidth(placeable.width + left + right)
    layout(width, constraints.constrainHeight(placeable.height + 2 * top)) { placeable.place(left, top) }
}

// Each pass can only deepen the inset, and wrapping adds a line at most a few times across a row.
private const val PILL_PADDING_PASSES = 4

/**
 * How far from a pill's side its content must start for the content's corner, [vertical] in from the
 * top, to lie inside the rounded end of a pill [height] tall.
 */
internal fun pillContentInset(height: Float, vertical: Float): Float {
    val radius = height / 2
    val rise = radius - vertical
    return if (rise <= 0f) 0f else radius - sqrt(radius * radius - rise * rise)
}

@Composable
private fun DayFigureEntry(figure: DayFigure, withDistance: Boolean) {
    when (figure) {
        is DayFigure.Moved -> DayTotal(
            icon = activityIcon(figure.total.type),
            description = activityLabel(LocalContext.current, figure.total.activityType),
            tint = activityColor(figure.total.type),
            text = if (withDistance) "${distanceText(figure.total.meters)} · ${durationText(figure.durationMs)}" else durationText(figure.durationMs),
        )

        is DayFigure.Stayed -> DayTotal(
            icon = figure.total.category.icon,
            description = stringResource(figure.total.category.labelRes),
            // Group color, as the rows below wear it.
            tint = categoryColor(figure.total.category),
            text = durationText(figure.durationMs),
        )
    }
}

/**
 * One figure in a day's line: a small tinted glyph and its time, alike for an activity and a place
 * category so the line reads as one.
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
    is TimelineItem.HeadItem -> "head:${head.beforeTrackId}"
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
    EmptyState(stringResource(headline), modifier) {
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
