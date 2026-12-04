package io.github.valeronm.breadcrumb.ui.map

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.sinh

/**
 * The latitude to put at the middle of a map [mapPx] tall so that it ends at the world's edges, where [latitude],
 * centered between [topPx] and [bottomPx] of padding, would carry it past them; null where it does not, or where the
 * world is shorter than the map.
 */
internal fun worldBoundCenter(latitude: Double, worldPx: Double, mapPx: Double, topPx: Double, bottomPx: Double): Double? {
    if (worldPx < mapPx) return null
    val paddedMiddle = topPx + (mapPx - topPx - bottomPx) / 2
    val y = (0.5 - worldY(latitude) / WORLD_DP) * worldPx
    val bound = y.coerceIn(paddedMiddle, worldPx - mapPx + paddedMiddle)
    if (bound == y) return null
    val middle = bound - paddedMiddle + mapPx / 2
    return Math.toDegrees(atan(sinh(PI * (1 - 2 * middle / worldPx))))
}
