package io.github.valeronm.breadcrumb.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.OnlinePlaceSearch
import io.github.valeronm.breadcrumb.data.Settings
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.timeline.Clocks
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripClocks
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.activityLabel
import io.github.valeronm.breadcrumb.ui.format.distanceText
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.timeline.annotatedStringResource
import io.github.valeronm.breadcrumb.ui.timeline.appendTime
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.zoneShiftColor
import io.github.valeronm.breadcrumb.util.WebLinks
import java.time.ZoneId

/**
 * Corner shape for a row in a day group: large outer corners on the group's first/last edge,
 * small inner corners between neighbors — the rows read as one grouped block.
 */
internal fun groupedRowShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 12.dp
    val inner = 4.dp
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
internal fun <T> RowGroup(items: List<T>, row: @Composable (T, RoundedCornerShape) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEachIndexed { i, item -> row(item, groupedRowShape(i, items.size)) }
    }
}

/**
 * The lists' shared row skeleton — category disc, title and subtitle on a card — so padding, disc
 * placement and type scale can't drift between lists. [onClick] is a
 * plain tap; richer gestures (long press) go in [modifier] with [onClick] null. Title color is explicit:
 * dynamic color dims the inherited card color to onSurfaceVariant (contentColorFor matches surfaceVariant first).
 */
@Composable
internal fun ListRowCard(
    shape: RoundedCornerShape,
    icon: ImageVector,
    disc: DiscStyle,
    title: String,
    titleColor: Color,
    subtitle: AnnotatedString?,
    modifier: Modifier = Modifier,
    iconDescription: String? = null,
    /** A second fact about the row, marked on the disc's corner instead of replacing its glyph. */
    badge: ImageVector? = null,
    badgeDescription: String? = null,
    /** What the badge *means* is the caller's, so its color is too — the default is only a default. */
    badgeColor: Color = MaterialTheme.colorScheme.tertiary,
    badgeContentColor: Color = MaterialTheme.colorScheme.onTertiary,
    /** Drawn at the top-right corner, beside the title, in order. */
    marks: List<OriginMark> = emptyList(),
    highlighted: Boolean = false,
    outlined: Boolean = false,
    selected: Boolean? = null,
    onClick: (() -> Unit)? = null,
    /** Drawn at the end of the row, centered beside the text. */
    trailing: (@Composable () -> Unit)? = null,
    /** Drawn inside the card, under the row. */
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    ListRowCard(
        shape = shape,
        leading = {
            IconDisc(
                icon,
                disc,
                contentDescription = iconDescription,
                badge = badge,
                badgeDescription = badgeDescription,
                badgeColor = badgeColor,
                badgeContentColor = badgeContentColor,
            )
        },
        title = title,
        titleColor = titleColor,
        subtitle = subtitle,
        modifier = modifier,
        marks = marks,
        highlighted = highlighted,
        outlined = outlined,
        selected = selected,
        onClick = onClick,
        trailing = trailing,
        below = below,
    )
}

/** [ListRowCard] with [leading] where the disc goes, centered in the disc's square so the text
 *  starts at [LIST_ROW_TEXT_INDENT] whatever it holds. */
@Composable
internal fun ListRowCard(
    shape: RoundedCornerShape,
    leading: @Composable () -> Unit,
    title: String,
    titleColor: Color,
    subtitle: AnnotatedString?,
    modifier: Modifier = Modifier,
    marks: List<OriginMark> = emptyList(),
    highlighted: Boolean = false,
    outlined: Boolean = false,
    /**
     * Null for a row that opens what it stands for. Otherwise the row is one of a set choosing what
     * a page shows, and the selected one is in the accent and takes no tap.
     */
    selected: Boolean? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val rowContent: @Composable ColumnScope.() -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = ROW_PADDING, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(DISC_SIZE), contentAlignment = Alignment.Center) { leading() }
            Spacer(Modifier.width(DISC_GAP))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = choiceColor(selected, titleColor))
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (marks.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                ListRowEndColumn(Modifier.align(Alignment.Top)) {
                    for (mark in marks) OriginGlyph(mark)
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
        below?.invoke(this)
    }
    RowCard(shape, onClick.takeUnless { selected == true }, modifier.choice(selected), outlined, highlighted, onClickLabel, rowContent)
}

private val ROW_PADDING = 16.dp
private val DISC_SIZE = 36.dp
private val DISC_GAP = 16.dp

/** Where a [ListRowCard]'s text starts. */
internal val LIST_ROW_TEXT_INDENT = ROW_PADDING + DISC_SIZE + DISC_GAP

/** Between a [ListRowCard]'s edge and whatever ends its row. */
internal val LIST_ROW_END_PADDING = ROW_PADDING

/** A filled tonal icon button's look, with nothing to press and no label. */
@Composable
internal fun ListRowExpandMark(expanded: Boolean) {
    val colors = IconButtonDefaults.filledTonalIconButtonColors()
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .size(IconButtonDefaults.smallContainerSize())
            .background(colors.containerColor, IconButtonDefaults.filledShape),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.contentColor) { ExpandArrow(expanded, null) }
    }
}

@Composable
private fun ExpandArrow(expanded: Boolean, contentDescription: String?) {
    Icon(Icons.Filled.ExpandMore, contentDescription, Modifier.rotate(if (expanded) 180f else 0f))
}

/**
 * Rows inset to a [ListRowCard]'s text, for its `below`. On a device, a row far enough down one tall
 * lazy list item takes no touch; [ListRowBandItem] makes each row an item of its own.
 */
@Composable
internal fun <T> ListRowBand(
    items: List<T>,
    onClick: (T) -> Unit,
    /** As [ListRowCard]'s `selected`, item by item, though the accent is the row's to draw. */
    selected: ((T) -> Boolean)? = null,
    row: @Composable RowScope.(index: Int, item: T) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(bandWash())
            .padding(vertical = BAND_EDGE),
    ) {
        items.forEachIndexed { index, item ->
            BandRow(
                divided = index > 0,
                onClick = { onClick(item) },
                onClickLabel = null,
                selected = selected?.invoke(item),
            ) { row(index, item) }
        }
    }
}

/**
 * Row [index] of [count] in a [ListRowBand] laid out as a lazy list item of its own, under a
 * [ListRowCard] of [cardShape] whose fill and bottom corners it continues.
 */
@Composable
internal fun ListRowBandItem(
    index: Int,
    count: Int,
    cardShape: RoundedCornerShape,
    onClick: () -> Unit,
    onClickLabel: String,
    row: @Composable RowScope.() -> Unit,
) {
    val last = index == count - 1
    val corners = if (last) Modifier.clip(cardShape.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize)) else Modifier
    Column(
        Modifier
            .fillMaxWidth()
            .then(corners)
            .background(bandWash().compositeOver(rowCardColors(outlined = false).containerColor))
            .padding(top = if (index == 0) BAND_EDGE else 0.dp, bottom = if (last) BAND_EDGE else 0.dp),
    ) {
        BandRow(
            divided = index > 0,
            onClick = onClick,
            onClickLabel = onClickLabel,
            modifier = Modifier.heightIn(min = LocalMinimumInteractiveComponentSize.current),
            row = row,
        )
    }
}

internal fun cardAboveBand(shape: RoundedCornerShape): RoundedCornerShape =
    shape.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize)

@Composable
private fun BandRow(
    divided: Boolean,
    onClick: () -> Unit,
    onClickLabel: String?,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    row: @Composable RowScope.() -> Unit,
) {
    if (divided) {
        HorizontalDivider(
            Modifier.padding(start = LIST_ROW_TEXT_INDENT, end = LIST_ROW_END_PADDING),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (selected == true) {
                    // A tap the row leaves unconsumed reaches the card around it.
                    Modifier.swallowTaps()
                } else {
                    Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick)
                },
            )
            .choice(selected)
            .padding(start = LIST_ROW_TEXT_INDENT, end = LIST_ROW_END_PADDING, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = row,
    )
}

@Composable
private fun choiceColor(selected: Boolean?, rest: Color): Color =
    if (selected == true) MaterialTheme.colorScheme.primary else rest

private fun Modifier.choice(selected: Boolean?): Modifier =
    if (selected == null) {
        this
    } else {
        semantics(mergeDescendants = true) {
            this.selected = selected
            role = Role.RadioButton
        }
    }

/** A wash of the content color rather than another surface role: it reads a step off the card
 *  whatever the card's own tone, in either theme. */
@Composable
private fun bandWash(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = BAND_ALPHA)

private const val BAND_ALPHA = 0.05f
private val BAND_EDGE = 4.dp

/**
 * The column ending a row, as wide as an icon button's touch target with its content centered, so
 * a mark lines up with a button ending the rows around it.
 */
@Composable
internal fun ListRowEndColumn(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.widthIn(min = LocalMinimumInteractiveComponentSize.current),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        content = content,
    )
}

/** A missing recording's card, hollow where a recorded row's is filled: what it holds is what the
 *  recording missed. */
@Composable
internal fun MissingRecordingCard(
    shape: Shape,
    onClick: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) = RowCard(shape, onClick, outlined = true, content = content)

/** [highlighted] tints the card's fill, which fades back to rest once it clears. */
@Composable
private fun RowCard(
    shape: Shape,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    outlined: Boolean = false,
    highlighted: Boolean = false,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val resting = rowCardColors(outlined)
    val fill by animateColorAsState(
        targetValue = if (highlighted) MaterialTheme.colorScheme.primaryContainer else resting.containerColor,
        animationSpec = tween(durationMillis = 600),
        label = "rowHighlight",
    )
    val cardColors = resting.copy(containerColor = fill)
    val border = rowCardBorder(outlined)
    if (onClick != null) {
        // Card's onClick takes no label; a click action carrying only a label merges into the one Card sets.
        val labeled = if (onClickLabel != null) Modifier.semantics { onClick(onClickLabel, action = null) } else Modifier
        Card(
            onClick = onClick,
            modifier = modifier.then(labeled).fillMaxWidth(),
            shape = shape,
            colors = cardColors,
            border = border,
            content = content,
        )
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = cardColors, border = border, content = content)
    }
}

/** A row card's fill, hollow for a row still missing what it stands for. */
@Composable
internal fun rowCardColors(outlined: Boolean): CardColors =
    if (outlined) CardDefaults.outlinedCardColors() else CardDefaults.cardColors()

@Composable
internal fun rowCardBorder(outlined: Boolean): BorderStroke? = if (outlined) CardDefaults.outlinedCardBorder() else null

/**
 * How an icon disc is painted: the circle's fill (with [fillAlpha]) and its glyph's ink. The named
 * recipes — [DiscStyle.tonal]'s wash, [placeDiscStyle]'s solid pin fill — are the vocabulary; a
 * surface picks one rather than re-deciding weights.
 */
internal data class DiscStyle(val fill: Color, val fillAlpha: Float, val glyph: Color) {
    companion object {
        /** A soft wash of [tint] under a glyph in the same color (M3 "tonal") — one home for the
         *  weight, so retuning the wash can't miss a surface. */
        fun tonal(tint: Color) = DiscStyle(fill = tint, fillAlpha = 0.22f, glyph = tint)
    }
}

/**
 * The list rows' category token: a glyph on a circle, painted per [DiscStyle].
 * [badge] marks a *second*, unrelated fact about the row without spending the glyph on it: it rides
 * the bottom-end corner the circle leaves empty inside its own square (so a badged disc takes no
 * more room), saturated rather than tonal — at this size a soft fill reads as a smudge on the edge.
 */
@Composable
internal fun IconDisc(
    icon: ImageVector,
    style: DiscStyle,
    contentDescription: String?,
    size: Dp = DISC_SIZE,
    iconSize: Dp = 20.dp,
    badge: ImageVector? = null,
    badgeDescription: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.tertiary,
    badgeContentColor: Color = MaterialTheme.colorScheme.onTertiary,
) {
    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .background(style.fill.copy(alpha = style.fillAlpha)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = style.glyph,
                modifier = Modifier.size(iconSize),
            )
        }
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * BADGE_FRACTION)
                    .clip(CircleShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = badge,
                    contentDescription = badgeDescription,
                    tint = badgeContentColor,
                    modifier = Modifier.size(size * BADGE_FRACTION * 0.68f),
                )
            }
        }
    }
}

/** Badge diameter as a share of the disc's: big enough to read, small enough to stay a badge. */
private const val BADGE_FRACTION = 0.42f

/**
 * Row with a swipe-left action revealed behind it. The swipe *completes*: [onDismiss] performs the
 * action immediately and the caller offers an Undo snackbar. The row stays swiped away until the
 * action drops it from the list (an undo brings it back as a fresh, un-swiped row).
 */
@Composable
internal fun SwipeActionRow(
    containerColor: Color,
    contentColor: Color,
    icon: ImageVector,
    iconDescription: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Plain remember, NOT rememberSwipeToDismissBoxState: that saves the dismissed state under the
    // lazy item's key, and an undone row returns under the same key — it would come back already
    // dismissed and re-fire onDismiss, deleting itself again on the spot.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        onDismiss = { onDismiss() },
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(containerColor)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(icon, contentDescription = iconDescription, tint = contentColor)
            }
        },
    ) { content() }
}

private val RESULT_ICON_SIZE = 18.dp
private val RESULT_ICON_GAP = 12.dp

@Composable
internal fun SearchResultRow(
    icon: ImageVector,
    label: String,
    detail: String?,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onPick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPick)
            // A floor rather than more padding: a row carrying a locality line under its name is
            // tall enough already, and one without it would otherwise stand at two thirds of a
            // finger — in a stacked, scrolling list, which is where a mis-hit picks the wrong result.
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(RESULT_ICON_SIZE),
        )
        Spacer(Modifier.width(RESULT_ICON_GAP))
        // Stacked, not side by side: a hotel's name and a spelled-out locality routinely overrun
        // one line between them, and two texts sharing a row collide instead of wrapping.
        Column {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * A search [field] with its results in a menu anchored under it, shown while [open]. The menu is a
 * popup and takes no space in the layout around the field. A tap outside closes it until [query]
 * changes.
 */
@Composable
internal fun SearchDropdown(
    query: String,
    open: Boolean,
    field: @Composable (anchor: Modifier) -> Unit,
    results: @Composable ColumnScope.() -> Unit,
) {
    var dismissedFor by remember { mutableStateOf<String?>(null) }
    val expanded = open && query != dismissedFor
    // A tap on the field is typing, not a toggle.
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = {}) {
        field(Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable))
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { dismissedFor = query },
            modifier = Modifier.heightIn(max = 260.dp),
            // A step above the surfaces a field sits on, which the menu would otherwise match.
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            content = results,
        )
    }
}

/**
 * The basemap's credit, then the OpenStreetMap data credit in the form FOSSGIS's terms ask for: the
 * contributors, the licence and a way to report an error, each linked.
 */
@Composable
internal fun MapCredit(modifier: Modifier = Modifier) {
    val link = creditLinks()
    Text(
        annotatedStringResource(
            R.string.common_map_credit,
            link(WebLinks.PROTOMAPS, "Protomaps"),
            link(WebLinks.OSM_COPYRIGHT, "OpenStreetMap"),
            link(WebLinks.ODBL, "ODbL"),
            link(WebLinks.OSM_FIX_THE_MAP, stringResource(R.string.common_osm_report_error)),
        ),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Makes a credit's linked name, in the theme's link color. */
@Composable
internal fun creditLinks(): (url: String, text: String) -> AnnotatedString {
    val linkStyle = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
    return { url, text -> buildAnnotatedString { withLink(LinkAnnotation.Url(url, linkStyle)) { append(text) } } }
}

@Composable
internal fun OnlineResultRow(hit: OnlinePlaceSearch.Hit, onPick: () -> Unit) {
    SearchResultRow(
        icon = hit.category?.icon ?: Icons.Filled.TravelExplore,
        label = hit.name,
        detail = hit.locality,
        tint = categoryGlyphTint(hit.category),
        onPick = onPick,
    )
}

/** ODbL's credit, owed at every list holding [OnlinePlaceSearch] results. */
@Composable
internal fun OsmCredit() {
    Text(
        stringResource(R.string.common_osm_credit),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
internal fun SearchNoteRow(note: SearchNote) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (note == SearchNote.SEARCHING_ONLINE) {
            SmallSpinner(label = null, modifier = Modifier.size(RESULT_ICON_SIZE))
            Spacer(Modifier.width(RESULT_ICON_GAP))
        }
        Text(
            stringResource(
                when (note) {
                    SearchNote.SEARCHING_ONLINE -> R.string.common_online_searching
                    SearchNote.NO_MATCHES -> R.string.common_no_matches
                    SearchNote.ONLINE_FAILED -> R.string.common_online_failed
                    SearchNote.ONLINE_OFF -> R.string.common_online_off
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The state of the [OnlinePlaceSearch] for [query], which is biased toward [near] as it stands when
 * the request goes out and bounded to [withinM] of it when given.
 */
@Composable
internal fun rememberOnlineLookup(
    query: String,
    near: Coordinate?,
    viewModel: TrackListViewModel,
    withinM: Double? = null,
): State<OnlineLookup> {
    val latestNear by rememberUpdatedState(near)
    val context = LocalContext.current
    return produceState(OnlineLookup.Blank, query) {
        onlineLookups(query, on = Settings.isOnlinePlaceSearch(context), previous = value.hits) {
            viewModel.searchOnline(query, latestNear, withinM)
        }.collect { value = it }
    }
}

/**
 * A trip as its timeline row states it: what happened leads — the activity's disc, its name and the
 * length — and when it happened is the metadata line.
 */
@Composable
internal fun TripRowCard(
    shape: RoundedCornerShape,
    activity: ActivityType?,
    /** The activity's name, or what the row says while it has none. */
    name: String,
    lengthM: Double?,
    span: AnnotatedString?,
    modifier: Modifier = Modifier,
    /** False while the trip has no activity: the title is then [name] alone, dimmed. */
    typed: Boolean = true,
    marks: List<OriginMark> = emptyList(),
    outlined: Boolean = false,
    selected: Boolean? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    ListRowCard(
        shape = shape,
        icon = activityIcon(activity),
        disc = activityDiscStyle(activity),
        iconDescription = name.takeIf { typed },
        marks = marks,
        title = if (typed) trackRowTitle(name, lengthM) else name,
        titleColor = statedTitleColor(stated = typed),
        subtitle = span,
        modifier = modifier,
        outlined = outlined,
        selected = selected,
        onClick = onClick,
        trailing = trailing,
        below = below,
    )
}

/** [trip] as its timeline row draws it. A trip of several parts leaves the writers' marks to its part lines. */
@Composable
internal fun TripCard(
    trip: Trip,
    clocks: TripClocks,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val main = trip.main
    TripRowCard(
        modifier = modifier,
        shape = shape,
        activity = ActivityType.ofName(main.activityType),
        name = activityLabel(LocalContext.current, main.activityType),
        marks = if (trip.chained) emptyList() else listOfNotNull(main.mark),
        lengthM = trip.distanceMeters,
        span = trackRowSpan(
            trip.startedAt,
            clocks.ends.start,
            trip.endedAt,
            clocks.ends.end,
            durationText(trip.startedAt, trip.endedAt),
        ),
        selected = selected,
        onClick = onClick,
        trailing = trailing,
        below = below,
    )
}

@Composable
internal fun TripPartLines(
    trip: Trip,
    clocks: TripClocks,
    onOpen: (Long) -> Unit,
    selected: ((TrackSummary) -> Boolean)? = null,
) {
    ListRowBand(trip.parts, onClick = { onOpen(it.id) }, selected = selected) { i, part ->
        Text(
            partSpan(part, clocks.parts[i]),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = choiceColor(selected?.invoke(part), MaterialTheme.colorScheme.onSurfaceVariant),
        )
        ListRowEndColumn { part.mark?.let { OriginGlyph(it) } }
    }
}

@Composable
internal fun partSpan(part: TrackSummary, clocks: Clocks): AnnotatedString =
    trackRowSpan(part.startedAt, clocks.start, part.endedAt, clocks.end, distanceText(part.distanceMeters))

/** A track row's title: what moved, and how far where that is known. */
@Composable
internal fun trackRowTitle(activityName: String, lengthM: Double?): String =
    if (lengthM == null) activityName else "$activityName · " + distanceText(lengthM)

/**
 * A track row's time line: its two clock times, each on its own end's clock, and how long it ran.
 * A track still recording has no end time.
 */
@Composable
internal fun trackRowSpan(startMs: Long, startZone: ZoneId, endMs: Long?, endZone: ZoneId, length: String?): AnnotatedString {
    // Resolved here: nothing composable may be read inside the builder (see appendTime).
    val reader = timelineZone()
    val shiftColor = zoneShiftColor
    val readerClock = LocalReaderClock.current
    return buildAnnotatedString {
        appendTime(startMs, startZone, reader, shiftColor, readerClock)
        endMs?.let {
            append(" – ")
            appendTime(it, endZone, reader, shiftColor, readerClock)
        }
        length?.let { append(" · $it") }
    }
}
