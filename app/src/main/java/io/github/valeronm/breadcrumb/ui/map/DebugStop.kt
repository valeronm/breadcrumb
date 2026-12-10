package io.github.valeronm.breadcrumb.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import io.github.valeronm.breadcrumb.data.TrackPoints
import io.github.valeronm.breadcrumb.data.db.TrackStop
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.ui.DebugTools

internal data class DebugStop(val circle: MapCircle, val startTs: Long, val endTs: Long)

// A stop whose fixes barely spread would draw a circle too small to show beside the track line.
private const val MIN_STOP_CIRCLE_M = 30.0

/** Keyed on [points] because a write that moves them moves the stops. */
@Composable
internal fun rememberDebugStops(
    trackId: Long?,
    points: TrackPoints?,
    load: suspend (trackId: Long) -> List<TrackStop>,
): State<List<DebugStop>> {
    val enabled = DebugTools.enabled
    return produceState(emptyList(), trackId, points, enabled) {
        value = emptyList()
        val id = trackId ?: return@produceState
        if (!enabled) return@produceState
        value = load(id).map {
            DebugStop(MapCircle(Coordinate(it.lat, it.lon), maxOf(it.spreadM, MIN_STOP_CIRCLE_M)), it.startTs, it.endTs)
        }
    }
}
