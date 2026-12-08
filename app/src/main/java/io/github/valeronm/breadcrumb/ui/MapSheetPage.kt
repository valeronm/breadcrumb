package io.github.valeronm.breadcrumb.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.map.MapCover
import io.github.valeronm.breadcrumb.ui.map.MapInsets
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/** Declared from the bottom up: [next] steps by declaration order. */
internal enum class SheetStop { Lowered, Half, Raised }

/**
 * The stop a host's sheet is headed for or rests at under each kind of [SheetSize]. The host keeps it, for as
 * long as its sheet should come back where it was left: the sheet remembers no stop of its own.
 */
internal class SheetRest {
    private val stops = mutableStateMapOf<KClass<out SheetSize>, SheetStop>()

    operator fun get(size: SheetSize): SheetStop? = stops[size::class]

    operator fun set(size: SheetSize, stop: SheetStop) {
        stops[size::class] = stop
    }
}

internal sealed interface SheetSize {
    /** As tall as its content, lowered to its peek or raised whole. */
    data object Wraps : SheetSize

    /**
     * As [Wraps], with a rest between its two: where what wears [SheetSlots.middle] ends. Its sheet
     * opens there, and rests nowhere until that is measured.
     */
    data object WrapsInSteps : SheetSize

    /**
     * Resting at the same heights whatever its rows hold: lowered, at [halfShare] of the page, and
     * raised just below the page's top inset. Its sheet is as tall as the stop it rests on, so its
     * rows scroll.
     */
    data class Stops(val halfShare: Float) : SheetSize
}

/** Where a sheet of this size opens, and where a new lower key brings it. */
private val SheetSize.home get() = if (this == SheetSize.WrapsInSteps) SheetStop.Half else SheetStop.Lowered

/** Handed to the raised content, which places it inside its scroll where it has one. */
private val SheetEndPadding = 16.dp

/**
 * A page whose map fills the screen under a sheet about [subject]: lowered, the sheet shows [peek],
 * measured so the map frames its content above it; raised, [raised] follows. Until its peek's height is
 * known, the sheet stays below the screen. A change of [lowerKey] to anything but null after the first
 * composition brings the sheet to where its [size] opens, its peek unless it wraps in steps, and [map]
 * is handed the peek's height as last measured with the sheet settled at it and the count of lowerings
 * that have settled, as keys for its frame. A host whose own bottom bar takes the navigation bar's inset
 * passes an empty [bottomInset], one whose map runs under the status bar passes what covers it as
 * [topInset], which the raised sheet stops below. [size] sets where the sheet rests: turned from stops
 * to wrapping, the sheet glides to where the new size opens, and turned to its stops it glides to the stop
 * its [rest] holds for them, lowered with none. [raised] is handed the padding to leave after its last
 * row. [onRestingHeight] reports how much of the bottom the sheet will cover at the stop it is headed for,
 * from the moment it is let go or sent there, so the map moves with the sheet, and again under a new
 * [size] or [restKey]; a raised sheet leaves too little map to frame, so it reports its half or middle
 * stop's height, and one wrapping with no middle its lowered height. A sheet given a [rest] opens at the
 * stop it holds for its [size] and keeps it up to date. A sheet wrapping in steps whose content has nothing for its
 * middle stop is given [hasMiddle] false, and opens lowered.
 */
@Composable
internal fun <T : Any> MapSheetPage(
    topBar: @Composable () -> Unit,
    subject: T?,
    lowerKey: Any? = null,
    bottomInset: WindowInsets = WindowInsets.navigationBars,
    topInset: WindowInsets = WindowInsets(0, 0, 0, 0),
    size: SheetSize = SheetSize.Wraps,
    onRestingHeight: (Int) -> Unit = {},
    restKey: Any? = null,
    rest: SheetRest? = null,
    peek: @Composable ColumnScope.(T) -> Unit,
    raised: @Composable ColumnScope.(T, endPadding: Dp) -> Unit,
    map: @Composable BoxScope.(peekKey: Int, lowered: Int, obscured: () -> MapInsets) -> Unit,
) = MapSheetPage(topBar, subject, lowerKey, bottomInset, topInset, size, onRestingHeight, restKey, rest, map = map) { shown, sheet ->
    Column(sheet.peek) { peek(shown) }
    raised(shown, sheet.endPadding)
}

/** Below the bar a lowered sheet shows, as the handle is above it, centering the bar between the sheet's top and the tab bar or navigation bar below it. */
internal val LoweredBarGap = 8.dp

/**
 * For content holding its peek and raised rows together, such as pages side by side: the sheet
 * measures whatever wears [peek], and what wears [middle] around it for [SheetSize.WrapsInSteps].
 */
internal class SheetSlots(val peek: Modifier, val middle: Modifier, val endPadding: Dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T : Any> MapSheetPage(
    topBar: @Composable () -> Unit,
    subject: T?,
    lowerKey: Any? = null,
    bottomInset: WindowInsets = WindowInsets.navigationBars,
    topInset: WindowInsets = WindowInsets(0, 0, 0, 0),
    size: SheetSize = SheetSize.Wraps,
    onRestingHeight: (Int) -> Unit = {},
    restKey: Any? = null,
    rest: SheetRest? = null,
    hasMiddle: Boolean = true,
    map: @Composable BoxScope.(peekKey: Int, lowered: Int, obscured: () -> MapInsets) -> Unit,
    content: @Composable ColumnScope.(T, SheetSlots) -> Unit,
) {
    val density = LocalDensity.current
    val cover = remember { MapCover() }
    var handlePx by remember { mutableIntStateOf(0) }
    var peekPx by remember { mutableIntStateOf(0) }
    var middlePx by remember { mutableIntStateOf(0) }
    var sheetPx by remember { mutableIntStateOf(0) }
    val loweredPx = if (peekPx == 0) 0 else handlePx + peekPx + bottomInset.getBottom(density)
    val sheet = remember { AnchoredDraggableState(SheetStop.Lowered) }
    val fling = AnchoredDraggableDefaults.flingBehavior(sheet)
    val rowsDrag = remember(sheet, fling) { RowsDragSheet(sheet, fling) }
    val drags = remember { MutableInteractionSource() }
    val dragged by drags.collectIsDraggedAsState()
    val scope = rememberCoroutineScope()
    var lowered by remember { mutableIntStateOf(0) }
    var seenLowerKey by remember { mutableStateOf(lowerKey) }
    var sizedAs by remember { mutableStateOf(size) }
    // The stop the sheet is on its way to for its size, until that stop exists.
    var wanted by remember { mutableStateOf((rest?.get(size) ?: size.home).takeUnless { it == SheetStop.Lowered }) }
    var glides by remember { mutableIntStateOf(0) }
    var restedKey by remember { mutableStateOf(restKey) }
    // A frame on, what the sheet now holds has been measured, so the height reported for the key is its own.
    LaunchedEffect(restKey) {
        if (restedKey != restKey) {
            withFrameNanos {}
            restedKey = restKey
        }
    }
    LaunchedEffect(lowerKey) {
        if (lowerKey != seenLowerKey) {
            seenLowerKey = lowerKey
            if (lowerKey != null) {
                sheet.animateTo(size.home.takeIf(sheet.anchors::hasPositionFor) ?: SheetStop.Lowered)
                lowered++
            }
        }
    }

    // A surface, so the map's overlays inherit the page's content color.
    Surface(color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pagePx = constraints.maxHeight
            val raisedPx = (pagePx - topInset.getTop(density)).coerceAtLeast(0)
            // A sheet holding nothing yet is its handle alone, which is no stop to open at.
            val wrappedPx = if (peekPx > 0) sheetPx else 0
            val (sizePx, halfPx) = when (size) {
                SheetSize.Wraps -> wrappedPx to null
                SheetSize.WrapsInSteps -> wrappedPx to (handlePx + middlePx + bottomInset.getBottom(density)).takeIf { middlePx > peekPx }
                is SheetSize.Stops -> raisedPx to (pagePx * size.halfShare).toInt().coerceAtMost(raisedPx).takeIf { it > loweredPx }
            }
            val halfTop = halfPx?.let { (pagePx - it).toFloat() }
            val stops = remember(pagePx, loweredPx, sizePx, halfPx) { sheetStops(pagePx, loweredPx, sizePx, halfPx) }
            // Derived, so the rows are measured again only while the sheet is above its half stop.
            val rowsFromPx = halfPx.takeIf { size is SheetSize.Stops }
            val rowsPx by remember(rowsFromPx, pagePx) {
                derivedStateOf { rowsFromPx?.let { half -> sheet.offset.takeUnless { it.isNaN() }?.let { (pagePx - it).roundToInt().coerceAtLeast(half) } } }
            }
            // A sheet above where what it wraps would end, as one turned from its stops at the top of the page is,
            // reaches down to the page's bottom. Derived, so the sheet is measured again only while it is up there.
            val reachPx by remember(pagePx) {
                derivedStateOf { sheet.offset.takeUnless { it.isNaN() }?.let { (pagePx - it.roundToInt()).coerceAtLeast(sheetPx) } ?: 0 }
            }
            SideEffect(stops, size) {
                if (size != sizedAs) {
                    wanted = rest?.get(size).takeIf { size is SheetSize.Stops } ?: size.home
                    sizedAs = size
                }
                // A middle stop that will never be measured is not waited for.
                if (!hasMiddle && wanted == SheetStop.Half) wanted = SheetStop.Lowered
                val pending = wanted
                val target = (pending ?: sheet.targetValue).takeIf(stops::hasPositionFor) ?: SheetStop.Lowered
                if (pending == target) wanted = null
                val from = sheet.offset
                // A stepped sheet's stops move with what it holds, under a sheet resting at one.
                val restedAt = sheet.anchors.hasPositionFor(target) && from == sheet.anchors.positionOf(target)
                val toGlide = pending != null || (size == SheetSize.WrapsInSteps && restedAt)
                // Snaps a sheet nothing is moving.
                sheet.updateAnchors(stops, target)
                // A sheet still below the page, its peek unmeasured, is left where the snap put it.
                if (toGlide && from < pagePx && from != stops.positionOf(target)) {
                    glides++
                    // Undispatched, so the sheet is back where it was before a frame draws it at its new stop.
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            var start = from
                            // Run again when the stops move under it, as they do once the new content is measured.
                            sheet.anchoredDrag(target) { anchors, latest ->
                                dragTo(start)
                                animate(start, anchors.positionOf(latest), animationSpec = AnchoredDraggableDefaults.SnapAnimationSpec) { at, velocity ->
                                    start = at
                                    dragTo(at, velocity)
                                }
                            }
                        } finally {
                            glides--
                        }
                    }
                }
            }

            // Null while the sheet is moving, or about to for a new size or key.
            fun restingStop() = sheet.settledValue.takeIf { it == sheet.targetValue && glides == 0 && size == sizedAs && wanted == null && restedKey == restKey }

            val headedStop = sheet.targetValue.takeIf { !dragged && !rowsDrag.held && size == sizedAs && wanted == null && restedKey == restKey }
            SideEffect(headedStop) { if (headedStop != null) rest?.set(size, headedStop) }
            val restingPx = when (headedStop) {
                SheetStop.Lowered -> loweredPx
                SheetStop.Half -> halfPx
                SheetStop.Raised -> if (size is SheetSize.Stops) halfPx else halfPx ?: loweredPx
                null -> null
            }
            // A sheet come to rest under a new size or key reports again, whether or not its height changed.
            SideEffect(restingPx, size, restedKey) { restingPx?.let(onRestingHeight) }
            SideEffect(loweredPx) { cover.loweredPx = loweredPx }
            var settledPeekPx by remember { mutableIntStateOf(0) }
            LaunchedEffect(sheet) {
                snapshotFlow { peekPx.takeIf { restingStop() == SheetStop.Lowered } }.collect { px -> if (px != null) settledPeekPx = px }
            }

            Column(Modifier.fillMaxSize()) {
                topBar()
                // A map resized once the peek is measured would stretch its last frame.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onGloballyPositioned {
                            val bounds = it.boundsInWindow()
                            cover.mapTop = bounds.top
                            cover.headerBottom = bounds.top + topInset.getTop(density)
                            cover.mapBottom = bounds.bottom
                        },
                ) { map(settledPeekPx, lowered, cover::insets) }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = BottomSheetDefaults.SheetMaxWidth)
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val placeable = when (size) {
                            SheetSize.Wraps, SheetSize.WrapsInSteps -> {
                                measurable.measure(constraints.copy(minHeight = reachPx.coerceAtMost(raisedPx), maxHeight = raisedPx))
                            }

                            is SheetSize.Stops -> measurable.measure(constraints.copy(minHeight = raisedPx, maxHeight = raisedPx))
                        }
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .offset { IntOffset(0, sheet.offset.takeUnless { it.isNaN() }?.roundToInt() ?: pagePx) }
                    .nestedScroll(rowsDrag)
                    .anchoredDraggable(sheet, Orientation.Vertical, interactionSource = drags, flingBehavior = fling),
                shape = BottomSheetDefaults.ExpandedShape,
                color = BottomSheetDefaults.ContainerColor,
                shadowElevation = BottomSheetDefaults.Elevation,
            ) {
                Column(
                    Modifier.layout { measurable, constraints ->
                        // From its half stop up, the sheet's rows end at the page's bottom so they scroll within
                        // what shows, and rows at their end reveal earlier ones as the sheet rises.
                        val heightPx = rowsPx?.coerceAtMost(constraints.maxHeight)
                        val wraps = size !is SheetSize.Stops
                        val placeable = measurable.measure(
                            when {
                                heightPx != null -> constraints.copy(minHeight = heightPx, maxHeight = heightPx)
                                wraps -> constraints.copy(minHeight = 0)
                                else -> constraints
                            },
                        )
                        if (wraps) sheetPx = placeable.height
                        layout(placeable.width, maxOf(placeable.height, constraints.minHeight)) { placeable.place(0, 0) }
                    },
                ) {
                    SlimDragHandle(
                        Modifier
                            .onSizeChanged { handlePx = it.height }
                            .onGloballyPositioned {
                                // Past its half stop the sheet covers the map's controls rather than lifting them.
                                val top = it.boundsInWindow().top
                                cover.sheetTop = if (halfTop == null || sheet.offset.isNaN()) top else top + (halfTop - sheet.offset).coerceAtLeast(0f)
                            }
                            .semantics(mergeDescendants = true) {
                                fun moveTo(stop: SheetStop): () -> Boolean = {
                                    scope.launch { sheet.animateTo(stop) }
                                    true
                                }
                                stops.next(sheet.settledValue, up = true)?.let { expand(action = moveTo(it)) }
                                stops.next(sheet.settledValue, up = false)?.let { collapse(action = moveTo(it)) }
                            },
                    )
                    val shown = subject ?: return@Column
                    val slots = remember { SheetSlots(Modifier.onSizeChanged { peekPx = it.height }, Modifier.onSizeChanged { middlePx = it.height }, SheetEndPadding) }
                    Column(Modifier.windowInsetsPadding(bottomInset)) { content(shown, slots) }
                }
            }
        }
    }
}

/** Each stop as the sheet's top offset on a page [pagePx] tall; a stop no taller than one below it is left out. */
private fun sheetStops(pagePx: Int, loweredPx: Int, sheetPx: Int, halfPx: Int?): DraggableAnchors<SheetStop> =
    DraggableAnchors {
        SheetStop.Lowered at (pagePx - loweredPx).toFloat()
        if (halfPx != null) SheetStop.Half at (pagePx - halfPx).toFloat()
        if (sheetPx > maxOf(loweredPx, halfPx ?: 0)) SheetStop.Raised at (pagePx - sheetPx).toFloat()
    }

/** Once moving, the sheet keeps the drag until it settles, even when the drag turns back. */
private class RowsDragSheet(private val sheet: AnchoredDraggableState<SheetStop>, private val fling: FlingBehavior) : NestedScrollConnection {
    private val moving get() = sheet.offset != sheet.anchors.positionOf(sheet.settledValue)

    var held by mutableStateOf(false)
        private set

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && moving) Offset(0f, drag(available.y)) else Offset.Zero

    // A fling the rows ran out of leaves the sheet where it is.
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput) Offset(0f, drag(available.y)) else Offset.Zero

    private fun drag(delta: Float): Float = sheet.dispatchRawDelta(delta).also { if (it != 0f) held = true }

    override suspend fun onPreFling(available: Velocity): Velocity {
        held = false
        if (!moving) return Velocity.Zero
        sheet.anchoredDrag {
            val scroll = object : ScrollScope {
                override fun scrollBy(pixels: Float): Float = sheet.dispatchRawDelta(pixels)
            }
            with(fling) { scroll.performFling(available.y) }
        }
        return available
    }
}

private fun DraggableAnchors<SheetStop>.next(from: SheetStop, up: Boolean): SheetStop? {
    val present = SheetStop.entries.filter(::hasPositionFor)
    return present.getOrNull(present.indexOf(from) + if (up) 1 else -1)
}

@Composable
private fun SlimDragHandle(modifier: Modifier) {
    val description = stringResource(R.string.common_drag_handle)
    Box(
        modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width = 32.dp, height = 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
    }
}

/**
 * A map sheet's header, for a page with no top bar: [title] over [span], centered between [leading] and [trailing], and
 * a close button.
 */
@Composable
internal fun SheetHeader(
    onClose: () -> Unit,
    // As wide as the close button, to center the title.
    leading: @Composable RowScope.() -> Unit = { Spacer(Modifier.width(48.dp)) },
    span: @Composable () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
    title: @Composable () -> Unit,
) {
    Row(Modifier.padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
            ProvideTextStyle(MaterialTheme.typography.bodyMedium, span)
        }
        trailing()
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_close)) }
    }
}
