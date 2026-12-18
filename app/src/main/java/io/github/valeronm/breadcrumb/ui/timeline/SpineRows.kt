package io.github.valeronm.breadcrumb.ui.timeline

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.recording.FixWait
import io.github.valeronm.breadcrumb.domain.timeline.HiddenStay
import io.github.valeronm.breadcrumb.domain.timeline.StaySwipe
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.IconDisc
import io.github.valeronm.breadcrumb.ui.OriginGlyph
import io.github.valeronm.breadcrumb.ui.SwipeActionRow
import io.github.valeronm.breadcrumb.ui.activityColor
import io.github.valeronm.breadcrumb.ui.discIcon
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.activityLabel
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.fineDistanceText
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.format.liveRecorderText
import io.github.valeronm.breadcrumb.ui.format.tickingNowMs
import io.github.valeronm.breadcrumb.ui.mark
import io.github.valeronm.breadcrumb.ui.placeDiscStyle
import io.github.valeronm.breadcrumb.ui.statedTitleColor
import io.github.valeronm.breadcrumb.ui.trackRowTitle
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.seconds

/**
 * How a list draws its spine rows. Each row paints [background] under itself, which covers anything the row above
 * draws past its own bottom. [newestOnTop] is the order the rows run down the page: a row that spans time, a gap or
 * an unfolded trip, lays its later end above its earlier one. [swipes] puts each row's one action under a swipe.
 * [unfolds] lets a trip of several parts show them.
 */
internal data class SpineLook(
    val background: Color,
    val newestOnTop: Boolean = false,
    val swipes: Boolean = false,
    val unfolds: Boolean = true,
)

/** The end of its time a trip runs on past the list from, where the list shows only a stretch of the timeline. */
internal enum class RunsOn { EARLIER, LATER }

/**
 * [item]'s row, with the stay hidden after a trip offered on the side of the trip that stay was on. A trip that
 * [runsOn] past the list fades out at that end, as a recording does.
 */
@Composable
internal fun SpineEntry(
    item: TimelineItem,
    look: SpineLook,
    actions: TimelineRowActions,
    highlighted: Boolean = false,
    runsOn: RunsOn? = null,
    stayNote: String? = null,
) {
    val hidden = (item as? TimelineItem.TrackItem)?.hiddenStayAfter
    val background by animateColorAsState(
        if (highlighted) MaterialTheme.colorScheme.primaryContainer else look.background,
        label = "spine row",
    )
    Column {
        if (look.newestOnTop) hidden?.let { HiddenStaySeam(it, actions, look.background) }
        SpineSwipe(item, look, actions) { SpineItem(item, look, actions, background, runsOn, stayNote) }
        if (!look.newestOnTop) hidden?.let { HiddenStaySeam(it, actions, look.background) }
    }
}

@Composable
private fun SpineSwipe(item: TimelineItem, look: SpineLook, actions: TimelineRowActions, row: @Composable () -> Unit) {
    if (!look.swipes) return row()
    when (item) {
        is TimelineItem.TrackItem -> TripDeleteSwipe({ actions.onDelete(item.trip) }, row)
        is TimelineItem.StayItem -> StaySwipeable(item.swipe, actions.onMerge, actions.onHide, row)
        is TimelineItem.GapItem -> MergeSwipeable(item.merge, actions.onMerge, row)
        is TimelineItem.RecordingItem, is TimelineItem.HeadItem -> row()
    }
}

/** A soft delete: undoable from the snackbar and, after that, from Recently deleted. */
@Composable
private fun TripDeleteSwipe(onDelete: () -> Unit, content: @Composable () -> Unit) {
    SwipeActionRow(
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        icon = Icons.Filled.Delete,
        iconDescription = stringResource(R.string.common_delete),
        onDismiss = onDelete,
        content = content,
    )
}

private val SPINE_MARK_RING = 2.dp
private val SPINE_MARK_SIZE = 22.dp + SPINE_MARK_RING * 2
private val SPINE_MARK_ICON = 18.dp

/** Centers a mark on the bar. */
@Composable
private fun spineMarkX(): Dp = railX(gutterWidth()) - SPINE_MARK_SIZE / 2

/** A ring of [background] separates the mark from the bar behind it. */
@Composable
private fun SpineMark(
    icon: ImageVector,
    description: String,
    background: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
    arrows: Color = MaterialTheme.colorScheme.onSurface,
) {
    Box(
        modifier
            .size(SPINE_MARK_SIZE)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .background(background)
            .padding(SPINE_MARK_RING)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            modifier = Modifier.size(SPINE_MARK_ICON),
            tint = arrows,
        )
    }
}

@Composable
private fun StaySwipeable(
    swipe: StaySwipe?,
    onMerge: (TrackMerge.Plan) -> Unit,
    onHide: (HiddenStay) -> Unit,
    card: @Composable () -> Unit,
) {
    when (swipe) {
        is StaySwipe.Merge -> MergeSwipeable(swipe.plan, onMerge, card)

        is StaySwipe.Hide -> IntervalSwipeRow(
            Icons.Filled.VisibilityOff,
            stringResource(R.string.timeline_hide_stay),
            onDismiss = { onHide(swipe.stay) },
            card,
        )

        null -> card()
    }
}

@Composable
private fun MergeSwipeable(
    plan: TrackMerge.Plan?,
    onMerge: (TrackMerge.Plan) -> Unit,
    card: @Composable () -> Unit,
) {
    if (plan == null) {
        card()
        return
    }
    IntervalSwipeRow(
        Icons.AutoMirrored.Filled.CallMerge,
        stringResource(R.string.timeline_merge),
        onDismiss = { onMerge(plan) },
        card,
    )
}

/** Every swipe on an interval row shares one color: a row offers a single action, and its icon names it. */
@Composable
private fun IntervalSwipeRow(
    icon: ImageVector,
    iconDescription: String,
    onDismiss: () -> Unit,
    card: @Composable () -> Unit,
) {
    SwipeActionRow(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        icon = icon,
        iconDescription = iconDescription,
        onDismiss = onDismiss,
    ) { card() }
}

/** A row of its own, so the bars on either side keep as clear of the mark as of a place's disc. */
@Composable
private fun HiddenStaySeam(hidden: HiddenStay, actions: TimelineRowActions, background: Color) {
    Box(Modifier.fillMaxWidth().background(background).height(HIDDEN_STAY_SEAM)) {
        SpineMark(
            Icons.Filled.UnfoldMore,
            stringResource(R.string.timeline_show_hidden_stay),
            background,
            { actions.onShowStay(hidden) },
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = spineMarkX()),
        )
    }
}

@Composable
private fun SpineItem(item: TimelineItem, look: SpineLook, actions: TimelineRowActions, background: Color, runsOn: RunsOn?, stayNote: String?) {
    when (item) {
        is TimelineItem.StayItem -> SpineStay(item, background, stayNote) { actions.onOpenStay(item.stay.afterTrackId) }
        is TimelineItem.TrackItem -> SpineTrip(item, look, actions, background, runsOn)
        is TimelineItem.RecordingItem -> SpineRecording(item, look.newestOnTop, background) { actions.onOpen(item.trackId) }
        is TimelineItem.GapItem -> SpineGap(item, look.newestOnTop, background) { actions.onOpenGap(item.gap.afterTrackId) }
        is TimelineItem.HeadItem -> SpineHead(item, look.newestOnTop, background)
    }
}

/** A gap's arrival end with nothing before it: no recording says where the time before the first trip went. */
@Composable
internal fun SpineHead(item: TimelineItem.HeadItem, newestOnTop: Boolean, background: Color) {
    val until = annotatedStringResource(R.string.timeline_stay_until_gutter, timeMarker(item.clock)(item.head.end))
    val arrival = GapSide(held = true, item.place, until)
    val departure = GapSide(held = false, place = null, time = null)
    if (newestOnTop) GapRow(arrival, departure, line = null, background) else GapRow(departure, arrival, line = null, background)
}

@Composable
private fun SpineStay(item: TimelineItem.StayItem, background: Color, note: String?, onClick: () -> Unit) {
    val stay = item.stay
    val place = item.place
    val category = place?.category
    val mergeable = item.swipe is StaySwipe.Merge
    val bounds = stayBounds(stay.start, stay.end, item.holdsStart, item.holdsEnd)
    val marked = timeMarker(item.clock)
    val visits = notableVisits(place)
    val visitsText = visits?.let { visitCountLabel(it) }
    val duration = if (bounds.withDuration) reportableDurationText(stay) else null
    // A bare time in the gutter reads as a start.
    val time = when (bounds) {
        StayBounds.AllDay -> AnnotatedString(stringResource(R.string.timeline_all_day_gutter))
        is StayBounds.Until -> annotatedStringResource(R.string.timeline_stay_until_gutter, marked(bounds.end))
        is StayBounds.From -> marked(bounds.start)
        is StayBounds.Since -> marked(bounds.start)
        is StayBounds.At -> marked(bounds.moment)
        is StayBounds.Between -> marked(bounds.start)
    }
    val parts = listOfNotNull(duration?.let(::AnnotatedString), visitsText?.let(::AnnotatedString), note?.let(::AnnotatedString))
    val subtitle = parts.takeIf { it.isNotEmpty() }?.reduce { line, part -> line + AnnotatedString(" · ") + part }
    SpineRow(
        time = time,
        rail = null,
        background = background,
        onClick = onClick,
        node = {
            PlaceDisc(category)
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
private fun SpineTrip(item: TimelineItem.TrackItem, look: SpineLook, actions: TimelineRowActions, background: Color, runsOn: RunsOn?) {
    val trip = item.trip
    val main = trip.main
    val name = activityLabel(LocalContext.current, main.activityType)
    val color = activityColor(ActivityType.ofName(main.activityType))
    val dash = rememberTripDash()
    val open = runsOn?.let { if ((it == RunsOn.LATER) == look.newestOnTop) Rail.Open.UP else Rail.Open.DOWN }
    var unfolded by rememberSaveable(main.id) { mutableStateOf(false) }
    if (trip.chained && unfolded) {
        SpineParts(trip, look.newestOnTop, color, open, dash, background, actions) { unfolded = false }
        return
    }
    SpineRow(
        time = null,
        rail = Rail.Bar(color, dash.takeIf { main.unmeasured }, open = open),
        background = background,
        modifier = Modifier.combinedClickable(
            onClick = { if (trip.chained) actions.onOpenTrip(main.id) else actions.onOpen(main.id) },
            onLongClick = actions.onReplay?.let { replay -> { replay(main) } },
        ),
        node = if (trip.chained && look.unfolds) {
            {
                SpineMark(
                    Icons.Filled.UnfoldMore,
                    stringResource(R.string.timeline_show_parts),
                    background,
                    { unfolded = true },
                    color = color,
                    arrows = Color.White,
                )
            }
        } else {
            null
        },
    ) {
        TitleLine(trackRowTitle(name, trip.distanceMeters), MaterialTheme.colorScheme.onSurface)
        SubtitleLine(AnnotatedString(durationText(trip.startedAt, trip.endedAt)))
    }
}

/** A fold mark at every join keeps one near wherever the reader is. */
@Composable
private fun SpineParts(
    trip: Trip,
    newestOnTop: Boolean,
    color: Color,
    open: Rail.Open?,
    dash: PathEffect,
    background: Color,
    actions: TimelineRowActions,
    onFold: () -> Unit,
) {
    val parts = if (newestOnTop) trip.parts.asReversed() else trip.parts
    val fold = stringResource(R.string.timeline_hide_parts)
    val markX = spineMarkX()
    Column {
        parts.forEachIndexed { at, part ->
            val first = at == 0
            val last = at == parts.lastIndex
            val bar = Rail.Bar(
                color,
                dash.takeIf { part.unmeasured },
                open.takeIf { (it == Rail.Open.UP && first) || (it == Rail.Open.DOWN && last) },
                joinsAbove = !first,
                joinsBelow = !last,
            )
            Box {
                SpineRow(time = null, rail = bar, background = background, onClick = { actions.onOpen(part.id) }) {
                    TitleLine(trackRowTitle(activityLabel(LocalContext.current, part.activityType), part.distanceMeters), MaterialTheme.colorScheme.onSurface)
                    SubtitleLine(AnnotatedString(durationText(part.startedAt, part.endedAt)))
                }
                // Drawn after the previous part's row, so its half over that row stays on top.
                if (!first) {
                    SpineMark(
                        Icons.Filled.UnfoldLess,
                        fold,
                        background,
                        onFold,
                        Modifier.offset(x = markX, y = -SPINE_MARK_SIZE / 2),
                        color = color,
                        arrows = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpineRecording(item: TimelineItem.RecordingItem, newestOnTop: Boolean, background: Color, onClick: () -> Unit) {
    val color = activityColor(item.label)
    // Recorded fixes never write the track's row while it is open, so the recorder's distance is the one there is.
    val status by TrackingStatus.state.collectAsStateWithLifecycle()
    val distance = status.distanceMeters.takeIf { status.openTrack?.id == item.trackId }
    SpineRow(
        time = null,
        rail = Rail.Bar(color, open = if (newestOnTop) Rail.Open.UP else Rail.Open.DOWN),
        background = background,
        onClick = onClick,
    ) {
        TitleLine(trackRowTitle(stringResource(item.label.labelRes), distance), MaterialTheme.colorScheme.onSurface)
        SubtitleLine(AnnotatedString(stringResource(R.string.duration_recording_for, durationText(tickingNowMs(RECORDING_TICK) - item.startedAt))))
    }
}

@Composable
internal fun SpineGap(item: TimelineItem.GapItem, newestOnTop: Boolean, background: Color, onClick: () -> Unit) {
    val bounds = gapBounds(item.gap, item.holdsDeparture, item.holdsArrival, AndroidDistance)
    val line = (bounds as? GapBounds.Both)?.let { both ->
        listOfNotNull(both.lastingMs?.let { durationText(it) }, both.apartMeters?.let { fineDistanceText(it) })
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" · ")
    }
    // The slicer sets an end's clock wherever the row holds that end.
    val left = bounds.departure?.let { timeMarker(checkNotNull(item.departureZone))(it) }
    val arrived = bounds.arrival?.let { timeMarker(checkNotNull(item.arrivalZone))(it) }
    val departure = GapSide(item.holdsDeparture, item.fromPlace, left)
    val arrival = GapSide(item.holdsArrival, item.toPlace, arrived)
    val (above, below) = if (newestOnTop) arrival to departure else departure to arrival
    GapRow(above, below, line, background, onClick)
}

@Composable
private fun GapRow(above: GapSide, below: GapSide, line: String?, background: Color, onClick: (() -> Unit)? = null) {
    val rail = Rail.Gap(gapConnectorColor(), above.node, below.node)
    val gutter = gutterWidth()
    Column(
        Modifier
            .fillMaxWidth()
            .background(background)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .drawBehind { drawRail(rail, gutter) }
            .heightIn(min = ROW_MIN_HEIGHT)
            // The side a day does not hold ends at the dashes, which carry their own space.
            .padding(top = if (above.held) GAP_PADDING else 0.dp, bottom = if (below.held) GAP_PADDING else 0.dp, end = 16.dp),
    ) {
        if (above.held) GapEnd(above, gutter)
        Box(Modifier.heightIn(min = GAP_SPAN).padding(start = gutter + RAIL_WIDTH + TEXT_GAP), contentAlignment = Alignment.CenterStart) {
            line?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        }
        if (below.held) GapEnd(below, gutter)
    }
}

private class GapSide(val held: Boolean, val place: PlaceResolver.ResolvedStay?, val time: AnnotatedString?) {
    /** A held end is a place's disc, or a ring where no place holds it. */
    val node: GapNode? = when {
        !held -> null
        place != null -> GapNode.DISC
        else -> GapNode.RING
    }
}

private enum class GapNode { DISC, RING }

@Composable
private fun PlaceDisc(category: PlaceCategory?) = IconDisc(
    category.discIcon,
    placeDiscStyle(category),
    contentDescription = stayDiscDescription(category),
    size = NODE_SIZE,
    iconSize = NODE_ICON_SIZE,
)

/** A held end with no place still takes its line, so its ring has somewhere to sit. */
@Composable
private fun GapEnd(side: GapSide, gutter: Dp) {
    val place = side.place
    Row(Modifier.height(NODE_SIZE), verticalAlignment = Alignment.CenterVertically) {
        Gutter(side.time, gutter)
        Box(Modifier.width(RAIL_WIDTH), contentAlignment = Alignment.Center) {
            if (place != null) {
                PlaceDisc(place.category)
            }
        }
        Spacer(Modifier.width(TEXT_GAP))
        if (place != null) {
            TitleLine(
                title = place.name ?: stringResource(R.string.timeline_unnamed_place),
                color = statedTitleColor(stated = place.isNamed),
                marks = place.place?.mark?.let { { OriginGlyph(it) } },
            )
        }
    }
}

private sealed interface Rail {
    /**
     * [dash] breaks the bar of a trip nothing measured, as its line is dashed on a map. [open] is the end a trip
     * still being recorded fades out at. A joined end runs to its row's edge, to meet the bar there.
     */
    data class Bar(
        val color: Color,
        val dash: PathEffect? = null,
        val open: Open? = null,
        val joinsAbove: Boolean = false,
        val joinsBelow: Boolean = false,
    ) : Rail

    enum class Open { UP, DOWN }

    /** A fixed run of dashes, centered between its nodes or leading off from the one it has. */
    data class Gap(val color: Color, val nodeAbove: GapNode?, val nodeBelow: GapNode?) : Rail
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
    val gutter = gutterWidth()
    Row(
        modifier
            .fillMaxWidth()
            .background(background)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(if (rail != null) Modifier.drawBehind { drawRail(rail, gutter) } else Modifier)
            .heightIn(min = ROW_MIN_HEIGHT)
            .padding(top = ROW_PADDING, bottom = ROW_PADDING, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Gutter(time, gutter)
        Box(Modifier.width(RAIL_WIDTH), contentAlignment = Alignment.Center) { node?.invoke() }
        Spacer(Modifier.width(TEXT_GAP))
        Column(Modifier.weight(1f), content = head)
    }
}

@Composable
private fun Gutter(time: AnnotatedString?, width: Dp, modifier: Modifier = Modifier) {
    Box(modifier.width(width).padding(end = GUTTER_END), contentAlignment = Alignment.CenterEnd) {
        time?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // The lines of a worded bound center on each other.
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Every end stays [BAR_GAP] inside its row, round caps included, since the next row paints over the rest. */
private fun DrawScope.drawRail(rail: Rail, gutter: Dp) {
    val x = railX(gutter).toPx().let { if (layoutDirection == LayoutDirection.Rtl) size.width - it else it }
    val gap = BAR_GAP.toPx()
    when (rail) {
        is Rail.Bar -> {
            val stroke = TRIP_STROKE.toPx()
            val inset = gap + stroke / 2
            val top = if (rail.joinsAbove) 0f else inset
            val bottom = if (rail.joinsBelow) size.height else size.height - inset
            val clear = rail.color.copy(alpha = 0f)
            when (rail.open) {
                Rail.Open.DOWN -> {
                    val brush = Brush.verticalGradient(listOf(rail.color, clear), startY = top, endY = size.height)
                    drawLine(brush, Offset(x, top), Offset(x, size.height), stroke, StrokeCap.Round, pathEffect = rail.dash)
                }

                Rail.Open.UP -> {
                    val brush = Brush.verticalGradient(listOf(clear, rail.color), startY = 0f, endY = bottom)
                    drawLine(brush, Offset(x, 0f), Offset(x, bottom), stroke, StrokeCap.Round, pathEffect = rail.dash)
                }

                null -> if (bottom > top) drawLine(rail.color, Offset(x, top), Offset(x, bottom), stroke, StrokeCap.Round, rail.dash)
            }
        }

        is Rail.Gap -> {
            val aboveY = (GAP_PADDING + NODE_SIZE / 2).toPx()
            val belowY = size.height - aboveY
            val aboveEdge = aboveY + rail.nodeAbove.radius().toPx()
            val belowEdge = belowY - rail.nodeBelow.radius().toPx()
            val run = GAP_RUN.toPx()
            val space = GAP_DASH_SPACE.toPx()
            val from = when {
                rail.nodeAbove == null -> belowEdge - space - run
                rail.nodeBelow == null -> aboveEdge + space
                else -> (aboveEdge + belowEdge - run) / 2
            }
            val stroke = GAP_STROKE.toPx()
            repeat(GAP_DASHES) { at ->
                val top = from + at * (GAP_DASH + GAP_DASH_SPACE).toPx()
                drawLine(rail.color, Offset(x, top), Offset(x, top + GAP_DASH.toPx()), stroke, StrokeCap.Round)
            }
            val ring = Stroke(stroke)
            if (rail.nodeAbove == GapNode.RING) drawCircle(rail.color, GAP_NODE_RADIUS.toPx(), Offset(x, aboveY), style = ring)
            if (rail.nodeBelow == GapNode.RING) drawCircle(rail.color, GAP_NODE_RADIUS.toPx(), Offset(x, belowY), style = ring)
        }
    }
}

private fun GapNode?.radius(): Dp = when (this) {
    GapNode.DISC -> NODE_SIZE / 2
    GapNode.RING -> GAP_NODE_RADIUS
    null -> 0.dp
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

private val TrackSummary.unmeasured: Boolean get() = TrackOrigin.impliesMotion(source)

/** Built once, not per draw pass: the ripple invalidates the row on every press. The round caps add the bar's width to each dash and take it from each space. */
@Composable
private fun rememberTripDash(): PathEffect {
    val density = LocalDensity.current
    return remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(TRIP_DASH.toPx(), (TRIP_DASH_SPACE + TRIP_STROKE).toPx())) }
    }
}

@Composable
private fun timeMarker(zone: ZoneId): (Long) -> AnnotatedString {
    val reader = timelineZone()
    val shiftColor = zoneShiftColor
    val readerClock = LocalReaderClock.current
    return { at -> stackedTime(at, zone, reader, shiftColor, readerClock) }
}

/**
 * Fits the reader's bare clock time: one with a day period is wider than [GUTTER_MIN] in some
 * languages, and a time that wraps reads as two.
 */
@Composable
private fun gutterWidth(): Dp {
    val clock = LocalReaderClock.current
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium
    val density = LocalDensity.current
    return remember(clock, style, density) {
        val widest = WIDE_TIMES.maxOf { measurer.measure(clock.time(it, ZoneOffset.UTC), style, maxLines = 1).size.width }
        with(density) { maxOf(GUTTER_MIN, widest.toDp() + GUTTER_START + GUTTER_END) }
    }
}

/** Two-digit hours either side of noon, which a clock with day periods writes at its widest. */
private val WIDE_TIMES = listOf(0, 10, 12, 22).map { hour -> (hour * 60 + 8) * 60_000L }

private val GUTTER_MIN = 64.dp
private val GUTTER_START = 8.dp
private val GUTTER_END = 4.dp
private val RAIL_WIDTH = 40.dp

private fun railX(gutter: Dp): Dp = gutter + RAIL_WIDTH / 2
private val NODE_SIZE = 32.dp
private val NODE_ICON_SIZE = 18.dp

/** Between the rail's column and the text, so a disc's edge keeps clear of its title. */
private val TEXT_GAP = 12.dp

private val ROW_PADDING = 10.dp
private val ROW_MIN_HEIGHT = 64.dp

private val HIDDEN_STAY_SEAM = 30.dp

private val TRIP_STROKE = 6.dp
private val TRIP_DASH = 5.dp
private val TRIP_DASH_SPACE = 4.dp
private val BAR_GAP = 4.dp
private val GAP_STROKE = 2.dp
private val GAP_NODE_RADIUS = 5.dp

/** A gap's end disc keeps as clear of the row beside it as the disc of a stay with one line of text. */
private val GAP_PADDING = (ROW_MIN_HEIGHT - NODE_SIZE) / 2
private const val GAP_DASHES = 3
private val GAP_DASH = 4.dp
private val GAP_DASH_SPACE = 6.dp

private val GAP_RUN = GAP_DASH * GAP_DASHES + GAP_DASH_SPACE * (GAP_DASHES - 1)

private val GAP_SPAN = GAP_RUN + GAP_DASH_SPACE * 2

// The row states whole minutes.
private val RECORDING_TICK = 15.seconds

/** The row for what the recorder waits for, its pending bar leading into the trip a first fix opens. */
@Composable
internal fun SpineRecorderWait(wait: FixWait, background: Color) {
    // Composed only during the wait, whose accuracy radius moves with every rejected fix.
    val status by TrackingStatus.state.collectAsStateWithLifecycle()
    val text = liveRecorderText(wait.state, status)
    SpineRow(
        time = null,
        rail = Rail.Bar(MaterialTheme.colorScheme.outline, rememberTripDash(), open = Rail.Open.DOWN),
        background = background,
    ) {
        TitleLine(text.title, MaterialTheme.colorScheme.onSurfaceVariant)
        text.detail?.let { SubtitleLine(AnnotatedString(it)) }
    }
}

/** Holds the slot [SpineRecorderWait] takes while the trip it starts waits for a first fix. */
@Composable
internal fun SpineStartTrip(background: Color, onStart: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    SpineRow(
        time = null,
        rail = null,
        background = background,
        modifier = Modifier.clickable(role = Role.Button, onClick = onStart),
        node = { Box(Modifier.size(GAP_NODE_RADIUS * 2 + GAP_STROKE).border(GAP_STROKE, color, CircleShape)) },
    ) {
        TitleLine(stringResource(R.string.maptab_record_now), color)
    }
}
