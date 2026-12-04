package io.github.valeronm.breadcrumb.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.map.MapCover
import io.github.valeronm.breadcrumb.ui.map.MapInsets
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Declared from the bottom up: [next] steps by declaration order. */
private enum class SheetStop { Lowered, Half, Raised }

internal sealed interface SheetSize {
    /** As tall as its content, lowered to its peek or raised whole. */
    data object Wraps : SheetSize

    /**
     * Resting at the same heights whatever its rows hold: lowered, at [halfShare] of the page, and
     * raised just below the page's top inset. Its sheet is as tall as the stop it rests on, so its
     * rows scroll.
     */
    data class Stops(val halfShare: Float) : SheetSize
}

/** Handed to the raised content, which places it inside its scroll where it has one. */
private val SheetEndPadding = 16.dp

/**
 * A page whose map fills the screen under a sheet about [subject]: lowered, the sheet shows [peek],
 * measured so the map frames its content above it; raised, [raised] follows. Until its peek's height
 * is known, the sheet stays below the screen. A change of [lowerKey] after the first composition
 * lowers the sheet to its peek, and [map] is handed the peek's height as last measured with the
 * sheet settled at it and the count of lowerings that have settled, as keys for its frame. A host
 * whose own bottom bar takes the navigation bar's inset passes an empty [bottomInset], one whose
 * map runs under the status bar passes what covers it as [topInset], which the raised sheet stops
 * below. [size] sets where the sheet rests, and [raised] is handed the padding to leave after its
 * last row. [onRestingHeight] reports how much of the bottom the sheet covers each time it comes to
 * rest; a sheet raised past its half stop leaves too little map to frame, so it reports the half
 * stop's height there.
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
    peek: @Composable ColumnScope.(T) -> Unit,
    raised: @Composable ColumnScope.(T, endPadding: Dp) -> Unit,
    map: @Composable BoxScope.(peekKey: Int, lowered: Int, obscured: () -> MapInsets) -> Unit,
) = MapSheetPage(topBar, subject, lowerKey, bottomInset, topInset, size, onRestingHeight, map) { shown, sheet ->
    Column(sheet.peek) { peek(shown) }
    raised(shown, sheet.endPadding)
}

/**
 * For content holding its peek and raised rows together, such as pages side by side: the sheet
 * measures whatever wears [peek].
 */
internal class SheetSlots(val peek: Modifier, val endPadding: Dp)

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
    map: @Composable BoxScope.(peekKey: Int, lowered: Int, obscured: () -> MapInsets) -> Unit,
    content: @Composable ColumnScope.(T, SheetSlots) -> Unit,
) {
    val density = LocalDensity.current
    val cover = remember { MapCover() }
    var handlePx by remember { mutableIntStateOf(0) }
    var peekPx by remember { mutableIntStateOf(0) }
    var sheetPx by remember { mutableIntStateOf(0) }
    val loweredPx = if (peekPx == 0) 0 else handlePx + peekPx + bottomInset.getBottom(density)
    val sheet = remember { AnchoredDraggableState(SheetStop.Lowered) }
    val scope = rememberCoroutineScope()
    var lowered by remember { mutableIntStateOf(0) }
    var seenLowerKey by remember { mutableStateOf(lowerKey) }
    LaunchedEffect(lowerKey) {
        if (lowerKey != seenLowerKey) {
            seenLowerKey = lowerKey
            sheet.animateTo(SheetStop.Lowered)
            lowered++
        }
    }

    // A surface, so the map's overlays inherit the page's content color.
    Surface(color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pagePx = constraints.maxHeight
            val raisedPx = (pagePx - topInset.getTop(density)).coerceAtLeast(0)
            val (sizePx, halfPx) = when (size) {
                SheetSize.Wraps -> sheetPx to null
                is SheetSize.Stops -> raisedPx to (pagePx * size.halfShare).toInt().coerceAtMost(raisedPx).takeIf { it > loweredPx }
            }
            val halfTop = halfPx?.let { (pagePx - it).toFloat() }
            val stops = remember(pagePx, loweredPx, sizePx, halfPx) { sheetStops(pagePx, loweredPx, sizePx, halfPx) }
            // Read in measure, so the sheet is measured again only as it reaches or leaves its half stop.
            val atHalf by remember(halfTop) { derivedStateOf { sheet.offset == halfTop } }
            SideEffect(stops) { sheet.updateAnchors(stops, sheet.targetValue.takeIf(stops::hasPositionFor) ?: SheetStop.Lowered) }

            // Null while the sheet is moving.
            fun restingStop() = sheet.settledValue.takeIf { it == sheet.targetValue }
            val restingPx = when (restingStop()) {
                SheetStop.Lowered -> loweredPx
                SheetStop.Half -> halfPx
                SheetStop.Raised -> if (size is SheetSize.Stops) halfPx else sizePx
                null -> null
            }
            SideEffect(restingPx) { restingPx?.let(onRestingHeight) }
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
                            SheetSize.Wraps -> {
                                measurable.measure(constraints.copy(minHeight = 0, maxHeight = raisedPx)).also { sheetPx = it.height }
                            }

                            is SheetSize.Stops -> {
                                // Resting on its half stop, the sheet ends at the page's bottom so its rows scroll
                                // within what shows.
                                val heightPx = halfPx?.takeIf { atHalf } ?: raisedPx
                                measurable.measure(constraints.copy(minHeight = heightPx, maxHeight = heightPx))
                            }
                        }
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .offset { IntOffset(0, sheet.offset.takeUnless { it.isNaN() }?.roundToInt() ?: pagePx) }
                    // A drag that starts in scrolling rows scrolls them.
                    .anchoredDraggable(sheet, Orientation.Vertical),
                shape = BottomSheetDefaults.ExpandedShape,
                color = BottomSheetDefaults.ContainerColor,
                shadowElevation = BottomSheetDefaults.Elevation,
            ) {
                Column {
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
                    val slots = remember { SheetSlots(Modifier.onSizeChanged { peekPx = it.height }, SheetEndPadding) }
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
