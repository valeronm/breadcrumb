package io.github.valeronm.breadcrumb.ui.tracks

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.TrackQuality
import io.github.valeronm.breadcrumb.data.TrackRepository
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.tracks.FixTiming
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.ui.ThrottledTick
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.timeText
import io.github.valeronm.breadcrumb.ui.holdDrag
import io.github.valeronm.breadcrumb.ui.map.CircleInk
import io.github.valeronm.breadcrumb.ui.map.DebugStop
import io.github.valeronm.breadcrumb.ui.map.Legend
import io.github.valeronm.breadcrumb.ui.map.LegendSurface
import io.github.valeronm.breadcrumb.ui.map.TrackColoring
import io.github.valeronm.breadcrumb.ui.map.legendShape
import io.github.valeronm.breadcrumb.ui.map.plotLabel
import io.github.valeronm.breadcrumb.ui.timeline.appendTime
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.zoneShiftColor
import java.time.ZoneId
import kotlin.math.floor
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

/** Non-empty fix list backing [TrackScrubber]. */
@Immutable
internal sealed class ScrubberData(val points: List<TrackPoint>) {
    val t0: Long = points.first().timestamp
    val tSpan: Float = (points.last().timestamp - t0).coerceAtLeast(1L).toFloat()

    fun xFraction(index: Int): Float = xFractionAt(points[index].timestamp)

    fun xFractionAt(ts: Long): Float = ((ts - t0) / tSpan).coerceIn(0f, 1f)
}

@Immutable
internal class FixTimes(points: List<TrackPoint>, val lineArgb: Int) : ScrubberData(points)

internal fun FixTimes.fixColumns(widthPx: Int): IntArray {
    if (widthPx <= 0) return IntArray(0)
    val columns = IntArray(points.size)
    var n = 0
    for (i in points.indices) {
        val column = (xFraction(i) * widthPx).toInt().coerceAtMost(widthPx - 1)
        if (n == 0 || columns[n - 1] != column) columns[n++] = column
    }
    return columns.copyOf(n)
}

/** Shared y-coordinate so the cursor dot aligns with [FixDots]'s line. */
private fun fixLineY(height: Float): Float = height / 2

/** Cached via `drawWithCache` because the cursor overlay redraws on every touch event. */
@Composable
private fun FixDots(fixes: FixTimes, modifier: Modifier) {
    val color = Color(fixes.lineArgb)
    val strokePx = with(LocalDensity.current) { 2.dp.toPx() }
    val dotPx = with(LocalDensity.current) { 6.dp.toPx() }
    Spacer(
        modifier.drawWithCache {
            val y = fixLineY(size.height)
            val dots = fixes.fixColumns(size.width.toInt()).map { Offset(it + 0.5f, y) }
            onDrawBehind {
                drawLine(color.copy(alpha = FIX_LINE_ALPHA), Offset(0f, y), Offset(size.width, y), strokeWidth = strokePx)
                drawPoints(dots, PointMode.Points, color, strokeWidth = dotPx, cap = StrokeCap.Round)
            }
        },
    )
}

private const val FIX_LINE_ALPHA = 0.4f

internal fun scrubberDataOf(metric: MetricGraphData?, points: List<TrackPoint>, source: TrackOrigin?, lineArgb: Int): ScrubberData? =
    metric ?: if (points.size >= 2 && source?.timing != FixTiming.SPREAD) FixTimes(points, lineArgb) else null

/** Shares [coloring] with the map so plot heights and stroke hues come from the same series. */
@Immutable
internal class MetricGraphData(
    val seams: TrackQuality.Seams,
    val coloring: TrackColoring,
) : ScrubberData(seams.points) {
    val values: List<Float?> get() = coloring.values
    val colors: IntArray get() = coloring.colors

    fun label(value: Float): String = plotLabel(value, coloring.unit)
}

internal fun metricGraphData(seams: TrackQuality.Seams, coloring: TrackColoring): MetricGraphData? {
    // The ramp already reached this verdict when it found nothing to scale.
    if (coloring.legend is Legend.None) return null
    return MetricGraphData(seams, coloring)
}

private const val PLOT_RANGE_ALPHA = 0.35f
private val PLOT_INSET = 16.dp

// Above and below the plotted range, so the line's extremes clear the card's edges.
private val PLOT_PAD = 8.dp

private val RANGE_LABEL_PAD = 2.dp

private fun MetricGraphData.columns(widthPx: Float): List<PlotColumn> = plotColumns(
    values,
    xOf = { xFraction(it) * widthPx },
    breaksBefore = { seams.graphBreaks[it] },
)

@Immutable
private class Plot(
    val graph: MetricGraphData,
    val drawn: BooleanArray,
    val minV: Float,
    val span: Float,
    val minLabel: String,
    val maxLabel: String,
) {
    fun yOf(value: Float, height: Float, padPx: Float): Float {
        val h = height - 2 * padPx
        return padPx + h - ((value - minV) / span) * h
    }
}

private fun MetricGraphData.plot(widthPx: Int): Plot {
    val drawn = drawnMembers(values, columns(widthPx.toFloat()))
    fun rangeOf(include: (Int) -> Boolean): Pair<Float, Float> {
        var lo = Float.POSITIVE_INFINITY
        var hi = Float.NEGATIVE_INFINITY
        for (i in values.indices) {
            val v = values[i] ?: continue
            if (!include(i)) continue
            lo = minOf(lo, v)
            hi = maxOf(hi, v)
        }
        return lo to hi
    }
    // A value nothing is drawn through would stretch the axis to a reading the line never shows.
    val (minV, maxV) = rangeOf { drawn[it] }.takeIf { it.first <= it.second } ?: rangeOf { true }
    return Plot(this, drawn, minV, (maxV - minV).let { if (it < 1e-3f) 1f else it }, label(minV), label(maxV))
}

/**
 * Rasterized into a cached bitmap so scrubbing blits one image instead of replaying thousands of
 * `drawLine` ops per frame. Omits selection state so Compose skips it during scrubbing.
 */
@Composable
private fun MetricPlot(
    plot: Plot,
    modifier: Modifier,
) {
    val strokePx = with(LocalDensity.current) { 2.dp.toPx() }
    val padPx = with(LocalDensity.current) { PLOT_PAD.toPx() }
    val graph = plot.graph
    Spacer(
        modifier.drawWithCache {
            val bitmap = ImageBitmap(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
            CanvasDrawScope().draw(this, layoutDirection, ComposeCanvas(bitmap), size) {
                fun yOf(value: Float) = plot.yOf(value, size.height, padPx)
                val columns = graph.columns(size.width)
                // The axis labels and the scrub readout state raw values, which a line through the
                // means alone never reaches.
                for (column in columns) {
                    if (column.max == column.min) continue
                    val x = floor(column.x) + 0.5f
                    drawLine(
                        Color(graph.colors[column.nearestMean]).copy(alpha = PLOT_RANGE_ALPHA),
                        Offset(x, yOf(column.max)),
                        Offset(x, yOf(column.min)),
                        strokeWidth = 1f,
                    )
                }
                fun at(column: PlotColumn) = Offset(column.x, yOf(column.mean))
                for (k in 1 until columns.size) {
                    val column = columns[k]
                    if (!column.startsSegment) {
                        val arrival = Color(graph.colors[column.nearestMean])
                        drawLine(arrival, at(columns[k - 1]), at(column), strokeWidth = strokePx)
                    }
                }
            }
            onDrawBehind { drawImage(bitmap) }
        },
    )
}

/** [preview] is null when no fix precedes [index]. */
internal class CutState(val index: Int, val preview: TrackRepository.SplitPreview?)

/**
 * Keeps `dropsBoth` clickable so its dialog can explain why and offer deletion, and shows
 * `preview == null` disabled rather than hidden so it doesn't read as a missed gesture.
 */
@Composable
private fun CursorReading(reading: AnnotatedString, cutOffered: Boolean, state: CutState?, onCut: () -> Unit, modifier: Modifier) {
    val preview = state?.preview
    val label = when {
        state == null -> null
        preview == null -> R.string.track_split_too_close
        preview.dropsBoth -> R.string.track_split_too_short
        preview.trims -> R.string.track_trim_here
        else -> R.string.track_split_here
    }
    val actionColor = if (preview != null && !preview.dropsBoth) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    // Clips the clickable ripple to LegendSurface's corners.
    LegendSurface(
        modifier
            .clip(legendShape)
            .then(if (cutOffered) Modifier.clickable(enabled = preview != null, onClick = onCut) else Modifier),
    ) {
        Text(reading, style = MaterialTheme.typography.labelMedium)
        if (cutOffered) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (label == null) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Filled.ContentCut,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = actionColor,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = actionColor)
                }
            }
        }
    }
}

private val STOP_BAND_FILL = Color(CircleInk.STOP.fill)
private val STOP_BAND_EDGE = Color(CircleInk.STOP.line)

/** Cached per size: its layer is redrawn on every touch event while scrubbing. */
@Composable
private fun StopBands(data: ScrubberData, stops: List<DebugStop>, modifier: Modifier) {
    val edgePx = with(LocalDensity.current) { 1.dp.toPx() }
    Spacer(
        modifier.drawWithCache {
            val edges = FloatArray(stops.size * 2)
            stops.forEachIndexed { i, stop ->
                edges[2 * i] = data.xFractionAt(stop.startTs) * size.width
                edges[2 * i + 1] = data.xFractionAt(stop.endTs) * size.width
            }
            onDrawBehind {
                for (i in stops.indices) {
                    val left = edges[2 * i]
                    val right = edges[2 * i + 1]
                    drawRect(STOP_BAND_FILL, Offset(left, 0f), Size(right - left, size.height))
                    drawLine(STOP_BAND_EDGE, Offset(left, 0f), Offset(left, size.height), strokeWidth = edgePx)
                    drawLine(STOP_BAND_EDGE, Offset(right, 0f), Offset(right, size.height), strokeWidth = edgePx)
                }
            }
        },
    )
}

private suspend fun PointerInputScope.detectScrub(onScrubStart: () -> Unit, onScrubEnd: (lifted: Boolean) -> Unit, onScrub: (x: Float) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
        onScrubStart()
        onScrub(slop.position.x)
        onScrubEnd(holdDrag(slop.id) { onScrub(it.position.x) })
    }
}

@Composable
internal fun TrackScrubber(
    data: ScrubberData,
    selectedIndex: Int?,
    /** Fires when a tap or a drag picks a fix; null disables scrubbing. */
    onSelect: ((Int?) -> Unit)?,
    cut: CutState?,
    /** Fires when a gesture settles on a fix to compute [cut]; null disables cutting. */
    onCutOffered: ((Int) -> Unit)?,
    onCut: () -> Unit,
    /** Start zone of the track; using the arrival zone at the far end would make the time axis read non-monotonically. */
    zone: ZoneId,
    stops: List<DebugStop>,
    modifier: Modifier,
) {
    val graph = data as? MetricGraphData
    val points = data.points
    val reader = timelineZone()
    val shiftColor = zoneShiftColor
    val readerClock = LocalReaderClock.current
    // Measured via onSizeChanged instead of BoxWithConstraints, whose subcomposition would re-run
    // the plot on every touch.
    var plotWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val plotWidth = with(density) { plotWidthPx.toDp() }
    // TrackScrubber recomposes per touch event and graph.plot() is O(points).
    val plot = remember(graph, plotWidthPx) { if (graph == null || plotWidthPx == 0) null else graph.plot(plotWidthPx) }
    fun selectable(i: Int) = graph == null || plot?.drawn?.get(i) == true
    val t0 = data.t0
    val tSpan = data.tSpan

    // Runs per drag event while scrubbing, so it binary-searches the (sorted) timestamps instead of
    // scanning them all.
    fun PointerInputScope.indexAt(x: Float): Int? {
        val inset = PLOT_INSET.toPx()
        val width = size.width - 2 * inset
        if (width <= 0f) return null
        // Keep the epoch-millis math in Long: t0 (~1.8e12) + Float promotes to Float, whose
        // precision at that magnitude quantizes the target to ~131 s steps.
        val target = t0 + (((x - inset) / width).coerceIn(0f, 1f) * tSpan).toLong()
        var lo = 0
        var hi = points.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (points[mid].timestamp < target) lo = mid + 1 else hi = mid
        }
        var left = lo - 1
        while (left >= 0 && !selectable(left)) left--
        var right = lo
        while (right <= points.lastIndex && !selectable(right)) right++
        val leftDist = if (left >= 0) target - points[left].timestamp else Long.MAX_VALUE
        val rightDist = if (right <= points.lastIndex) {
            kotlin.math.abs(points[right].timestamp - target)
        } else {
            Long.MAX_VALUE
        }
        return when {
            left < 0 && right > points.lastIndex -> null
            leftDist <= rightDist -> left
            else -> right
        }
    }

    Column(modifier.padding(vertical = 12.dp).height(120.dp)) {
        val strokePx = with(LocalDensity.current) { 2.dp.toPx() }
        val padPx = with(LocalDensity.current) { PLOT_PAD.toPx() }
        val cursorColor = MaterialTheme.colorScheme.onSurface
        val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        val view = LocalView.current
        val pointTick = remember(data) { ThrottledTick(view, tickOnFirst = true) }
        fun select(index: Int?, onSelect: (Int?) -> Unit) {
            pointTick.onChange(index)
            onSelect(index)
        }
        // Toggled only at gesture boundaries so the cut chip never sits under a dragging finger
        // and doesn't recompose per touch.
        var offerCut by remember { mutableStateOf(false) }
        // On a metric plot, a fix without a value has no y-coordinate for the cursor.
        val selValue = selectedIndex?.let { graph?.values?.getOrNull(it) }
        val sel = selectedIndex?.takeIf { it in points.indices && (graph == null || selValue != null) }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                // Over the inset too, so the fix at either end is taken from the scrubber's edge.
                .then(
                    if (onSelect == null) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(data) {
                                detectTapGestures { offset ->
                                    select(indexAt(offset.x), onSelect)
                                    offerCut = true
                                }
                            }
                            .pointerInput(data) {
                                detectScrub(
                                    onScrubStart = { offerCut = false },
                                    onScrubEnd = { offerCut = it },
                                ) { x -> select(indexAt(x), onSelect) }
                            }
                    },
                )
                .padding(horizontal = PLOT_INSET)
                .onSizeChanged { plotWidthPx = it.width },
        ) {
            if (stops.isNotEmpty()) StopBands(data, stops, Modifier.fillMaxSize())
            if (plot != null) MetricPlot(plot, Modifier.fillMaxSize())
            if (data is FixTimes) FixDots(data, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                if (sel != null) {
                    val x = data.xFraction(sel) * size.width
                    drawLine(
                        cursorColor.copy(alpha = 0.6f),
                        Offset(x, 0f),
                        Offset(x, size.height),
                        strokeWidth = strokePx / 2,
                    )
                    val y = if (data is FixTimes) fixLineY(size.height) else selValue?.let { plot?.yOf(it, size.height, padPx) }
                    if (y != null) drawCircle(cursorColor, radius = strokePx * 2, center = Offset(x, y))
                }
            }
            if (plot != null) {
                Text(
                    plot.maxLabel,
                    modifier = Modifier.align(Alignment.TopStart).padding(vertical = RANGE_LABEL_PAD),
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor,
                )
                Text(
                    plot.minLabel,
                    modifier = Modifier.align(Alignment.BottomStart).padding(vertical = RANGE_LABEL_PAD),
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor,
                )
            }
            if (sel != null) {
                val reading = buildAnnotatedString {
                    if (graph != null && selValue != null) {
                        append(graph.label(selValue))
                        append(" · ")
                    }
                    appendTime(
                        points[sel].timestamp, zone, reader, shiftColor, readerClock,
                    )
                }
                val cutOffered = offerCut && onCutOffered != null
                if (cutOffered) LaunchedEffect(sel) { onCutOffered(sel) }
                // Placed on the roomier side via padding from the cursor so the card avoids
                // covering the line and stays inside the plot without measuring it.
                val cursor = plotWidth * data.xFraction(sel)
                val gap = 10.dp
                // Below the max label's row, which a bubble left of the cursor would cover just
                // past the middle.
                val top = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() } + RANGE_LABEL_PAD * 2
                CursorReading(
                    reading = reading,
                    cutOffered = cutOffered,
                    state = cut?.takeIf { it.index == sel },
                    onCut = onCut,
                    modifier = if (cursor < plotWidth / 2) {
                        Modifier.align(Alignment.TopStart).padding(start = cursor + gap, end = gap, top = top)
                    } else {
                        Modifier.align(Alignment.TopEnd).padding(end = plotWidth - cursor + gap, start = gap, top = top)
                    },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = PLOT_INSET, vertical = 1.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // No label carries an offset: marking one would assert the whole track ran on the
            // start's clock, which is false past a border crossing. Placing the crossing would
            // take resolving a zone per fix.
            Text(
                timeText(t0, zone),
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
            )
            Text(
                timeText(t0 + (tSpan / 2).toLong(), zone),
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
            )
            Text(
                timeText(t0 + tSpan.toLong(), zone),
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
            )
        }
    }
}
