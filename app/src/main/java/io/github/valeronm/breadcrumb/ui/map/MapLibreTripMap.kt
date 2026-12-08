package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import android.graphics.Color
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.google.gson.JsonObject
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.GreatCircle
import io.github.valeronm.breadcrumb.domain.places.EndpointFix
import io.github.valeronm.breadcrumb.domain.places.TripPlaces
import io.github.valeronm.breadcrumb.domain.places.placeCategory
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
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
import kotlin.math.roundToInt

private const val TRIP_MARKER_SOURCE = "trip-marker-src"
private const val TRIP_MARKER_LAYER = "trip-marker-layer"
private const val TOUCHING_LINES = "touching-lines"
private const val ARRIVING_LINES = "arriving-lines"
private const val LEAVING_LINES = "leaving-lines"
private const val TOUCHING_END_SOURCE = "touching-end-src"
private const val TRACK_END_SOURCE = "track-end-src"
private const val TRACK_END_LAYER = "track-end-layer"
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
internal class MapCenterRequest(val at: Coordinate, val bearing: Float? = null, val glide: Boolean = false, val zoom: Double? = null)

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
    /**
     * Whether [continuing] ends are drawn as the tracks' own ends ([trackEndMarks]), for a map with no trip between
     * them; otherwise they draw in the trip's color.
     */
    continuingAsTrackEnds: Boolean = false,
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
    val originPoint = origin?.takeIf { originMarker == TripPlaces.Marker.POINT }
    val destinationPoint = destination?.takeIf { destinationMarker == TripPlaces.Marker.POINT }
    val continuingEnds = listOfNotNull(originPoint, destinationPoint)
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
            addCasedLines(style, TOUCHING_LINES)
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
            addEndpointDotImages(ctx, style)
            addTrackEndLayer(style)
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
            CasedLineBuild(TOUCHING_LINES, touching) { touchingLines(touching, dark) }
            CasedLineBuild(TRIP_LINE, path, arcs, lineArgb) {
                listOfNotNull(path?.let { tripLine(it, arcs, lineArgb) })
            }
            SourceFeed(TRIP_DIRECTION_SOURCE, line) { lineCollection(line) }
            val inTripColor = continuingEnds.takeUnless { continuingAsTrackEnds }.orEmpty()
            SourceFeed(TOUCHING_END_SOURCE, touching, inTripColor, lineArgb) {
                touchingEndCollection(touching, dark, inTripColor, lineArgb)
            }
            TrackEndFeed(if (continuingAsTrackEnds) trackEndMarks(originPoint, destinationPoint) else emptyList())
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

/**
 * The tracks touching a stay, faded by how far each fix of theirs lies from it along the track: whole for the first
 * [fromM], fading out to nothing by [toM].
 */
internal data class TravelFade(val fromM: Double, val toM: Double)

/**
 * Fading over the radius of the stay's frame ([stayFrame]) around its place, or its [middle] with none, once the
 * touching tracks have gone as far.
 */
internal fun stayFade(ends: List<Coordinate>, middle: Coordinate?, framed: List<OverviewPlace>): TravelFade? {
    val center = framed.firstOrNull()?.marker?.location ?: middle ?: return null
    val fromM = stayFrame(ends, framed).maxOfOrNull { flatMeters(center, it) }?.takeIf { it > 0 } ?: return null
    return TravelFade(fromM, 2 * fromM)
}

/** How far along each of [touching]'s lines every fix lies from where the track meets the stay, by track id. */
internal fun traveledFromStay(touching: List<TouchingTrack>): Map<Long, DoubleArray> {
    val traveled = HashMap<Long, DoubleArray>()
    for (track in touching) walkFromStay(track, traveled)
    return traveled
}

private fun walkFromStay(track: TouchingTrack, traveled: MutableMap<Long, DoubleArray>) {
    var along = 0.0
    var last: Coordinate? = null
    for (line in if (track.precedes) track.lines.asReversed() else track.lines) {
        val distances = DoubleArray(line.fixCount)
        for (fix in if (track.precedes) line.fixCount - 1 downTo 0 else 0 until line.fixCount) {
            val at = Coordinate(line.lonLat[2 * fix + 1], line.lonLat[2 * fix])
            last?.let { along += flatMeters(it, at) }
            last = at
            distances[fix] = along
        }
        traveled[line.trackId] = distances
    }
}

internal fun touchingLines(touching: List<TouchingTrack>, dark: Boolean, fade: TravelFade? = null): List<CasedLine> {
    if (fade == null) return plainTouchingLines(touching, dark)
    val traveled = traveledFromStay(touching)
    return touching.flatMap { track ->
        val argb = mapActivityArgb(track.activity, dark)
        track.lines.map { line -> fadingAway(line, argb, fade, traveled.getValue(line.trackId), dark) }
    }
}

/**
 * [line] in [argb], in full color for the first [fromM][TravelFade.fromM] [along] the way from the stay. Over the first
 * half of the fade past it, the line blends down to the muted look ([mutedKeep] over [landArgb]), opaque so its
 * stretches show no seam where they meet.
 * Over the second, it turns see-through and ends, in a few steps, since each step's meeting shows as a dot.
 */
private fun fadingAway(line: JourneyLine, argb: Int, fade: TravelFade, along: DoubleArray, dark: Boolean): CasedLine {
    val mutedKeep = mutedKeep(dark)
    val rgb = argb and 0xFFFFFF
    val keeps = FloatArray(along.size)
    val colors = IntArray(along.size) { fix ->
        val past = (along[fix] - fade.fromM) / (fade.toM - fade.fromM)
        val color = stepped(1 - 2 * past, BLEND_STEPS)
        keeps[fix] = (mutedKeep + (1 - mutedKeep) * color).toFloat()
        (stepped(2 - 2 * past, SEE_THROUGH_STEPS) * 255).roundToInt() shl 24 or rgb
    }
    return CasedLine(line, colors, keeps, landArgb(dark))
}

/** [share], between 0 and 1, to the nearest of [steps], so a fade's runs are few rather than one per fix. */
private fun stepped(share: Double, steps: Int): Double = (share.coerceIn(0.0, 1.0) * steps).roundToInt().toDouble() / steps

private const val BLEND_STEPS = 12
private const val SEE_THROUGH_STEPS = 5

private fun plainTouchingLines(touching: List<TouchingTrack>, dark: Boolean): List<CasedLine> =
    touching.flatMap { track ->
        val argb = mapActivityArgb(track.activity, dark)
        track.lines.map { CasedLine(it, argb).muted(mutedKeep(dark), landArgb(dark)) }
    }

private fun tripLine(path: List<Coordinate>, arcs: Boolean, argb: Int) =
    CasedLine(path, intArrayOf(argb), BooleanArray(path.size), unmeasured = !TrackOrigin.MANUAL.measuresMotion, arcs)

private fun touchingEndCollection(
    touching: List<TouchingTrack>,
    dark: Boolean,
    continuing: List<Coordinate>,
    endArgb: Int,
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

private fun circleReaches(places: List<OverviewPlace>): List<LatLng> = circleCorners(places).map(Coordinate::toLatLng)

/** The corners of the squares around [places]' circles, for a map to frame them whole. */
private fun circleCorners(places: List<OverviewPlace>): List<Coordinate> =
    places.flatMap { place -> place.radiusM?.let { squareCorners(place.marker.location, it) }.orEmpty() }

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
    stay: StayOverlay,
    places: List<OverviewPlace>,
    /** Re-fits the camera when this differs from the value last applied. */
    frameKey: Any,
    obscured: () -> MapInsets,
    modifier: Modifier = Modifier,
    topStart: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val ends = stay.ends
    val highlightKey = stay.highlighted?.key
    val others = remember(places, highlightKey) { places.filter { it.key != highlightKey } }
    val framedPlaces = stayFramedPlaces(places, highlightKey)
    MapLibreStyledMap(
        modifier = modifier,
        obscured = obscured,
        frame = { map -> stayMapFrame(map, ends, framedPlaces, force = true) },
        frameKey = frameKey,
        keepInView = { map -> stayMapFrame(map, ends, framedPlaces, force = false)?.let(map::moveCamera) },
        keepInViewKey = ends,
        topStart = topStart,
        onStyleLoaded = { ctx, style, dark ->
            addOverviewCircles(style, dark, minZoom = 0f)
            addStayLayers(ctx, style)
            // The place pins are added last so they draw over the tracks and endpoints.
            addOverviewLayers(ctx, style, dark, highlights = true)
        },
        styled = {
            OverviewCirclesFeed(others)
            OverviewPlacesFeed(places, highlightKey)
            StayFeeds(stay)
        },
    )
}

/**
 * What a stay draws over a map beside its places: its [highlighted] place's circle, the place highlighted as the stay's
 * and framed alone, the [touching] tracks that arrive and leave, its [arrival] and [departure] marked as a trip's ends
 * ([trackEndMarks]), and the [endpoints], drawn as dots, and [statedEndpoints], as rings, near its place; neither is
 * framed.
 */
internal class StayOverlay(
    val arrival: Coordinate?,
    val departure: Coordinate?,
    val highlighted: OverviewPlace?,
    val touching: StayTouching,
    val endpoints: List<EndpointFix>,
    val statedEndpoints: List<EndpointFix>,
) {
    val ends: List<Coordinate> = listOfNotNull(arrival, departure)
}

/** Where a track [ended] and where one [started], each with its icon as a trip's own ends are drawn. */
internal fun trackEndMarks(ended: Coordinate?, started: Coordinate?): List<Pair<Coordinate, String>> = listOfNotNull(
    ended?.let { it to endpointIcon(isStart = false) },
    started?.let { it to endpointIcon(isStart = true) },
)

/** The layer [TrackEndFeed] fills, over the touching tracks' end dots where a map has them. */
private fun addTrackEndLayer(style: Style) {
    style.addSource(GeoJsonSource(TRACK_END_SOURCE))
    style.addLayer(markerSymbolLayer(TRACK_END_LAYER, TRACK_END_SOURCE))
}

@Composable
private fun StyledMap.TrackEndFeed(marks: List<Pair<Coordinate, String>>) {
    SourceFeed(TRACK_END_SOURCE, marks) {
        FeatureCollection.fromFeatures(marks.map { (at, icon) -> endpointFeature(at, icon) })
    }
}

/** The [tracks] that arrive at a stay and leave it, faded along the way from it by [fade]. */
internal class StayTouching(val tracks: List<TouchingTrack>, val fade: TravelFade?)

/** The layers [StayFeeds] fills, added over a map's lines and under its place pins. */
internal fun addStayLayers(ctx: Context, style: Style) {
    style.addSource(GeoJsonSource(STAY_HIGHLIGHT_SOURCE))
    addCaptureCircleLayers(style, STAY_HIGHLIGHT_SOURCE, STAY_HIGHLIGHT_FILL, STAY_HIGHLIGHT_LINE)
    addCasedLines(style, ARRIVING_LINES)
    addCasedLines(style, LEAVING_LINES)
    style.addSource(GeoJsonSource(STAY_ENDPOINT_SOURCE))
    addEndpointDotImages(ctx, style)
    style.addLayer(markerSymbolLayer(STAY_ENDPOINT_LAYER, STAY_ENDPOINT_SOURCE))
    addStatedRingImages(ctx, style)
    addTrackEndLayer(style)
}

/** Null draws no stay. */
@Composable
internal fun StyledMap.StayFeeds(stay: StayOverlay?) {
    val highlighted = listOfNotNull(stay?.highlighted)
    val endpoints = stay?.endpoints.orEmpty()
    val stated = stay?.statedEndpoints.orEmpty()
    val touching = stay?.touching?.tracks.orEmpty()
    val away = stay?.touching?.fade
    SourceFeed(STAY_HIGHLIGHT_SOURCE, highlighted) { overviewCircles(highlighted) }
    BackgroundSourceFeed(STAY_ENDPOINT_SOURCE, endpoints, stated) {
        FeatureCollection.fromFeatures(
            endpoints.map { endpointFeature(it.at, endpointIcon(it.isStart)) } +
                stated.map { endpointFeature(it.at, statedIcon(it.isStart)) },
        )
    }
    val (arriving, leaving) = touching.partition { it.precedes }
    CasedLineBuild(ARRIVING_LINES, arriving, away) { touchingLines(arriving, dark, away) }
    CasedLineBuild(LEAVING_LINES, leaving, away) { touchingLines(leaving, dark, away) }
    TrackEndFeed(trackEndMarks(stay?.arrival, stay?.departure))
}

/**
 * What a stay's map frames: its [ends], each padded so ends a few meters apart are not framed at the map's closest
 * zoom, and the circles of [places].
 */
internal fun stayFrame(ends: List<Coordinate>, places: List<OverviewPlace>): List<Coordinate> =
    ends.flatMap { squareCorners(it, STAY_END_PAD_M) } + circleCorners(places)

/** The places a stay's map frames: the one [highlightKey] highlights as the stay's, every one with none highlighted. */
internal fun stayFramedPlaces(places: List<OverviewPlace>, highlightKey: String?): List<OverviewPlace> =
    if (highlightKey == null) places else places.filter { it.key == highlightKey }

private fun stayMapFrame(map: MapLibreMap, ends: List<Coordinate>, places: List<OverviewPlace>, force: Boolean): CameraUpdate? {
    val positions = ends.map { it.toLatLng() }
    return when {
        positions.isEmpty() -> if (force) allPlacesFrame(map, places) else null
        !force && showsWell(map, positions) -> null
        else -> frameUpdate(map, stayFrame(ends, places).map(Coordinate::toLatLng), singlePointZoom = 9.0)
    }
}
