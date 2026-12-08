package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.google.gson.JsonObject
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.GreatCircle
import io.github.valeronm.breadcrumb.domain.pin
import io.github.valeronm.breadcrumb.domain.places.PlaceClusterer
import io.github.valeronm.breadcrumb.domain.places.RoutePlaces
import io.github.valeronm.breadcrumb.domain.places.placeCategory
import io.github.valeronm.breadcrumb.domain.tracks.IgnoreReason
import io.github.valeronm.breadcrumb.domain.tracks.PathSmoother
import io.github.valeronm.breadcrumb.domain.tracks.TrackSettle
import io.github.valeronm.breadcrumb.ui.icon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * Renders a track on a Protomaps vector basemap (MapLibre GL Native), dark or light flavor per
 * [isMapDark]. The line is drawn cased, a stretch at a time ([casedStrokes]), each in its fixes' color
 * ([TrackColoring]); start/end and noisy-fix markers ride a symbol layer; the places at the path's
 * two ends are drawn as pins with their capture areas, labeled where named, and an end stated to a
 * place its circle does not reach is joined to the pin by a dashed connector; the camera fits the
 * track (a whole trip, its parts) and any connector's pin once on open — the places never move it
 * otherwise, a route being the subject and them the annotation, unless there is no fix yet to fit, as
 * on a recording waiting for its first. A new coloring of [subject] rebuilds the
 * line's sources, camera untouched, and the sources refresh as the point list grows (the live
 * "current track" preview), re-framing only when the position nears the viewport edge — user
 * pan/zoom survives otherwise.
 */
@Composable
internal fun MapLibreTrackMap(
    // The track on show, or null where a whole trip's parts are ([wholeTrip]).
    subject: SubjectTrack?,
    modifier: Modifier = Modifier,
    noisyPoints: List<TrackPoint> = emptyList(),
    activity: ActivityType? = null,
    showLegend: Boolean = false,
    /** A key to [noisyPoints]' marks, stacked over the color legend. */
    noisyLegend: @Composable () -> Unit = {},
    topStart: (@Composable ColumnScope.() -> Unit)? = null,
    // Stops the recording ran on through at either edge, as stored: one point run per edge,
    // drawn grayed off the end of the track line.
    overruns: List<TrackSettle.Overrun> = emptyList(),
    // The places at the path's two ends (see RoutePlaces) — a pin over the capture area that claimed
    // that end, labeled where the place is named. One entry where a round trip began and ended in the
    // same place.
    endPlaces: List<Place> = emptyList(),
    // A dashed connector from an end to the pin of a place it is stated to but lies outside of.
    endLinks: List<RoutePlaces.Link> = emptyList(),
    smoothed: Boolean,
    // Live preview: the last point is the current position — a droplet rotated to the movement
    // bearing instead of the finished-track end dot.
    directionalEnd: Boolean = false,
    keepEnd: KeepEnd = KeepEnd.NEVER,
    otherParts: List<TripPart> = emptyList(),
    // Draws [otherParts] as the trip itself: cased like the track, framed and marked at its ends,
    // rather than plain and dimmed beneath [points].
    wholeTrip: Boolean = false,
    obscured: () -> MapInsets = { MapInsets.NONE },
    frameKey: Any? = null,
    // How much of the bottom a sheet covers at the stop it rests at or is headed for: the frame fits above it, and again
    // when it changes unless the user has moved the map. Null frames above whatever covers the map at the time.
    coveredPx: Int? = null,
) {
    val points = subject?.points.orEmpty()
    val mapDark = isMapDark()
    // The whole trip's parts are its subject: framed, cased and marked like a track. On a part's page
    // they are context, plain and dimmed beneath [points], so the part on show reads first.
    val subjectParts = if (wholeTrip) otherParts else emptyList()
    val contextParts = if (wholeTrip) emptyList() else otherParts
    val partArgb = mapActivityArgb(activity, mapDark)
    val frameWhole = { map: MapLibreMap ->
        val track = framePositions(points, noisyPoints, subject?.path?.greatCircleLegs == true, endLinks)
        val shown = covered(map, coveredPx?.let { obscured().copy(bottom = it) })
        val positions = partPositions(subjectParts, activity) + track
        frameUpdate(map, positions.ifEmpty { endPlaces.map { LatLng(it.lat, it.lon) } }, singlePointZoom = 15.0, shown = shown)
    }

    MapLibreStyledMap(
        modifier = modifier,
        legend = if (showLegend && subject != null) {
            {
                noisyLegend()
                SubjectTrackLegend(subject)
            }
        } else {
            null
        },
        topStart = topStart,
        obscured = obscured,
        // The live preview frames itself as the recording grows, and has no frame to return to.
        frame = frameWhole.takeUnless { directionalEnd },
        openAt = if (directionalEnd) { map -> frameWhole(map)?.let(map::moveCamera) } else null,
        // A track still loading fits once its points arrive.
        frameKey = (if (wholeTrip) otherParts.isEmpty() else points.isEmpty()) to frameKey,
        frameArea = coveredPx,
        frameCovers = remember(points, noisyPoints, endLinks, subjectParts) { listOf(points, noisyPoints, endLinks, subjectParts) },
        // Live preview: hold the camera (so a pan/zoom survives and the map isn't re-rendered every fix);
        // re-fit only when the current position stops showing well.
        keepInView = { map -> if (keepEnd == KeepEnd.ALWAYS || !cameraMoved(map)) followLive(map, points) },
        keepInViewKey = points.lastOrNull()?.takeIf { keepEnd != KeepEnd.NEVER },
        overMap = { map -> if (subject != null) SubjectTrackMarker(map, subject) },
        onStyleLoaded = { ctx, style, dark ->
            // The end places are one input drawn at two depths — their areas under the line, their
            // pins over it so it can't cover them.
            addEndPlaceAreas(style, dark)
            style.addSource(GeoJsonSource(END_LINK_SOURCE))
            addConnectorLayer(style, dark, END_LINK_LAYER, END_LINK_SOURCE)
            addCasedLines(style, PART_LINES)
            addSubjectStops(style)
            addCasedLines(style, TRACK_LINE)
            addEdgeStayLayer(style, dark) // over the line, off its ends
            addMarkers(ctx, style)
            // Over the recorder's own markers: at an end the two land within a capture radius of
            // each other, and the place states where the journey went.
            addEndPlacePins(style, dark)
        },
        styled = {
            // A pin and the area it sits in are one place, so both change together.
            LaunchedEffect(endPlaces) {
                addEndPlacePinImages(view.context, style, endPlaces)
                style.getSourceAs<GeoJsonSource>(END_PLACE_AREA_SOURCE)?.setGeoJson(captureAreaCollection(PlaceClusterer.seedsOf(endPlaces)))
                style.getSourceAs<GeoJsonSource>(END_PLACE_SOURCE)?.setGeoJson(endPlaceCollection(endPlaces))
            }
            SourceFeed(END_LINK_SOURCE, endLinks) { endLinkCollection(endLinks) }
            CasedLineBuild(PART_LINES, contextParts, partArgb, activity, smoothed) {
                partLines(contextParts, partArgb, activity, smoothed).map { it.muted(mutedKeep(dark), landArgb(dark)) }
            }
            SubjectStopsFeed(subject)
            val colors = subjectTrackColors(subject)
            CasedLineBuild(TRACK_LINE, subject?.points, colors, subject?.path, subjectParts, partArgb, activity, smoothed) {
                partLines(subjectParts, partArgb, activity, smoothed) + listOfNotNull(subject?.casedLine(colors))
            }
            SourceFeed(EDGE_STAY_SOURCE, overruns) { edgeStayFeature(overruns) }
            SourceFeed(MARKER_SOURCE, if (wholeTrip) otherParts else points, noisyPoints, directionalEnd) {
                markerCollection(if (wholeTrip) tripEnds(otherParts.map { it.points }) else points, noisyPoints, directionalEnd)
            }
        },
    )
}

/** When a track still recording is framed again, as its newest fix stops showing well. */
internal enum class KeepEnd {
    NEVER,

    /** Unless the map was moved since it was last fitted. */
    UNLESS_MOVED,
    ALWAYS,
}

private fun followLive(map: MapLibreMap, points: List<TrackPoint>) {
    val last = points.lastOrNull() ?: return
    if (showsWell(map, listOf(LatLng(last.latitude, last.longitude)))) return
    // Headroom so the position lands inside showsWell's margin, not straight back on its edge (which would
    // re-frame again on the next fix while moving outward). 1.2 keeps each zoom step small; the fit padding
    // provides the rest of the slack.
    frameUpdate(map, points.map { LatLng(it.latitude, it.longitude) }, singlePointZoom = 15.0, headroom = 1.2)?.let(map::moveCamera)
}

/** A part's good fixes, and whether its writer implied their motion. */
internal class TripPart(val points: List<TrackPoint>, val unmeasured: Boolean)

/** The first and last of [fixes], each part's good fixes oldest part first, passing over parts with none. */
internal fun tripEnds(fixes: List<List<TrackPoint>>): List<TrackPoint> =
    listOfNotNull(fixes.firstNotNullOfOrNull { it.firstOrNull() }, fixes.lastOrNull { it.isNotEmpty() }?.last())

private fun TripPart.drawsArc(activity: ActivityType?): Boolean = GreatCircle.drawsPath(points.size, activity)

private fun partPositions(parts: List<TripPart>, activity: ActivityType?): List<LatLng> =
    parts.flatMap { framePositions(it.points, emptyList(), it.drawsArc(activity), emptyList()) }

internal fun partLines(parts: List<TripPart>, argb: Int, activity: ActivityType?, smoothed: Boolean): List<CasedLine> =
    parts.map {
        CasedLine(it.points, PathSmoother.lonLat(it.points, activity, it.unmeasured, smoothed), intArrayOf(argb), it.unmeasured, it.drawsArc(activity))
    }

private const val TRACK_LINE = "track"
private const val MARKER_SOURCE = "marker-src"
private const val MARKER_LAYER = "marker-layer"
private const val IMG_START = "marker-start"
private const val IMG_END = "marker-end"
private const val IMG_POINTER = "marker-pointer"
private const val IMG_NOISY = "marker-noisy"
private const val IMG_NOISY_JUMP = "marker-noisy-jump"
private const val IMG_NOISY_GNSS = "marker-noisy-gnss"

private const val STOP_SOURCE = "stop-src"
private const val STOP_FILL = "stop-fill"
private const val STOP_LINE = "stop-line"

private const val EDGE_STAY_SOURCE = "edge-stay-src"
private const val EDGE_STAY_LAYER = "edge-stay-layer"

private const val END_PLACE_AREA_SOURCE = "end-place-area-src"
private const val END_PLACE_AREA_FILL = "end-place-area-fill"
private const val END_PLACE_AREA_LINE = "end-place-area-line"
private const val END_PLACE_SOURCE = "end-place-src"
private const val END_PLACE_LAYER = "end-place-layer"
private const val END_LINK_SOURCE = "end-link-src"
private const val END_LINK_LAYER = "end-link-layer"
private const val PART_LINES = "part-lines"

/**
 * The stretch at each track edge the recorder ran on through — fixes already off the path, each run
 * drawn from the good fix it hangs off so the gray meets the colored line. Its own dim color rather
 * than dimming the track underneath: the fixes left the track line, so there is nothing to recolor.
 */
private fun edgeStayFeature(overruns: List<TrackSettle.Overrun>): FeatureCollection =
    FeatureCollection.fromFeatures(overruns.mapNotNull { lineFeature(it.points) })

private fun addEdgeStayLayer(style: Style, dark: Boolean) {
    style.addSource(GeoJsonSource(EDGE_STAY_SOURCE))
    style.addLayer(
        LineLayer(EDGE_STAY_LAYER, EDGE_STAY_SOURCE).withProperties(
            // Wider than the 3f track line so no colored fringe survives along the edges.
            PropertyFactory.lineWidth(4f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(offPathArgb(dark)),
        ),
    )
}

/** The layers of a [SubjectTrack]'s detected stops, empty until [SubjectStopsFeed] fills them. */
internal fun addSubjectStops(style: Style) {
    style.addSource(GeoJsonSource(STOP_SOURCE))
    addDebugCircleLayers(style, STOP_SOURCE, STOP_FILL, STOP_LINE)
}

private fun addEndPlaceAreas(style: Style, dark: Boolean) {
    style.addSource(GeoJsonSource(END_PLACE_AREA_SOURCE))
    addContextCircleLayers(style, dark, END_PLACE_AREA_SOURCE, END_PLACE_AREA_FILL, END_PLACE_AREA_LINE)
}

/**
 * A pin per end place, at full size with its glyph and its name — no zoom gating and no receding.
 * Where a journey began and ended is what a reader wants first from a track, so these are read at
 * every zoom the map can open at; the two markers that *are* the recorder's own give way both ways,
 * drawn as dots and drawn underneath (see [addMarkers]).
 */
private fun endPlaceCollection(places: List<Place>): FeatureCollection =
    FeatureCollection.fromFeatures(
        places.map { place ->
            endpointFeature(
                place.pin,
                placePinImage(place.placeCategory, withGlyph = true),
                place.label,
            )
        },
    )

private fun endLinkCollection(links: List<RoutePlaces.Link>): FeatureCollection =
    FeatureCollection.fromFeatures(
        links.map { Feature.fromGeometry(LineString.fromLngLats(listOf(it.from.toPoint(), it.to.toPoint()))) },
    )

private fun addEndPlacePins(style: Style, dark: Boolean) {
    style.addSource(GeoJsonSource(END_PLACE_SOURCE))
    style.addLayer(labeledSymbolLayer(dark, END_PLACE_LAYER, END_PLACE_SOURCE))
}

/**
 * Just the pins these places name, rather than the catalogue: a track has two ends, so a map that
 * registered every category would pack sixteen bitmaps into its sprite atlas — a megabyte of JNI copy
 * per track opened — to draw at most two of them. Cheap enough to redo whenever the ends change,
 * `addImage` overwriting by id, so nothing has to remember whether it ran.
 */
private fun addEndPlacePinImages(ctx: Context, style: Style, places: List<Place>) {
    for (place in places) {
        val category = place.placeCategory
        style.addImage(placePinImage(category, withGlyph = true), glyphedPinBitmap(ctx, category))
    }
}

/**
 * What the once-per-map fit frames: the track line's positions — the drawn ones, so a great-circle
 * leg's poleward bow stays in frame — or, when there's no drawable line, whatever markers there
 * are (noisy fixes included), so a bad-points-only track doesn't open on a world view. [links]' pins
 * are framed too: one can lie far off the path.
 */
private fun framePositions(
    points: List<TrackPoint>,
    noisyPoints: List<TrackPoint>,
    greatCircleLegs: Boolean,
    links: List<RoutePlaces.Link>,
): List<LatLng> {
    val path = if (points.size >= 2) {
        linePositions(points, greatCircleLegs).map { LatLng(it.latitude(), it.longitude()) }
    } else {
        (points + noisyPoints).map { LatLng(it.latitude, it.longitude) }
    }
    return path + links.map { LatLng(it.to.lat, it.to.lon) }
}

/**
 * The positions a run of fixes is drawn through: the fixes themselves, or with [greatCircleLegs]
 * each leg densified along its great circle ([greatCirclePositions]).
 */
private fun linePositions(points: List<TrackPoint>, greatCircleLegs: Boolean): List<Point> {
    if (!greatCircleLegs || points.size < 2) {
        return points.map { Point.fromLngLat(it.longitude, it.latitude) }
    }
    return greatCirclePositions(points.map { Coordinate(it.latitude, it.longitude) }).map { it.toPoint() }
}

/** The points as one polyline, or null below the two positions a GeoJSON LineString needs. */
private fun lineFeature(points: List<TrackPoint>): Feature? =
    if (points.size < 2) null else Feature.fromGeometry(LineString.fromLngLats(linePositions(points, greatCircleLegs = false)))

// Excluded-point markers are color-coded by why the point was excluded; points recorded before reasons
// were tracked (null) fall back to the generic accuracy color.
private fun noisyIcon(p: TrackPoint): String = when (IgnoreReason.fromCode(p.ignoreReason)) {
    IgnoreReason.JUMP -> IMG_NOISY_JUMP
    IgnoreReason.NO_GNSS -> IMG_NOISY_GNSS
    IgnoreReason.ACCURACY, IgnoreReason.EDGE_STAY, IgnoreReason.STATIONARY, null -> IMG_NOISY
}

/** GPS only reports a bearing while moving, so at a standstill the newest fixes carry none: the
 *  last *known* one keeps the pointer from flickering into a dot at stops. */
internal fun lastCourse(points: List<TrackPoint>): Float? = points.lastOrNull { it.bearing != null }?.bearing

private fun markerCollection(
    points: List<TrackPoint>,
    noisyPoints: List<TrackPoint>,
    directionalEnd: Boolean,
): FeatureCollection {
    val features = ArrayList<Feature>()
    noisyPoints.forEach { features.add(markerFeature(it, noisyIcon(it))) }
    points.firstOrNull()?.let { features.add(markerFeature(it, IMG_START)) }
    points.lastOrNull()?.let { last ->
        val bearing = if (directionalEnd) lastCourse(points) else null
        if (bearing != null) {
            features.add(markerFeature(last, IMG_POINTER, bearing))
        } else {
            features.add(markerFeature(last, IMG_END))
        }
    }
    return FeatureCollection.fromFeatures(features)
}

private fun addMarkers(ctx: Context, style: Style) {
    // Endpoint-dot sized and weighted, not pin-sized, and this layer sits under the end pins: the
    // *place* at each end is what the map says first, and these mark the fix — where recording began
    // and stopped inside it, which is a detail of the recording rather than of the journey. They keep
    // their green and red: the pair reads as start-and-end, which the blue cluster dot they now match
    // in size and weight does not say.
    style.addImage(IMG_START, shadowedBitmap(ctx, R.drawable.ic_marker_start, MarkerShadow.EVIDENCE_TURNING))
    style.addImage(IMG_END, shadowedBitmap(ctx, R.drawable.ic_marker_end, MarkerShadow.EVIDENCE_TURNING))
    style.addImage(IMG_POINTER, shadowedBitmap(ctx, R.drawable.ic_marker_pointer, MarkerShadow.SUBJECT_TURNING))
    style.addImage(IMG_NOISY, shadowedBitmap(ctx, R.drawable.ic_marker_noisy, MarkerShadow.EVIDENCE_TURNING))
    style.addImage(IMG_NOISY_JUMP, shadowedBitmap(ctx, R.drawable.ic_marker_noisy_jump, MarkerShadow.EVIDENCE_TURNING))
    style.addImage(IMG_NOISY_GNSS, shadowedBitmap(ctx, R.drawable.ic_marker_noisy_gnss, MarkerShadow.EVIDENCE_TURNING))
    style.addSource(GeoJsonSource(MARKER_SOURCE))
    style.addLayer(iconSymbolLayer(MARKER_LAYER, MARKER_SOURCE))
}

/**
 * One track as a map draws its subject: its fixes cased in [coloring], the detected [stops] circled, and the fix
 * [selectedIndex] picks marked.
 */
internal class SubjectTrack(
    val points: List<TrackPoint>,
    // Any shade: it is re-shaded for the map ([TrackColoring.inShade]).
    val coloring: TrackColoring,
    val path: TrackPath,
    val stops: List<DebugStop>,
    // An index into [points], read only while drawing, so a new selection redraws the marker without
    // recomposing the map. Null where no fix is ever picked.
    val selectedIndex: (() -> Int?)?,
)

/** Where the line of a track's [points] passes each of them, and how it is stroked. */
internal class TrackPath(points: List<TrackPoint>, activity: ActivityType?, val dashed: Boolean, smoothed: Boolean) {
    val greatCircleLegs: Boolean = GreatCircle.drawsPath(points.size, activity)

    // A pass over the whole track, so only ever forced off the main thread.
    val lonLat: Lazy<DoubleArray> = lazy { PathSmoother.lonLat(points, activity, dashed, smoothed) }
}

@Composable
internal fun StyledMap.SubjectStopsFeed(track: SubjectTrack?) {
    val stops = track?.stops.orEmpty()
    SourceFeed(STOP_SOURCE, stops) { circleCollection(stops.map { it.circle }) }
}

/** [track]'s colors in the map's shade. */
@Composable
internal fun StyledMap.subjectTrackColors(track: SubjectTrack?): IntArray? = remember(track?.coloring, dark) { track?.coloring?.inShade(dark)?.colors }

/** Null without [colors]. Smooths the whole track, so it is called on a line build's thread. */
internal fun SubjectTrack.casedLine(colors: IntArray?): CasedLine? =
    colors?.let { CasedLine(points, path.lonLat.value, it, path.dashed, path.greatCircleLegs) }

@Composable
internal fun SubjectTrackLegend(track: SubjectTrack) {
    val dark = isMapDark()
    TrackLegend(remember(track.coloring, dark) { track.coloring.inShade(dark).legend })
}

@Composable
internal fun SubjectTrackMarker(map: MapLibreMap, track: SubjectTrack) {
    if (track.selectedIndex != null) SelectionMarker(map, track.points, track.path.lonLat, track.selectedIndex)
}

// Not a map source: any change to one makes MapLibre redraw every layer, and the selection moves per
// touch event.
@Composable
private fun SelectionMarker(
    map: MapLibreMap,
    points: List<TrackPoint>,
    drawn: Lazy<DoubleArray>,
    selection: () -> Int?,
) {
    val context = LocalContext.current
    val pointer = remember(context) {
        shadowedBitmap(context, R.drawable.ic_marker_pointer, MarkerShadow.SUBJECT_TURNING).asImageBitmap()
    }
    val dot = remember(context) {
        shadowedBitmap(context, R.drawable.ic_marker_selected, MarkerShadow.SUBJECT_TURNING).asImageBitmap()
    }
    // The marker sits on the recorded fix until the track's smoothed positions are built.
    val smoothedReady by produceState(false, drawn) {
        withContext(Dispatchers.Default) { drawn.value }
        value = true
    }
    // Read only in the draw phase, so a camera move redraws the marker without recomposing it.
    val cameraMoves = remember(map) { mutableIntStateOf(0) }
    DisposableEffect(map) {
        val listener = MapLibreMap.OnCameraMoveListener { cameraMoves.intValue++ }
        map.addOnCameraMoveListener(listener)
        onDispose { map.removeOnCameraMoveListener(listener) }
    }
    // Without a layer of its own, every redraw would re-record the map's controls with the marker.
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        cameraMoves.intValue
        val index = selection()?.takeIf { it in points.indices } ?: return@Canvas
        val point = points[index]
        val at = map.projection.toScreenLocation(
            if (smoothedReady) drawn.value.let { LatLng(it[2 * index + 1], it[2 * index]) } else LatLng(point.latitude, point.longitude),
        )
        val center = Offset(at.x, at.y)
        val bearing = point.bearing
        if (bearing == null) {
            drawImage(dot, center - Offset(dot.width / 2f, dot.height / 2f))
        } else {
            // The bearing is from north, and the map turns north by the camera's bearing.
            rotate(bearing - map.cameraPosition.bearing.toFloat(), pivot = center) {
                drawImage(pointer, center - Offset(pointer.width / 2f, pointer.height / 2f))
            }
        }
    }
}

private fun markerFeature(p: TrackPoint, icon: String, bearing: Float = 0f): Feature =
    Feature.fromGeometry(
        Point.fromLngLat(p.longitude, p.latitude),
        JsonObject().apply {
            addProperty(ICON_KEY, icon)
            addProperty(BEARING_KEY, bearing)
        },
    )
