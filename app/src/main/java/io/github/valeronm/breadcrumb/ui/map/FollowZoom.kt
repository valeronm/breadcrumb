package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.DistanceFn

/**
 * How fast a followed recording moves, over its last [SPEED_WINDOW_MS] so one stray reading does not swing the zoom:
 * the speeds its fixes reported, or where none did, the ground they covered over the time.
 */
internal fun followSpeed(fixes: List<TrackPoint>, distance: DistanceFn): Double? {
    val last = fixes.lastOrNull() ?: return null
    val recent = fixes.takeLastWhile { last.timestamp - it.timestamp <= SPEED_WINDOW_MS }
    val reported = recent.mapNotNull { it.speed }
    if (reported.isNotEmpty()) return reported.average()
    val seconds = (last.timestamp - recent.first().timestamp) / 1_000.0
    if (seconds <= 0) return null
    return recent.zipWithNext { a, b -> distance.meters(a.latitude, a.longitude, b.latitude, b.longitude) }.sum() / seconds
}

/**
 * The zoom that follows a recording at [speedMps], farther out the faster it moves. A slower band waits until the
 * speed is [DOWN_MARGIN] under the band [held], so a speed hovering at a bound does not keep the map zooming.
 */
internal fun followZoom(speedMps: Double?, held: FollowBand?): FollowBand {
    if (speedMps == null) return held ?: FOLLOW_BANDS.first()
    val band = FOLLOW_BANDS.last { speedMps >= it.fromMps }
    val keep = held != null && held.fromMps > band.fromMps && speedMps >= held.fromMps * DOWN_MARGIN
    return if (keep) held else band
}

/** The zoom following holds from [fromMps] up to the next band's start. */
internal class FollowBand(val fromMps: Double, val zoom: Double)

// On foot, a bicycle or a slow city ride, a road, a highway or a train.
private val FOLLOW_BANDS = listOf(
    FollowBand(0.0, USER_LOCATION_ZOOM),
    FollowBand(2.5, 16.0),
    FollowBand(7.0, 15.0),
    FollowBand(17.0, 13.5),
)

private const val DOWN_MARGIN = 0.8

private const val SPEED_WINDOW_MS = 10_000L
