package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.domain.Coordinate
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow

/** One place to reveal, in the order places claim room. */
internal class RevealCandidate(val location: Coordinate, val shows: Shows) {
    val pin: Boolean get() = shows != Shows.DOT
}

/** What a place grows into as zooming in makes room for it. */
internal enum class Shows {
    DOT,
    PIN,

    /** Its pin at every zoom, room or not, being what the map is about. */
    ALWAYS_PIN,
}

/** The zoom from which a place shows as a dot, and the zoom from which it shows as a pin instead. */
internal data class Reveal(val dotZoom: Int, val pinZoom: Int?)

/** The zoom from which every place shows, room or not. */
internal const val REVEAL_ALL_ZOOM = 18

/** Clamped outside its [stops], so the smallest scale holds out to a world view without a stop of its own. */
internal class ZoomRamp(vararg val stops: Pair<Int, Float>) {
    fun at(zoom: Int): Float {
        val upper = stops.indexOfFirst { it.first >= zoom }
        if (upper == -1) return stops.last().second
        if (upper == 0) return stops.first().second
        val (z0, s0) = stops[upper - 1]
        val (z1, s1) = stops[upper]
        return s0 + (s1 - s0) * (zoom - z0) / (z1 - z0)
    }
}

/**
 * The pin shrinks harder than the dot: a wide view asks where places are, not which is which, and the
 * dots stay visible as a density without catching the pin up.
 */
internal object OverviewMarkers {
    val pinScale = ZoomRamp(8 to PIN_MIN_SCALE, GLYPH_ZOOM.toInt() to 0.76f, 12 to 1f)
    val dotScale = ZoomRamp(8 to 0.65f, GLYPH_ZOOM.toInt() to 0.8f, 12 to 1f)

    fun pinRadiusDp(zoom: Int): Float = PIN_RADIUS_DP * pinScale.at(zoom)

    /** A pin place's dot is its pin's disc at the pin's smallest scale. */
    fun dotScaleAt(zoom: Int, pin: Boolean): Float = if (pin) PIN_MIN_SCALE else dotScale.at(zoom)

    fun dotRadiusDp(zoom: Int, pin: Boolean): Float = (if (pin) PIN_RADIUS_DP else DOT_RADIUS_DP) * dotScaleAt(zoom, pin)

    /** The scale that draws a place's dot image as a speck, the same size whichever image that is. */
    fun speckScale(pin: Boolean): Float = SPECK_RADIUS_DP / if (pin) PIN_RADIUS_DP else DOT_RADIUS_DP
}

/** How far a speck reaches: small enough that a cluster of them reads as a density, not as markers to tap. */
private const val SPECK_RADIUS_DP = 2.5f

/** Must equal how far the white halo reaches in `ic_marker_unnamed` and its variants. */
internal const val DOT_RADIUS_DP = 12f * 11f / 24f

/** The pin's smallest scale, and the scale of the disc a named place shows as before its pin has room. */
internal const val PIN_MIN_SCALE = 0.4f

/** The clear ground kept between two markers' drawn edges. */
private const val MARKER_GAP_DP = 2f

/**
 * When each of [ranked] shows: from the widest zoom inward, a place takes its pin, or failing that its
 * dot, at the first zoom where it clears every marker already shown there. Nothing shown is ever taken
 * back, so zooming in only promotes specks to dots and dots to pins; a place that took room at a wider
 * zoom can keep a higher-ranked one from its dot or pin. Zooms are whole, as the map samples a layout
 * property only at whole zooms.
 */
internal fun revealZooms(ranked: List<RevealCandidate>): List<Reveal> {
    val pass = RevealPass(ranked)
    for (zoom in 0..REVEAL_ALL_ZOOM) pass.revealAt(zoom)
    return pass.reveals()
}

private const val NOT_YET = -1

/** [revealZooms]' state across zooms: where each place sits on the map's plane at zoom 0, and the zooms found so far. */
private class RevealPass(private val ranked: List<RevealCandidate>) {
    private val planeX = DoubleArray(ranked.size) { worldX(ranked[it].location.lon) }
    private val planeY = DoubleArray(ranked.size) { worldY(ranked[it].location.lat) }
    private val dotZoom = IntArray(ranked.size) { if (ranked[it].shows == Shows.ALWAYS_PIN) 0 else NOT_YET }
    private val pinZoom = IntArray(ranked.size) { if (ranked[it].shows == Shows.ALWAYS_PIN) 0 else NOT_YET }

    fun revealAt(zoom: Int) {
        val scale = 2.0.pow(zoom)
        val pinRadius = OverviewMarkers.pinRadiusDp(zoom).toDouble()
        val largest = maxOf(pinRadius, OverviewMarkers.dotRadiusDp(zoom, pin = false).toDouble())
        val shown = ShownMarkers(ranked.size, cellDp = 2 * largest + MARKER_GAP_DP)
        for (i in ranked.indices) {
            shownRadius(i, zoom)?.let { shown.add(i, planeX[i] * scale, planeY[i] * scale, it) }
        }
        val everyone = zoom == REVEAL_ALL_ZOOM
        for (i in ranked.indices) {
            if (pinZoom[i] != NOT_YET) continue
            val x = planeX[i] * scale
            val y = planeY[i] * scale
            val dotRadius = dotRadius(i, zoom)
            when {
                ranked[i].pin && (everyone || shown.clears(i, x, y, pinRadius)) -> {
                    pinZoom[i] = zoom
                    if (dotZoom[i] == NOT_YET) dotZoom[i] = zoom
                    shown.add(i, x, y, pinRadius)
                }

                dotZoom[i] == NOT_YET && (everyone || shown.clears(i, x, y, dotRadius)) -> {
                    dotZoom[i] = zoom
                    shown.add(i, x, y, dotRadius)
                }
            }
        }
    }

    private fun shownRadius(i: Int, zoom: Int): Double? = when {
        pinZoom[i] != NOT_YET -> OverviewMarkers.pinRadiusDp(zoom).toDouble()
        dotZoom[i] != NOT_YET -> dotRadius(i, zoom)
        else -> null
    }

    private fun dotRadius(i: Int, zoom: Int): Double = OverviewMarkers.dotRadiusDp(zoom, pin = ranked[i].pin).toDouble()

    fun reveals(): List<Reveal> = List(ranked.size) { Reveal(dotZoom[it], pinZoom[it].takeIf { z -> z != NOT_YET }) }
}

/**
 * The markers shown at one zoom, bucketed in square cells no narrower than two of the largest markers
 * and a gap, so whatever a marker could touch lies in its own cell or the eight around it. A place
 * added again, as when its dot becomes its pin, replaces what it had.
 */
private class ShownMarkers(count: Int, private val cellDp: Double) {
    private val cells = HashMap<Long, MutableList<Int>>()
    private val xs = DoubleArray(count)
    private val ys = DoubleArray(count)

    /** NaN for a place not shown. */
    private val radii = DoubleArray(count) { Double.NaN }

    private fun cell(at: Double): Long = floor(at / cellDp).toLong()

    private fun key(column: Long, row: Long): Long = (column shl 32) xor (row and 0xFFFFFFFFL)

    fun add(i: Int, x: Double, y: Double, radius: Double) {
        if (radii[i].isNaN()) cells.getOrPut(key(cell(x), cell(y))) { ArrayList() } += i
        xs[i] = x
        ys[i] = y
        radii[i] = radius
    }

    /** Whether a marker of [radius] at [x], [y] keeps the gap to every marker shown other than place [i]'s own. */
    fun clears(i: Int, x: Double, y: Double, radius: Double): Boolean =
        near(x, y).none { j ->
            j != i && hypot(x - xs[j], y - ys[j]) < radius + radii[j] + MARKER_GAP_DP
        }

    private fun near(x: Double, y: Double): Sequence<Int> {
        val column = cell(x)
        val row = cell(y)
        return NEIGHBORHOOD.asSequence().flatMap { (dc, dr) -> cells[key(column + dc, row + dr)].orEmpty() }
    }

    private companion object {
        val NEIGHBORHOOD = (-1L..1L).flatMap { dc -> (-1L..1L).map { dr -> dc to dr } }
    }
}
