package io.github.valeronm.breadcrumb.ui.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.TrackPoints
import io.github.valeronm.breadcrumb.domain.tracks.StopFinder
import io.github.valeronm.breadcrumb.ui.DebugTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class DebugStop(val circle: MapCircle, val startTs: Long, val endTs: Long)

// A stop whose fixes barely spread would draw a circle too small to show beside the track line.
private const val MIN_STOP_CIRCLE_M = 30.0

@Composable
internal fun rememberDebugStops(trackPoints: TrackPoints?, source: String?): State<List<DebugStop>> {
    val enabled = DebugTools.enabled
    return produceState(emptyList(), trackPoints?.all, source, enabled) {
        value = emptyList()
        val loaded = trackPoints ?: return@produceState
        if (!enabled || !StopFinder.runsFor(source)) return@produceState
        value = withContext(Dispatchers.Default) {
            StopFinder.find(loaded.all, StopFinder.SHIPPED, AndroidDistance).map {
                DebugStop(MapCircle(it.center, maxOf(it.spreadM, MIN_STOP_CIRCLE_M)), it.startTs, it.endTs)
            }
        }
    }
}
