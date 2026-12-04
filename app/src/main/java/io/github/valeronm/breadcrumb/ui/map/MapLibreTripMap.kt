package io.github.valeronm.breadcrumb.ui.map

import android.graphics.Color
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.google.gson.JsonObject
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.GreatCircle
import io.github.valeronm.breadcrumb.domain.pin
import io.github.valeronm.breadcrumb.domain.places.TripPlaces
import io.github.valeronm.breadcrumb.domain.places.placeCategory
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.ui.INTERVAL_END_ARGB
import io.github.valeronm.breadcrumb.ui.tracks.TouchingTrack
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.utils.ColorUtils
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val TRIP_MARKER_SOURCE = "trip-marker-src"
private const val TRIP_MARKER_LAYER = "trip-marker-layer"
private const val TOUCHING_LINES = "touching-lines"
private const val TOUCHING_END_SOURCE = "touching-end-src"
private const val TOUCHING_END_LAYER = "touching-end-layer"
private const val TOUCHING_INDEX_KEY = "touching"
private const val TOUCHING_COLOR_KEY = "color"
private const val TOUCHING_END_RADIUS = 4f
private const val TOUCHING_END_STROKE = 1.5f

/** Half-width around a single trip end so surrounding streets remain readable. */
private const val LONE_END_REACH_M = 2_000.0

private const val TRIP_DIRECTION_IMG = "trip-direction"
private const val TRIP_DIRECTION_LAYER = "trip-direction-layer"
private const val TRIP_DIRECTION_SPACING = 60f

private const val TRIP_LINE = "trip-line"
private const val TRIP_DIRECTION_SOURCE = "trip-direction-src"

/** Reference-equal by design so repeating a request for the same [at] still triggers a camera move. */
internal class MapCenterRequest(val at: Coordinate, val bearing: Float? = null, val glide: Boolean = false)

@Composable
internal fun MapLibreTripMap(
    origin: Coordinate?,
    destination: Coordinate?,
    places: List<OverviewPlace>,
    shape: List<Coordinate>,
    activity: ActivityType?,
    onLongPress: (Coordinate) -> Unit,
    /** Reports the tapped pin's coordinate (not the touch point) and its label if present. */
    onPlaceTap: (Coordinate, String?) -> Unit,
    /** Re-fits the camera to the whole trip when this differs from the value last applied. */
    frameKey: Any,
    obscured: () -> MapInsets,
    modifier: Modifier = Modifier,
    /** Whether [places] are drawn; when not, they answer no tap either. */
    showPlaces: Boolean = true,
    touching: List<TouchingTrack> = emptyList(),
    onTouchingTap: (TouchingTrack) -> Unit = {},
    originPlace: TripPlaces.Outcome = TripPlaces.Outcome.None,
    destinationPlace: TripPlaces.Outcome = TripPlaces.Outcome.None,
    continuing: Set<ManualPath.End> = emptySet(),
    /** The color [continuing] ends draw in; null draws them in the trip's own color. */
    continuingArgb: Int? = null,
    center: MapCenterRequest? = null,
    onCenterSettled: (Coordinate) -> Unit = {},
) {
    val originLabel = stringResource(R.string.addtrip_origin)
    val destinationLabel = stringResource(R.string.addtrip_destination)
    val path = remember(shape, origin, destination) {
        if (origin == null || destination == null) null else ManualPath.line(origin, destination, shape)
    }
    val arcs = path != null && GreatCircle.drawsPath(path.size, activity)
    val line = remember(path, arcs) { path?.let { drawnLine(it, arcs) } }
    // Frame the drawn line because a road or great-circle arc can bow outside the bounding box of its ends.
    val trip = line ?: listOfNotNull(origin, destination)
    val originMarker = TripPlaces.markerOf(originPlace, ManualPath.End.ORIGIN in continuing)
    val destinationMarker = TripPlaces.markerOf(destinationPlace, ManualPath.End.DESTINATION in continuing)
    val continuingEnds = listOfNotNull(
        origin?.takeIf { originMarker == TripPlaces.Marker.POINT },
        destination?.takeIf { destinationMarker == TripPlaces.Marker.POINT },
    )
    MapLibreStyledMap(
        modifier = modifier,
        obscured = obscured,
        frame = { map -> tripMapFrame(map, trip, places, force = true) },
        frameKey = frameKey,
        keepInView = { map -> tripMapFrame(map, trip, places, force = false)?.let(map::moveCamera) },
        keepInViewKey = origin to destination,
        centerRequest = center,
        // The zoom stays where the user put it: they asked to go somewhere, not to see it at a particular scale.
        onCenterRequest = { map, request -> centerOn(map, request.at.toLatLng()) },
        onCameraIdle = onCenterSettled,
        onLongClick = onLongPress,
        onClick = { map, at ->
            val touched = featureNear(map, at, TOUCHING_END_LAYER)
                ?.takeIf { it.hasProperty(TOUCHING_INDEX_KEY) }
                ?.let { touching.getOrNull(it.getNumberProperty(TOUCHING_INDEX_KEY).toInt()) }
            if (touched != null) {
                onTouchingTap(touched)
                true
            } else {
                val feature = overviewFeatureNear(map, at)
                val point = feature?.geometry() as? Point
                if (point != null) {
                    onPlaceTap(
                        Coordinate(point.latitude(), point.longitude()),
                        // Unnamed features carry an empty label, not an absent one.
                        feature.getStringProperty(LABEL_KEY)?.takeIf { it.isNotEmpty() },
                    )
                }
                point != null
            }
        },
        onStyleLoaded = { ctx, style, dark ->
            addOverviewCircles(style, dark, minZoom = 0f)
            addContextLines(style, TOUCHING_LINES, dark)
            // Under the pins, so the ends stay readable where the line meets them.
            addCasedLines(style, TRIP_LINE)
            // The line's points run origin to destination, which a line-placed symbol faces along.
            style.addSource(GeoJsonSource(TRIP_DIRECTION_SOURCE))
            style.addImage(TRIP_DIRECTION_IMG, drawableBitmap(ctx, R.drawable.ic_trip_direction))
            style.addLayer(
                SymbolLayer(TRIP_DIRECTION_LAYER, TRIP_DIRECTION_SOURCE).withProperties(
                    PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                    PropertyFactory.symbolSpacing(TRIP_DIRECTION_SPACING),
                    PropertyFactory.iconImage(TRIP_DIRECTION_IMG),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                ),
            )
            // Over the trip's line, which would otherwise cover the point where it joins a track.
            addTouchingEndLayer(style)
            // The place pins are added after the tracks and endpoints so they draw over them.
            addOverviewLayers(ctx, style, dark)
            addSpotPinImage(ctx, style)
            style.addSource(GeoJsonSource(TRIP_MARKER_SOURCE))
            style.addLayer(labeledSymbolLayer(dark, TRIP_MARKER_LAYER, TRIP_MARKER_SOURCE))
        },
        styled = {
            val lineArgb = mapActivityArgb(activity, dark)
            LaunchedEffect(showPlaces) { showOverview(style, showPlaces) }
            OverviewCirclesFeed(places)
            OverviewPlacesFeed(places)
            ContextLineBuild(TOUCHING_LINES, touching) { touchingLines(touching, dark) }
            CasedLineBuild(TRIP_LINE, path, arcs, lineArgb) {
                listOfNotNull(path?.let { tripLine(it, arcs, lineArgb) })
            }
            SourceFeed(TRIP_DIRECTION_SOURCE, line) { lineCollection(line) }
            val endArgb = continuingArgb ?: lineArgb
            SourceFeed(TOUCHING_END_SOURCE, touching, continuingEnds, endArgb) {
                touchingEndCollection(touching, continuingEnds, endArgb, dark)
            }
            SourceFeed(
                TRIP_MARKER_SOURCE,
                origin,
                originPlace,
                originMarker,
                originLabel,
                destination,
                destinationPlace,
                destinationMarker,
                destinationLabel,
            ) {
                FeatureCollection.fromFeatures(
                    listOfNotNull(
                        endPin(origin, originPlace, originMarker, originLabel),
                        endPin(destination, destinationPlace, destinationMarker, destinationLabel),
                    ),
                )
            }
        },
    )
}

private fun endPin(at: Coordinate?, place: TripPlaces.Outcome, marker: TripPlaces.Marker, label: String): Feature? =
    at?.takeUnless { marker == TripPlaces.Marker.POINT }?.let { endpointFeature(it, endPinImage(place, marker), label) }

private fun endPinImage(place: TripPlaces.Outcome, marker: TripPlaces.Marker): String = when {
    place is TripPlaces.Outcome.Held -> placePinImage(place.place.placeCategory, withGlyph = true)
    marker == TripPlaces.Marker.SPOT -> SPOT_PIN_IMAGE
    else -> placePinImage(null, withGlyph = true)
}

private fun colorProps(argb: Int) = JsonObject().apply {
    addProperty(TOUCHING_COLOR_KEY, ColorUtils.colorToRgbaString(argb))
}

internal fun touchingLines(touching: List<TouchingTrack>, dark: Boolean): List<CasedLine> =
    touching.flatMap { track ->
        val argb = mapActivityArgb(track.activity, dark)
        track.lines.map { CasedLine(it, argb) }
    }

private fun tripLine(path: List<Coordinate>, arcs: Boolean, argb: Int) =
    CasedLine(path, intArrayOf(argb), BooleanArray(path.size), unmeasured = !TrackOrigin.MANUAL.measuresMotion, arcs)

private fun touchingEndCollection(
    touching: List<TouchingTrack>,
    continuing: List<Coordinate>,
    endArgb: Int,
    dark: Boolean,
): FeatureCollection {
    val endColor = colorProps(endArgb)
    return FeatureCollection.fromFeatures(
        touching.mapIndexed { i, track ->
            val props = colorProps(mapActivityArgb(track.activity, dark)).apply { addProperty(TOUCHING_INDEX_KEY, i) }
            Feature.fromGeometry(track.touching.toPoint(), props)
        } + continuing.map { Feature.fromGeometry(it.toPoint(), endColor) },
    )
}

private fun lineCollection(line: List<Coordinate>?): FeatureCollection =
    FeatureCollection.fromFeatures(
        listOfNotNull(
            line?.takeIf { it.size >= 2 }
                ?.let { Feature.fromGeometry(LineString.fromLngLats(it.map(Coordinate::toPoint))) },
        ),
    )

/**
 * Skips reframing when [trip] is already well-centered unless [force]d, so a long-pressed pin
 * doesn't yank the camera under the user's finger.
 */
private fun tripMapFrame(
    map: MapLibreMap,
    trip: List<Coordinate>,
    places: List<OverviewPlace>,
    force: Boolean,
): CameraUpdate? {
    val positions = trip.map { it.toLatLng() }
    return when {
        positions.isEmpty() -> if (force) allPlacesFrame(map, places) else null

        !force && showsWell(map, positions) -> null

        else -> {
            val framed = trip.singleOrNull()?.let { squareAround(it, LONE_END_REACH_M) } ?: positions
            frameUpdate(map, framed + circleReaches(places), singlePointZoom = 9.0)
        }
    }
}

private fun circleReaches(places: List<OverviewPlace>): List<LatLng> =
    places.flatMap { place -> place.radiusM?.let { squareAround(place.marker.location, it) }.orEmpty() }

private fun addTouchingEndLayer(style: Style) {
    style.addSource(GeoJsonSource(TOUCHING_END_SOURCE))
    style.addLayer(
        CircleLayer(TOUCHING_END_LAYER, TOUCHING_END_SOURCE).withProperties(
            PropertyFactory.circleColor(Expression.get(TOUCHING_COLOR_KEY)),
            PropertyFactory.circleRadius(TOUCHING_END_RADIUS),
            // White in both shades: a dot on a line's end sits over the black border of its outline.
            PropertyFactory.circleStrokeColor(Color.WHITE),
            PropertyFactory.circleStrokeWidth(TOUCHING_END_STROKE),
        ),
    )
}

private const val STAY_HIGHLIGHT_SOURCE = "stay-highlight-src"
private const val STAY_HIGHLIGHT_FILL = "stay-highlight-fill"
private const val STAY_HIGHLIGHT_LINE = "stay-highlight-line"
private const val STAY_ENDPOINT_SOURCE = "stay-endpoint-src"
private const val STAY_ENDPOINT_LAYER = "stay-endpoint-layer"

// Ends a few meters apart frame at the map's closest zoom unless a circle joins the frame.
private const val STAY_END_PAD_M = 50.0

@Composable
internal fun MapLibreStayMap(
    arrival: Coordinate?,
    departure: Coordinate?,
    places: List<OverviewPlace>,
    /** Place highlighted as the stay's subject and framed alone; null frames every place circle. */
    highlightKey: String?,
    touching: List<TouchingTrack>,
    /** Re-fits the camera when this differs from the value last applied. */
    frameKey: Any,
    obscured: () -> MapInsets,
    modifier: Modifier = Modifier,
    /** Drawn under the pins and excluded from framing. */
    endpoints: List<Coordinate> = emptyList(),
    /** Drawn as rings under the pins and excluded from framing. */
    statedEndpoints: List<Coordinate> = emptyList(),
    topStart: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val ends = listOfNotNull(arrival, departure)
    val (highlighted, others) = remember(places, highlightKey) { places.partition { it.key == highlightKey } }
    val framedPlaces = if (highlightKey == null) places else highlighted
    MapLibreStyledMap(
        modifier = modifier,
        obscured = obscured,
        frame = { map -> stayMapFrame(map, ends, framedPlaces, force = true) },
        frameKey = frameKey,
        keepInView = { map -> stayMapFrame(map, ends, framedPlaces, force = false)?.let(map::moveCamera) },
        keepInViewKey = arrival to departure,
        topStart = topStart,
        onStyleLoaded = { ctx, style, dark ->
            addOverviewCircles(style, dark, minZoom = 0f)
            style.addSource(GeoJsonSource(STAY_HIGHLIGHT_SOURCE))
            addCaptureCircleLayers(style, STAY_HIGHLIGHT_SOURCE, STAY_HIGHLIGHT_FILL, STAY_HIGHLIGHT_LINE)
            addContextLines(style, TOUCHING_LINES, dark)
            style.addSource(GeoJsonSource(STAY_ENDPOINT_SOURCE))
            addEndpointDotImage(ctx, style)
            style.addLayer(markerSymbolLayer(STAY_ENDPOINT_LAYER, STAY_ENDPOINT_SOURCE))
            addStatedRingImage(ctx, style)
            addTouchingEndLayer(style)
            // The place pins are added last so they draw over the tracks and endpoints.
            addOverviewLayers(ctx, style, dark, highlights = true)
        },
        styled = {
            OverviewCirclesFeed(others)
            SourceFeed(STAY_HIGHLIGHT_SOURCE, highlighted) { overviewCircles(highlighted) }
            BackgroundSourceFeed(STAY_ENDPOINT_SOURCE, endpoints, statedEndpoints) {
                FeatureCollection.fromFeatures(
                    endpoints.map { endpointFeature(it, IMG_ENDPOINT) } +
                        statedEndpoints.map { endpointFeature(it, IMG_ASSIGNED) },
                )
            }
            OverviewPlacesFeed(places, highlightKey)
            ContextLineBuild(TOUCHING_LINES, touching) { touchingLines(touching, dark) }
            SourceFeed(TOUCHING_END_SOURCE, touching, ends) {
                touchingEndCollection(touching, ends, INTERVAL_END_ARGB, dark)
            }
        },
    )
}

private fun stayMapFrame(map: MapLibreMap, ends: List<Coordinate>, places: List<OverviewPlace>, force: Boolean): CameraUpdate? {
    val positions = ends.map { it.toLatLng() }
    return when {
        positions.isEmpty() -> if (force) allPlacesFrame(map, places) else null
        !force && showsWell(map, positions) -> null
        else -> frameUpdate(map, ends.flatMap { squareAround(it, STAY_END_PAD_M) } + circleReaches(places), singlePointZoom = 9.0)
    }
}
