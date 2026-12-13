package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.ui.timeline.SpineEntry
import io.github.valeronm.breadcrumb.ui.timeline.SpineLook
import io.github.valeronm.breadcrumb.ui.timeline.TimelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.rowKey

/**
 * [newestFirst] arrives in the timeline's order. Opened [anchoredAtEnd], the list lays that order
 * out from the bottom up, which reads the same way down and keeps the end of the day in view as the
 * sheet changes height and rows arrive below; otherwise it is reversed and opens at the morning.
 * [header] leads the day and scrolls with its rows, and [openEnd] follows its last. [ongoingNote] is added to the
 * stay still going on, if the day has one.
 *
 * Rows offer no swipe, since a horizontal swipe on the sheet turns the day.
 */
@Composable
internal fun DaySpine(
    newestFirst: List<TimelineItem>,
    anchoredAtEnd: Boolean,
    actions: TimelineRowActions,
    endPadding: Dp,
    background: Color,
    ongoingNote: String? = null,
    openEnd: (@Composable (background: Color) -> Unit)? = null,
    header: @Composable () -> Unit = {},
) {
    val rows = if (anchoredAtEnd) newestFirst else newestFirst.asReversed()
    val look = SpineLook(background)
    val list = rememberLazyListState()
    val end = remember(list) { EndKeeper(list) }
    LazyColumn(
        // Laid out from the bottom, the list keeps its end by itself.
        if (anchoredAtEnd) Modifier else Modifier.layout { measurable, constraints -> with(end) { measure(measurable, constraints) } },
        list,
        reverseLayout = anchoredAtEnd,
        contentPadding = PaddingValues(bottom = endPadding),
    ) {
        // First on screen, which a reversed layout makes its last item.
        if (!anchoredAtEnd) item(key = HEADER_KEY) { header() }
        if (anchoredAtEnd) openEnd?.let { item(key = OPEN_END_KEY) { it(background) } }
        items(rows, key = { it.rowKey() }) { SpineEntry(it, look, actions, stayNote = if (it.isOngoingStay()) ongoingNote else null) }
        if (!anchoredAtEnd) openEnd?.let { item(key = OPEN_END_KEY) { it(background) } }
        if (anchoredAtEnd) item(key = HEADER_KEY) { header() }
    }
}

private fun TimelineItem.isOngoingStay() = this is TimelineItem.StayItem && stay.end == null

private const val HEADER_KEY = "header"
private const val OPEN_END_KEY = "open end"

/** A top-down list holds its first visible item as it shrinks, which scrolls its end out of view. */
private class EndKeeper(private val list: LazyListState) {
    private var heightPx = 0

    fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        if (constraints.maxHeight < heightPx && list.canScrollBackward && !list.canScrollForward) {
            list.requestScrollToItem(list.layoutInfo.totalItemsCount - 1)
        }
        heightPx = constraints.maxHeight
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}
