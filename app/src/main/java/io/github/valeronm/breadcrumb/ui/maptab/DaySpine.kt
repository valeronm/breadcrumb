package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.HiddenStay
import io.github.valeronm.breadcrumb.domain.timeline.StaySwipe
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.ui.IconDisc
import io.github.valeronm.breadcrumb.ui.OriginGlyph
import io.github.valeronm.breadcrumb.ui.activityColor
import io.github.valeronm.breadcrumb.ui.discIcon
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.activityLabel
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.fineDistanceText
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.mark
import io.github.valeronm.breadcrumb.ui.placeDiscStyle
import io.github.valeronm.breadcrumb.ui.statedTitleColor
import io.github.valeronm.breadcrumb.ui.timeline.GapBounds
import io.github.valeronm.breadcrumb.ui.timeline.HIDDEN_STAY_MARK_SIZE
import io.github.valeronm.breadcrumb.ui.timeline.HiddenStayMark
import io.github.valeronm.breadcrumb.ui.timeline.StayBounds
import io.github.valeronm.breadcrumb.ui.timeline.TimelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.annotatedStringResource
import io.github.valeronm.breadcrumb.ui.timeline.clock
import io.github.valeronm.breadcrumb.ui.timeline.gapBounds
import io.github.valeronm.breadcrumb.ui.timeline.gapConnectorColor
import io.github.valeronm.breadcrumb.ui.timeline.markedTime
import io.github.valeronm.breadcrumb.ui.timeline.notableVisits
import io.github.valeronm.breadcrumb.ui.timeline.rememberGapDash
import io.github.valeronm.breadcrumb.ui.timeline.reportableDurationText
import io.github.valeronm.breadcrumb.ui.timeline.rowKey
import io.github.valeronm.breadcrumb.ui.timeline.stayBounds
import io.github.valeronm.breadcrumb.ui.timeline.stayDiscDescription
import io.github.valeronm.breadcrumb.ui.timeline.stayTitle
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.visitCountLabel
import io.github.valeronm.breadcrumb.ui.timeline.zoneShiftColor
import io.github.valeronm.breadcrumb.ui.trackRowTitle
import java.time.ZoneId

/**
 * [newestFirst] arrives in the timeline's order. Opened [anchoredAtEnd], the list lays that order
 * out from the bottom up, which reads the same way down and keeps the end of the day in view as the
 * sheet changes height and rows arrive below; otherwise it is reversed and opens at the morning.
 *
 * Rows sit on [background] rather than on cards, and each paints it under itself, which covers
 * anything a row above draws past its own bottom: that is why every bar ends inside its row. A row
 * offers no swipe, since a horizontal swipe on the sheet turns the day; its actions are on its page.
 */
@Composable
internal fun DaySpine(
    newestFirst: List<TimelineItem>,
    anchoredAtEnd: Boolean,
    actions: TimelineRowActions,
    endPadding: Dp,
    background: Color,
) {
    val rows = if (anchoredAtEnd) newestFirst else newestFirst.asReversed()
    val list = rememberLazyListState()
    val end = remember(list) { EndKeeper(list) }
    LazyColumn(
        // Laid out from the bottom, the list keeps its end by itself.
        if (anchoredAtEnd) Modifier else Modifier.layout { measurable, constraints -> with(end) { measure(measurable, constraints) } },
        list,
        reverseLayout = anchoredAtEnd,
        contentPadding = PaddingValues(bottom = endPadding),
    ) {
        for (row in rows) {
            val hidden = (row as? TimelineItem.TrackItem)?.hiddenStayAfter
            // The hidden stay sits below its trip, so a bottom-up list places it first.
            if (hidden != null && anchoredAtEnd) hiddenStaySeam(row, hidden, actions, background)
            item(key = row.rowKey()) { SpineItem(row, actions, background) }
            if (hidden != null && !anchoredAtEnd) hiddenStaySeam(row, hidden, actions, background)
        }
    }
}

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

/** A row of its own, so the bars on either side keep as clear of the mark as of a place's disc. */
private fun LazyListScope.hiddenStaySeam(
    trip: TimelineItem,
    hidden: HiddenStay,
    actions: TimelineRowActions,
    background: Color,
) {
    item(key = "hidden:" + trip.rowKey()) {
        Box(Modifier.fillMaxWidth().background(background).height(HIDDEN_STAY_SEAM)) {
            HiddenStayMark(
                { actions.onShowStay(hidden) },
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = RAIL_X - HIDDEN_STAY_MARK_SIZE / 2),
            )
        }
    }
}

@Composable
private fun SpineItem(item: TimelineItem, actions: TimelineRowActions, background: Color) {
    when (item) {
        is TimelineItem.StayItem -> SpineStay(item, background) { actions.onOpenStay(item.stay.afterTrackId) }
        is TimelineItem.TrackItem -> SpineTrip(item, actions, background)
        is TimelineItem.RecordingItem -> SpineRecording(item, background, actions.onOpenRecording)
        is TimelineItem.GapItem -> SpineGap(item, background) { actions.onOpenGap(item.gap.afterTrackId) }
    }
}

@Composable
private fun SpineStay(item: TimelineItem.StayItem, background: Color, onClick: () -> Unit) {
    val stay = item.stay
    val place = item.place
    val category = place?.category
    val mergeable = item.swipe is StaySwipe.Merge
    val bounds = stayBounds(stay.start, stay.end, item.holdsStart, item.holdsEnd)
    val marked = timeMarker(item.clock)
    val visits = notableVisits(place)
    val visitsText = visits?.let { visitCountLabel(it) }
    val duration = if (bounds.withDuration) reportableDurationText(stay) else null
    // Only a bound the gutter cannot hold is worded; every other bound is the gutter's.
    val worded = when (bounds) {
        StayBounds.AllDay -> AnnotatedString(stringResource(R.string.timeline_all_day))
        is StayBounds.Until -> annotatedStringResource(R.string.timeline_stay_until, marked(bounds.end))
        is StayBounds.From, is StayBounds.Since, is StayBounds.At, is StayBounds.Between -> null
    }
    val parts = listOfNotNull(worded, duration?.let(::AnnotatedString), visitsText?.let(::AnnotatedString))
    val subtitle = parts.takeIf { it.isNotEmpty() }?.reduce { line, part -> line + AnnotatedString(" · ") + part }
    SpineRow(
        time = bounds.gutterTime?.let(marked),
        rail = null,
        background = background,
        onClick = onClick,
        node = {
            IconDisc(
                category.discIcon,
                placeDiscStyle(category),
                contentDescription = stayDiscDescription(category),
                size = NODE_SIZE,
                iconSize = NODE_ICON_SIZE,
            )
        },
    ) {
        TitleLine(
            title = stayTitle(place, mergeable),
            color = statedTitleColor(place?.isNamed == true),
            marks = { place?.place?.mark?.let { OriginGlyph(it) } },
        )
        subtitle?.let { SubtitleLine(it) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpineTrip(item: TimelineItem.TrackItem, actions: TimelineRowActions, background: Color) {
    val trip = item.trip
    val main = trip.main
    val activity = ActivityType.ofName(main.activityType)
    val name = activityLabel(LocalContext.current, main.activityType)
    val color = activityColor(activity)
    SpineRow(
        time = null,
        rail = Rail.Bar(color),
        background = background,
        modifier = Modifier.combinedClickable(
            onClick = { if (trip.chained) actions.onOpenTrip(main.id) else actions.onOpen(main.id) },
            onLongClick = actions.onReplay?.let { replay -> { replay(main) } },
        ),
    ) {
        TitleLine(trackRowTitle(name, trip.distanceMeters), MaterialTheme.colorScheme.onSurface)
        SubtitleLine(AnnotatedString(durationText(trip.startedAt, trip.endedAt)))
    }
}

@Composable
private fun SpineRecording(item: TimelineItem.RecordingItem, background: Color, onClick: () -> Unit) {
    val color = activityColor(item.label)
    SpineRow(
        time = null,
        rail = Rail.Bar(color, open = true),
        background = background,
        onClick = onClick,
    ) {
        TitleLine(stringResource(item.label.labelRes), MaterialTheme.colorScheme.onSurface)
        SubtitleLine(AnnotatedString(durationText(item.startedAt, endedAt = null)))
    }
}

@Composable
private fun SpineGap(item: TimelineItem.GapItem, background: Color, onClick: () -> Unit) {
    val bounds = gapBounds(item.gap, item.holdsDeparture, item.holdsArrival, AndroidDistance)
    val line = (bounds as? GapBounds.Both)?.let { both ->
        listOfNotNull(both.lastingMs?.let { durationText(it) }, both.apartMeters?.let { fineDistanceText(it) })
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" · ")
    }
    val rail = Rail.Gap(
        // No merge is marked here, as no stay wears the badge: the gap's page offers it.
        color = gapConnectorColor(mergeable = false),
        fill = background,
        dash = rememberGapDash(),
        departs = item.holdsDeparture,
        arrives = item.holdsArrival,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .background(background)
            .clickable(onClick = onClick)
            .drawBehind { drawRail(rail) }
            .heightIn(min = ROW_MIN_HEIGHT)
            .padding(top = GAP_PADDING, bottom = GAP_PADDING, end = 16.dp),
    ) {
        // Level with the departure's line, which is the end the time belongs to.
        // The slicer sets the departure's clock wherever the row holds the departure.
        Gutter(bounds.gutterTime?.let { timeMarker(checkNotNull(item.departureZone))(it) }, Modifier.height(GAP_END_HEIGHT))
        Spacer(Modifier.width(RAIL_WIDTH + TEXT_GAP))
        Column(Modifier.weight(1f)) {
            if (item.holdsDeparture) GapEnd(item.fromPlace)
            line?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
            if (item.holdsArrival) GapEnd(item.toPlace)
        }
    }
}

/** A held end with no place still takes its line, so its node has somewhere to sit. */
@Composable
private fun GapEnd(place: PlaceResolver.ResolvedStay?) {
    Row(Modifier.height(GAP_END_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        if (place != null) {
            Text(
                place.name ?: stringResource(R.string.timeline_unnamed_place),
                style = MaterialTheme.typography.bodyMedium,
                color = statedTitleColor(stated = place.isNamed),
                maxLines = 1,
                modifier = Modifier.weight(1f, fill = false),
            )
            place.place?.mark?.let {
                Spacer(Modifier.width(8.dp))
                OriginGlyph(it)
            }
        }
    }
}

private sealed interface Rail {
    data class Bar(val color: Color, val open: Boolean = false) : Rail

    /** [fill] is the sheet's color, which masks the dash inside each end's ring. */
    data class Gap(
        val color: Color,
        val fill: Color,
        val dash: PathEffect,
        val departs: Boolean,
        val arrives: Boolean,
    ) : Rail
}

/** Centered vertically so a stay's disc sits as far from the bar above it as from the bar below. */
@Composable
private fun SpineRow(
    time: AnnotatedString?,
    rail: Rail?,
    background: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    node: (@Composable () -> Unit)? = null,
    head: @Composable ColumnScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(background)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(if (rail != null) Modifier.drawBehind { drawRail(rail) } else Modifier)
            .heightIn(min = ROW_MIN_HEIGHT)
            .padding(top = ROW_PADDING, bottom = ROW_PADDING, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Gutter(time)
        Box(Modifier.width(RAIL_WIDTH), contentAlignment = Alignment.Center) { node?.invoke() }
        Spacer(Modifier.width(TEXT_GAP))
        Column(Modifier.weight(1f), content = head)
    }
}

@Composable
private fun Gutter(time: AnnotatedString?, modifier: Modifier = Modifier) {
    Box(modifier.width(GUTTER).padding(end = 4.dp), contentAlignment = Alignment.CenterEnd) {
        time?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
    }
}

/** Every end stays [BAR_GAP] inside its row, round caps included, since the next row paints over the rest. */
private fun DrawScope.drawRail(rail: Rail) {
    val x = RAIL_X.toPx().let { if (layoutDirection == LayoutDirection.Rtl) size.width - it else it }
    val gap = BAR_GAP.toPx()
    when (rail) {
        is Rail.Bar -> {
            val stroke = TRIP_STROKE.toPx()
            val top = gap + stroke / 2
            if (rail.open) {
                val brush = Brush.verticalGradient(listOf(rail.color, rail.color.copy(alpha = 0f)), startY = top, endY = size.height)
                drawLine(brush, Offset(x, top), Offset(x, size.height), stroke, StrokeCap.Round)
            } else {
                val bottom = size.height - gap - stroke / 2
                if (bottom > top) drawLine(rail.color, Offset(x, top), Offset(x, bottom), stroke, StrokeCap.Round)
            }
        }

        is Rail.Gap -> {
            val departY = (GAP_PADDING + GAP_END_HEIGHT / 2).toPx()
            val arriveY = size.height - departY
            val top = if (rail.departs) departY else gap
            val bottom = if (rail.arrives) arriveY else size.height - gap
            drawLine(rail.color, Offset(x, top), Offset(x, bottom), GAP_STROKE.toPx(), StrokeCap.Round, rail.dash)
            val radius = GAP_NODE_RADIUS.toPx()
            val ring = Stroke(GAP_STROKE.toPx())
            if (rail.departs) drawHollowNode(Offset(x, departY), radius, rail, ring)
            if (rail.arrives) drawHollowNode(Offset(x, arriveY), radius, rail, ring)
        }
    }
}

private fun DrawScope.drawHollowNode(center: Offset, radius: Float, rail: Rail.Gap, ring: Stroke) {
    drawCircle(rail.fill, radius, center)
    drawCircle(rail.color, radius, center, style = ring)
}

@Composable
private fun TitleLine(title: String, color: Color, marks: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = color,
            maxLines = 1,
            modifier = Modifier.weight(1f, fill = false),
        )
        marks?.let {
            Spacer(Modifier.width(8.dp))
            it()
        }
    }
}

@Composable
private fun SubtitleLine(text: AnnotatedString) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun timeMarker(zone: ZoneId): (Long) -> AnnotatedString {
    val reader = timelineZone()
    val shiftColor = zoneShiftColor
    val readerClock = LocalReaderClock.current
    return { at -> markedTime(at, zone, reader, shiftColor, readerClock) }
}

private val GUTTER = 64.dp
private val RAIL_WIDTH = 40.dp
private val RAIL_X = GUTTER + RAIL_WIDTH / 2
private val NODE_SIZE = 32.dp
private val NODE_ICON_SIZE = 18.dp

/** Between the rail's column and the text, so a disc's edge keeps clear of its title. */
private val TEXT_GAP = 12.dp

private val ROW_PADDING = 10.dp
private val ROW_MIN_HEIGHT = 56.dp

private val HIDDEN_STAY_SEAM = 30.dp

private val TRIP_STROKE = 6.dp
private val BAR_GAP = 4.dp
private val GAP_STROKE = 2.dp
private val GAP_NODE_RADIUS = 5.dp
private val GAP_PADDING = 10.dp
private val GAP_END_HEIGHT = 32.dp
