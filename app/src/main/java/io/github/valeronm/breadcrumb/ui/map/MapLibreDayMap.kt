package io.github.valeronm.breadcrumb.ui.map

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.domain.Coordinate

/**
 * A day's tracks over a field of places, drawn as the journey map draws them. The camera fits [frame] above
 * [loweredPx] of the bottom edge whatever covers the map at the time, and again when [frameKey] changes.
 */
@Composable
internal fun MapLibreDayMap(
    lines: List<JourneyLine>,
    liveLines: List<JourneyLine>,
    places: List<OverviewPlace>,
    frame: List<Coordinate>,
    frameKey: Any?,
    camera: CameraCarry,
    loweredPx: Int,
    obscured: () -> MapInsets,
    /** The phone's position, where the camera goes and the dot is drawn — see [MapCenterRequest]. */
    goTo: MapCenterRequest?,
    onOpenPlace: (String) -> Unit,
    modifier: Modifier = Modifier,
    topStart: (@Composable ColumnScope.() -> Unit)? = null,
    corner: @Composable () -> Unit = {},
) {
    MapLibreStyledMap(
        modifier = modifier,
        camera = camera,
        obscured = obscured,
        topStart = topStart,
        corner = corner,
        frame = { map ->
            val lowered = covered(map, MapInsets(0, loweredPx))
            frameTo(map, frame.map { it.toLatLng() }, singlePointZoom = 13.0, shown = lowered)
        },
        frameKey = frameKey,
        // The live line alone: the rest of the frame fills in as a day loads, which would offer a reset on
        // every open.
        frameCovers = liveLines.map { it.corners },
        openAt = goTo?.let { request -> { map -> moveCameraTo(map, request.at) } },
        centerRequest = goTo,
        onCenterRequest = ::moveCameraTo,
        onClick = { map, at -> overviewPlaceKeyNear(map, at)?.also(onOpenPlace) != null },
        onStyleLoaded = { ctx, style, dark ->
            addJourneyLayers(ctx, style, dark)
            addUserLocationLayer(style)
        },
        styled = {
            JourneyFeeds(lines, liveLines, places)
            // A request that turns null leaves the dot where the last one put it.
            goTo?.let { UserLocationFeed(it.at) }
        },
    )
}
