package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import android.graphics.Color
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
private const val GAP_ROAD_LINE = "gap-road-line"
private const val GAP_ROAD_DIRECTION_SOURCE = "gap-road-direction-src"
private const val GAP_ROAD_DIRECTION_LAYER = "gap-road-direction-layer"
private const val GAP_ROAD_MARKER_SOURCE = "gap-road-marker-src"
private const val GAP_ROAD_MARKER_LAYER = "gap-road-marker-layer"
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
        frame = { map -> tripMapFrame(map, trip, places, force = true, bearing = NORTH) },
        frameKey = frameKey,
        // Following an edited end keeps the turn the user gave the map.
        keepInView = { map -> tripMapFrame(map, trip, places, force = false, bearing = map.cameraPosition.bearing.toFloat())?.let(map::moveCamera) },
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
            addDirectionLayer(ctx, style, TRIP_DIRECTION_LAYER, TRIP_DIRECTION_SOURCE)
            // Over the trip's line, which would otherwise cover the point where it joins a track.
            addTouchingEndLayer(style)
            addEndpointDotImages(ctx, style)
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
            val inTripColor = continuingEnds
            SourceFeed(TOUCHING_END_SOURCE, touching, inTripColor, lineArgb) {
                touchingEndCollection(touching, dark, inTripColor, lineArgb)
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

/** Arrows along a line drawn from [source], its points running the way they face. */
private fun addDirectionLayer(ctx: Context, style: Style, id: String, source: String) {
    style.addSource(GeoJsonSource(source))
    style.addImage(TRIP_DIRECTION_IMG, drawableBitmap(ctx, R.drawable.ic_trip_direction))
    style.addLayer(
        SymbolLayer(id, source).withProperties(
            PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
            PropertyFactory.symbolSpacing(TRIP_DIRECTION_SPACING),
            PropertyFactory.iconImage(TRIP_DIRECTION_IMG),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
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
 * Fading over the radius of the frame ([stayFrame]) around one end of a stay or a gap and its [place], or around the
 * [end] with none, once a track meeting it there has gone as far.
 */
private fun endFade(end: Coordinate?, place: OverviewPlace?): TravelFade? {
    val center = place?.marker?.location ?: end ?: return null
    return frameFade(center, stayFrame(listOfNotNull(end), listOfNotNull(place)))
}

private fun frameFade(center: Coordinate, frame: List<Coordinate>): TravelFade? {
    val fromM = frame.maxOfOrNull { flatMeters(center, it) }?.takeIf { it > 0 } ?: return null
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
 *
 * A leg is drawn in one shade, so the line is cut where the shade steps ([fadeSteps]).
 */
private fun fadingAway(line: JourneyLine, argb: Int, fade: TravelFade, along: DoubleArray, dark: Boolean): CasedLine {
    val (cut, cutAlong) = if (line.greatCircle) line to along else cutAtSteps(line, along, fadeSteps(fade))
    val mutedKeep = mutedKeep(dark)
    val rgb = argb and 0xFFFFFF
    val keeps = FloatArray(cutAlong.size)
    // A fix carries its arriving leg's shade, taken mid-leg, where no step falls once the line is cut.
    val colors = IntArray(cutAlong.size) { fix ->
        val at = if (fix == 0) cutAlong[0] else (cutAlong[fix - 1] + cutAlong[fix]) / 2
        val past = (at - fade.fromM) / (fade.toM - fade.fromM)
        val color = stepped(1 - 2 * past, BLEND_STEPS)
        keeps[fix] = (mutedKeep + (1 - mutedKeep) * color).toFloat()
        (stepped(2 - 2 * past, SEE_THROUGH_STEPS) * 255).roundToInt() shl 24 or rgb
    }
    return CasedLine(cut, colors, keeps, landArgb(dark))
}

/** The distances from the stay at which [stepped]'s rounding moves a [TravelFade]'s shade to its next step. */
private fun fadeSteps(fade: TravelFade): DoubleArray {
    val span = fade.toM - fade.fromM
    // Blending, 1 - 2p crosses each half step; turning see-through, 2 - 2p does.
    val blend = (0 until BLEND_STEPS).map { k -> (1 - (k + 0.5) / BLEND_STEPS) / 2 }
    val seeThrough = (0 until SEE_THROUGH_STEPS).map { k -> (2 - (k + 0.5) / SEE_THROUGH_STEPS) / 2 }
    return (blend + seeThrough).map { fade.fromM + it * span }.sorted().toDoubleArray()
}

/** [line] with a fix added on each leg wherever it passes one of [steps] [along] the way, and how far along each lies. */
private fun cutAtSteps(line: JourneyLine, along: DoubleArray, steps: DoubleArray): Pair<JourneyLine, DoubleArray> {
    val lonLat = line.lonLat
    val cutAlong = ArrayList<Double>(along.size)
    val segments = line.stretchFixes.map { fixes ->
        val out = ArrayList<Double>(fixes.count() * 2)
        for (fix in fixes) {
            if (fix > fixes.first) {
                val a = along[fix - 1]
                val b = along[fix]
                val crossed = steps.filter { it > minOf(a, b) && it < maxOf(a, b) }
                for (d in if (b > a) crossed else crossed.asReversed()) {
                    val t = (d - a) / (b - a)
                    out += lonLat[2 * fix - 2] + t * (lonLat[2 * fix] - lonLat[2 * fix - 2])
                    out += lonLat[2 * fix - 1] + t * (lonLat[2 * fix + 1] - lonLat[2 * fix - 1])
                    cutAlong += d
                }
            }
            out += lonLat[2 * fix]
            out += lonLat[2 * fix + 1]
            cutAlong += along[fix]
        }
        out.toDoubleArray()
    }
    val cut = JourneyLine(line.trackId, line.activityType, line.greatCircle, segments, line.unmeasured, line.startedAt)
    return cut to cutAlong.toDoubleArray()
}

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
    bearing: Float,
): CameraUpdate? {
    val positions = trip.map { it.toLatLng() }
    return when {
        positions.isEmpty() -> if (force) allPlacesFrame(map, places) else null

        !force && showsWell(map, positions) -> null

        else -> {
            val framed = trip.singleOrNull()?.let { squareAround(it, LONE_END_REACH_M) } ?: positions
            frameUpdate(map, framed + circleReaches(places), singlePointZoom = 9.0, bearing = bearing)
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

/**
 * What a stay draws over a map beside its places: its [highlighted] place's circle, the place highlighted as the stay's
 * and framed alone, the [touching] tracks that arrive and leave, its [arrival] and [departure] marked as a trip's ends
 * ([trackEndMarks]), and the [endpoints], drawn as dots, and [statedEndpoints], as rings, near its place; neither is
 * framed.
 */
internal class StayOverlay(
    override val arrival: Coordinate?,
    override val departure: Coordinate?,
    val highlighted: OverviewPlace?,
    override val touching: StayTouching,
    val endpoints: List<EndpointFix>,
    val statedEndpoints: List<EndpointFix>,
) : OpenOverlay

/**
 * A stay or a gap opened over a map: the [touching] trips fading from where the one before reached it, its [arrival],
 * and where the one after left, its [departure], both marked as a trip's ends.
 */
internal sealed interface OpenOverlay {
    val arrival: Coordinate?
    val departure: Coordinate?
    val touching: StayTouching
    val ends: List<Coordinate> get() = listOfNotNull(arrival, departure)
}

/** A gap drawn over a map: the [places] at its two ends, and the [line] across it, null where an end is unknown. */
internal class GapOverlay(
    override val arrival: Coordinate?,
    override val departure: Coordinate?,
    val places: List<OverviewPlace>,
    override val touching: StayTouching,
    val line: GapLine?,
) : OpenOverlay

/**
 * The line drawn across a gap: straight between its ends, or along the road proposed, in its [activity]'s color with
 * arrows the way it goes, and a pin at each end that carries on no track, for the place [originPlace] or
 * [destinationPlace] it would reach.
 */
internal class GapLine(
    val path: List<Coordinate>,
    val activity: ActivityType?,
    val originPlace: TripPlaces.Outcome,
    val destinationPlace: TripPlaces.Outcome,
    val continuing: Set<ManualPath.End>,
)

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

/**
 * The [tracks] that arrive at a stay or a gap and leave it, each side faded along the way from the end it meets: the
 * arriving ones from [arrivedAt] and its place, the leaving ones from [leftFrom] and its.
 */
internal class StayTouching(
    val tracks: List<TouchingTrack>,
    arrivedAt: Coordinate?,
    arrivedPlace: OverviewPlace?,
    leftFrom: Coordinate?,
    leftPlace: OverviewPlace?,
) {
    val arriving: TravelFade? = endFade(arrivedAt, arrivedPlace)
    val leaving: TravelFade? = endFade(leftFrom, leftPlace)
}

/** The layers [OpenFeeds] fills, added over a map's lines and under its place pins. */
internal fun addOpenLayers(ctx: Context, style: Style, dark: Boolean) {
    style.addSource(GeoJsonSource(STAY_HIGHLIGHT_SOURCE))
    addCaptureCircleLayers(style, STAY_HIGHLIGHT_SOURCE, STAY_HIGHLIGHT_FILL, STAY_HIGHLIGHT_LINE)
    addCasedLines(style, ARRIVING_LINES)
    addCasedLines(style, LEAVING_LINES)
    addCasedLines(style, GAP_ROAD_LINE)
    addDirectionLayer(ctx, style, GAP_ROAD_DIRECTION_LAYER, GAP_ROAD_DIRECTION_SOURCE)
    addSpotPinImage(ctx, style)
    style.addSource(GeoJsonSource(GAP_ROAD_MARKER_SOURCE))
    style.addLayer(labeledSymbolLayer(dark, GAP_ROAD_MARKER_LAYER, GAP_ROAD_MARKER_SOURCE))
    style.addSource(GeoJsonSource(STAY_ENDPOINT_SOURCE))
    addEndpointDotImages(ctx, style)
    style.addLayer(markerSymbolLayer(STAY_ENDPOINT_LAYER, STAY_ENDPOINT_SOURCE))
    addStatedRingImages(ctx, style)
    addTrackEndLayer(style)
}

/** Null draws nothing opened. */
@Composable
internal fun StyledMap.OpenFeeds(opened: OpenOverlay?) {
    val stay = opened as? StayOverlay
    val highlighted = listOfNotNull(stay?.highlighted)
    val endpoints = stay?.endpoints.orEmpty()
    val stated = stay?.statedEndpoints.orEmpty()
    val touching = opened?.touching?.tracks.orEmpty()
    val arrivingFade = opened?.touching?.arriving
    val leavingFade = opened?.touching?.leaving
    SourceFeed(STAY_HIGHLIGHT_SOURCE, highlighted) { overviewCircles(highlighted) }
    BackgroundSourceFeed(STAY_ENDPOINT_SOURCE, endpoints, stated) {
        FeatureCollection.fromFeatures(
            endpoints.map { endpointFeature(it.at, endpointIcon(it.isStart)) } +
                stated.map { endpointFeature(it.at, statedIcon(it.isStart)) },
        )
    }
    val (arriving, leaving) = touching.partition { it.precedes }
    CasedLineBuild(ARRIVING_LINES, arriving, arrivingFade) { touchingLines(arriving, dark, arrivingFade) }
    CasedLineBuild(LEAVING_LINES, leaving, leavingFade) { touchingLines(leaving, dark, leavingFade) }
    RoadFeeds((opened as? GapOverlay)?.line)
    TrackEndFeed(trackEndMarks(opened?.arrival, opened?.departure))
}

@Composable
private fun StyledMap.RoadFeeds(road: GapLine?) {
    val arcs = road != null && GreatCircle.drawsPath(road.path.size, road.activity)
    val line = remember(road, arcs) { road?.let { drawnLine(it.path, arcs) } }
    CasedLineBuild(GAP_ROAD_LINE, road, arcs, dark) {
        listOfNotNull(road?.let { tripLine(it.path, arcs, mapActivityArgb(it.activity, dark)) })
    }
    SourceFeed(GAP_ROAD_DIRECTION_SOURCE, line) { lineCollection(line) }
    val originLabel = stringResource(R.string.addtrip_origin)
    val destinationLabel = stringResource(R.string.addtrip_destination)
    SourceFeed(GAP_ROAD_MARKER_SOURCE, road, originLabel, destinationLabel) {
        val pins = road?.let {
            fun pin(at: Coordinate, place: TripPlaces.Outcome, end: ManualPath.End, label: String) =
                endPin(at, place, TripPlaces.markerOf(place, end in it.continuing), label)
            listOfNotNull(
                pin(it.path.first(), it.originPlace, ManualPath.End.ORIGIN, originLabel),
                pin(it.path.last(), it.destinationPlace, ManualPath.End.DESTINATION, destinationLabel),
            )
        }
        FeatureCollection.fromFeatures(pins.orEmpty())
    }
}

/**
 * What a stay's map frames: its [ends], each padded so ends a few meters apart are not framed at the map's closest
 * zoom, and the circles of [places].
 */
internal fun stayFrame(ends: List<Coordinate>, places: List<OverviewPlace>): List<Coordinate> =
    ends.flatMap { squareCorners(it, STAY_END_PAD_M) } + circleCorners(places)

/** What a stay's map frames among its map's [places]: its ends and its own place, or every place with none highlighted. */
internal fun stayFrame(stay: StayOverlay, places: List<OverviewPlace>): List<Coordinate> =
    stayFrame(stay.ends, stayFramedPlaces(places, stay.highlighted?.key))

/** What a gap's map frames: its ends, its places, and the line across it, which a road bows outside its ends. */
internal fun gapFrame(gap: GapOverlay): List<Coordinate> = stayFrame(gap.ends, gap.places) + gap.line?.path.orEmpty()

/** The places a stay's map frames: the one [highlightKey] highlights as the stay's, every one with none highlighted. */
private fun stayFramedPlaces(places: List<OverviewPlace>, highlightKey: String?): List<OverviewPlace> =
    if (highlightKey == null) places else places.filter { it.key == highlightKey }
