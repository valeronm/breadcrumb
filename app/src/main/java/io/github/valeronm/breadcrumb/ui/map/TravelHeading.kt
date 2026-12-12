package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.DistanceFn
import kotlin.math.atan2
import kotlin.math.cos

/**
 * A fix's reported course swings by tens of degrees at walking pace and is noise at a standstill. The reach is
 * measured in a straight line rather than along the track, which fixes scattered around a stop would lengthen.
 */
internal fun travelHeading(points: List<TrackPoint>, distance: DistanceFn): Float? {
    val last = points.lastOrNull() ?: return null
    val from = points.lastOrNull {
        distance.meters(it.latitude, it.longitude, last.latitude, last.longitude) >= HEADING_REACH_M
    } ?: return null
    val north = last.latitude - from.latitude
    val east = (last.longitude - from.longitude) * cos(Math.toRadians(last.latitude))
    return ((Math.toDegrees(atan2(east, north)) + 360.0) % 360.0).toFloat()
}

/** Long enough to outlast a fix's scatter, short enough that a turn shows soon after it is walked. */
private const val HEADING_REACH_M = 20.0
