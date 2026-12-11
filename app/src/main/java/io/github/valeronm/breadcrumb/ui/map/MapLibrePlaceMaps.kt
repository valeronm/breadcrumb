package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.isNamed
import io.github.valeronm.breadcrumb.domain.pin
import io.github.valeronm.breadcrumb.domain.places.EndpointFix
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceClusterer
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.places.placeCategory
import io.github.valeronm.breadcrumb.ui.mark
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection

/*
 * The two maps whose subject is a place rather than a journey: one place at the zoom its own capture
 * radius frames, and the whole field of them at once. What crosses between them is what a place
 * is ([PlaceMarker]) and what it is drawn as ([markerIcon]); the zoom range forces the rest apart.
 */

// --- One place ------------------------------------------------------------------------------

/**
 * A place as these two maps draw it: what it is called and what it is for, at a spot. Being named is
 * what makes one a *pin* — an unnamed cluster stays a dot — and the name and the category always come
 * from the same place row, which is what the [Place] constructor is for. A track's end pins are
 * always a named row and take the shorter road, straight to `placePinImage`.
 */
internal data class PlaceMarker(
    val location: Coordinate,
    val label: String? = null,
    val category: PlaceCategory? = null,
) {
    constructor(location: Coordinate, place: Place?) :
        this(location, place?.label, place?.placeCategory)
}

internal fun markerIcon(
    marker: PlaceMarker,
    withGlyph: Boolean,
    unnamed: String,
    muted: Boolean = false,
): String = if (marker.label != null) placePinImage(marker.category, withGlyph, muted) else unnamed

/**
 * What surrounds [summary], for as long as [key] names the same place. Never kept against
 * [summaries]: those take a new identity on every derivation, so a track finishing somewhere else
 * would redo the walk.
 * [key] is the caller's own identity for the place, since naming a cluster moves the key the
 * *summary* carries.
 *
 * Re-walked once when [summaries] arrive, a walk taken before the derivation lands finding nothing
 * to surround the place with.
 */
@Composable
internal fun rememberNeighborhood(
    key: String,
    summary: PlaceResolver.PlaceSummary,
    summaries: List<PlaceResolver.PlaceSummary>?,
): PlaceResolver.Neighborhood = remember(key, summaries != null) {
    PlaceResolver.neighborhood(summary, summaries.orEmpty(), AndroidDistance)
}

/**
 * Renders one place on the basemap: the cluster's capture circle (a meter-true polygon around
 * [center]) with every captured track endpoint as small dots, plus [neighbors] — gray
 * neighbor-endpoint dots and labeled named pins — so the radius can be judged against what a wider
 * circle would swallow. The camera fits the circle on open, unless [camera] carries one across, and
 * again when the radius changes; the data is a snapshot: an input change is a full refresh.
 */
@Composable
internal fun MapLibrePlaceMap(
    center: PlaceMarker,
    radiusM: Double,
    endpoints: List<EndpointFix>,
    modifier: Modifier = Modifier,
    neighbors: List<PlaceMarker> = emptyList(),
    // When set, its dots replace [endpoints] and the plain neighbor dots. Only the winnable ones are
    // decided by the radius, in a layer expression — so dragging costs one property, not a
    // re-upload; the rest are settled, a statement drawn as a ring and a measurement as a dot.
    capture: PlaceClusterer.CaptureScan? = null,
    // Named neighbors' own capture areas, drawn muted under this one. They are what stops a dot
    // joining this place, so seeing them is what makes a gray dot inside your circle make sense.
    rivalAreas: List<PlaceClusterer.Seed> = emptyList(),
    /** A long press on the map, in map coordinates — how the center is placed by hand. */
    onLongPress: (Coordinate) -> Unit,
    camera: CameraCarry? = null,
    crosshair: Boolean = false,
    topStart: (@Composable ColumnScope.() -> Unit)? = null,
    corner: @Composable () -> Unit = {},
) {
    MapLibreStyledMap(
        modifier = modifier,
        camera = camera,
        crosshair = crosshair,
        frame = { placeFrame(it, center.location, radiusM) },
        // A changed radius refits, the circle being the subject. A moved pin does not: the move was
        // aimed at a point the user was looking at, which a refit would slide out from under them.
        frameKey = radiusM,
        frameCovers = center.location,
        topStart = topStart,
        corner = corner,
        onLongClick = onLongPress,
        onStyleLoaded = { ctx, style, dark -> addPlaceLayers(ctx, style, dark) },
        styled = {
            SourceFeed(PLACE_RIVAL_SOURCE, rivalAreas) { captureAreaCollection(rivalAreas) }
            SourceFeed(PLACE_CIRCLE_SOURCE, center.location, radiusM) {
                FeatureCollection.fromFeature(circleFeature(center.location, radiusM))
            }
            // The dots do not move with the radius; which side of it they fall on does.
            LaunchedEffect(radiusM) { style.getLayer(PLACE_MARKER_LAYER)?.setProperties(markerIconProperty(radiusM)) }
            // Keyed on the whole marker, not its location: the source names an image per category, so naming
            // or tagging the place rebuilds it.
            SourceFeed(PLACE_MARKER_SOURCE, endpoints, neighbors, capture, center) {
                placeMarkerCollection(endpoints, neighbors, capture, center)
            }
        },
    )
}

private const val PLACE_RIVAL_SOURCE = "place-rival-src"
private const val PLACE_RIVAL_FILL = "place-rival-fill"
private const val PLACE_RIVAL_LINE = "place-rival-line"

private const val PLACE_CIRCLE_SOURCE = "place-circle-src"
private const val PLACE_CIRCLE_FILL = "place-circle-fill"
private const val PLACE_CIRCLE_LINE = "place-circle-line"

private const val PLACE_MARKER_SOURCE = "place-marker-src"
private const val PLACE_MARKER_LAYER = "place-marker-layer"
private const val IMG_NEIGHBOR = "marker-neighbor"
private const val IMG_ASSIGNED_START = "marker-assigned-start"
private const val IMG_ASSIGNED_END = "marker-assigned-end"
private const val IMG_ASSIGNED_NEIGHBOR = "marker-assigned-neighbor"

private const val IMG_ENDPOINT_START = "marker-endpoint-start"
private const val IMG_ENDPOINT_END = "marker-endpoint-end"

/** An endpoint's dot: green where a track started, red where one ended, as a trip's own ends are drawn. */
internal fun endpointIcon(isStart: Boolean): String = if (isStart) IMG_ENDPOINT_START else IMG_ENDPOINT_END

/** An endpoint stated to the place: [endpointIcon]'s color, as a ring. */
internal fun statedIcon(isStart: Boolean): String = if (isStart) IMG_ASSIGNED_START else IMG_ASSIGNED_END

internal fun addEndpointDotImages(ctx: Context, style: Style) {
    style.addImage(IMG_ENDPOINT_START, shadowedBitmap(ctx, R.drawable.ic_marker_start, MarkerShadow.EVIDENCE))
    style.addImage(IMG_ENDPOINT_END, shadowedBitmap(ctx, R.drawable.ic_marker_end, MarkerShadow.EVIDENCE))
}

internal fun addUnnamedDotImages(ctx: Context, style: Style) {
    style.addImage(IMG_UNNAMED, shadowedBitmap(ctx, R.drawable.ic_marker_unnamed, MarkerShadow.EVIDENCE))
    style.addImage(IMG_UNNAMED_BRIEF, shadowedBitmap(ctx, R.drawable.ic_marker_unnamed_brief, MarkerShadow.EVIDENCE))
    style.addImage(IMG_UNNAMED_IMPORTED, shadowedBitmap(ctx, R.drawable.ic_marker_unnamed_imported, MarkerShadow.EVIDENCE))
}

internal fun addStatedRingImages(ctx: Context, style: Style) {
    style.addImage(IMG_ASSIGNED_START, shadowedBitmap(ctx, R.drawable.ic_marker_assigned_start, MarkerShadow.EVIDENCE))
    style.addImage(IMG_ASSIGNED_END, shadowedBitmap(ctx, R.drawable.ic_marker_assigned_end, MarkerShadow.EVIDENCE))
}

private fun addPlaceLayers(ctx: Context, style: Style, dark: Boolean) {
    // Rivals first, so this place's own circle reads on top of them where they overlap.
    style.addSource(GeoJsonSource(PLACE_RIVAL_SOURCE))
    addContextCircleLayers(style, dark, PLACE_RIVAL_SOURCE, PLACE_RIVAL_FILL, PLACE_RIVAL_LINE)
    style.addSource(GeoJsonSource(PLACE_CIRCLE_SOURCE))
    addCaptureCircleLayers(style, PLACE_CIRCLE_SOURCE, PLACE_CIRCLE_FILL, PLACE_CIRCLE_LINE)
    addEndpointDotImages(ctx, style)
    style.addImage(IMG_NEIGHBOR, shadowedBitmap(ctx, R.drawable.ic_marker_neighbor, MarkerShadow.EVIDENCE))
    addStatedRingImages(ctx, style)
    style.addImage(
        IMG_ASSIGNED_NEIGHBOR,
        shadowedBitmap(ctx, R.drawable.ic_marker_assigned_neighbor, MarkerShadow.EVIDENCE),
    )
    // This map holds one place at the zoom its own radius frames, so its pins are never the
    // small form: full size, glyphed, and no disc variant to carry.
    addPlacePinImages(ctx, style, PinSet.PlacesAndNeighbors)
    style.addSource(GeoJsonSource(PLACE_MARKER_SOURCE))
    style.addLayer(labeledSymbolLayer(dark, PLACE_MARKER_LAYER, PLACE_MARKER_SOURCE))
}

/**
 * Neighbor context first (visually underneath), then the place's own endpoint dots, then the
 * pin marker last so it draws on top.
 */
private fun placeMarkerCollection(
    endpoints: List<EndpointFix>,
    neighbors: List<PlaceMarker>,
    capture: PlaceClusterer.CaptureScan?,
    center: PlaceMarker,
): FeatureCollection {
    val features = ArrayList<Feature>(neighbors.size + endpoints.size + 1)
    // Named neighbors are pins in both modes; their plain dots are only drawn when the
    // capture form isn't, because there they are already among the candidates.
    neighbors.forEach { n ->
        if (capture != null && n.label == null) return@forEach
        features.add(neighborFeature(n))
    }
    if (capture != null) {
        capture.winnable.forEach { features.add(endpointFeature(it.end.at, endpointIcon(it.end.isStart), distanceM = it.distanceM)) }
        capture.conceded.forEach { features.add(endpointFeature(it.at, IMG_NEIGHBOR)) }
        capture.held.forEach { features.add(endpointFeature(it.end.at, statedIcon(it.end.isStart))) }
        capture.heldElsewhere.forEach { features.add(endpointFeature(it.at, IMG_ASSIGNED_NEIGHBOR)) }
    } else {
        endpoints.forEach { features.add(endpointFeature(it.at, endpointIcon(it.isStart))) }
    }
    // A pin whether or not the row exists yet — this map shows what saving would produce, and saving
    // produces a pin. Said through the rule's own `unnamed` seam rather than around it: an untagged
    // pin is simply the fallback *this* surface gives, where a dot would be the same marker as the
    // endpoints it sits among in another hue, and these are told apart by size and shape first.
    // Carries no label: its name is the screen's title, not something to repeat on it.
    val centerIcon = markerIcon(center, withGlyph = true, unnamed = placePinImage(null, withGlyph = true))
    features.add(endpointFeature(center.location, centerIcon))
    return FeatureCollection.fromFeatures(features)
}

/**
 * A neighbouring place, receding on both counts a raster symbol can: a desaturated bitmap and less
 * ink. One function because the two are one decision — set on the feature but not the image (or the
 * reverse) and the pin half-recedes, with nothing to catch it.
 */
private fun neighborFeature(n: PlaceMarker): Feature = endpointFeature(
    n.location,
    markerIcon(n, withGlyph = true, unnamed = IMG_NEIGHBOR, muted = true),
    n.label,
    muted = true,
)

/**
 * The marker layer's icon property: only features carrying a distance (the scan's winnable dots)
 * resolve against the radius, keeping their written icon inside it and taking a neighbor's dot
 * outside; the rest keep their written icon. Keyed on the property being
 * *present*, not a sentinel icon name — that shares the image ids' value space (an image id "auto"
 * would break it). A radius change costs only this rebuild; correct with or without a scan, so
 * installed unconditionally.
 */
private fun markerIconProperty(radiusM: Double) = PropertyFactory.iconImage(
    Expression.switchCase(
        Expression.has(DISTANCE_KEY),
        Expression.switchCase(
            Expression.lte(Expression.get(DISTANCE_KEY), Expression.literal(radiusM)),
            Expression.get(ICON_KEY),
            Expression.literal(IMG_NEIGHBOR),
        ),
        Expression.get(ICON_KEY),
    ),
)

internal enum class MergeRole { KEEPER, MERGING, LEFT }

/** [label] is null for an unnamed row. */
internal class MergeMapPlace(val place: Place, val label: String?, val role: MergeRole)

/**
 * The places a merge is chosen among, each circle drawn by the role it would play. The camera fits
 * every circle once on open.
 */
@Composable
internal fun MapLibreMergeMap(
    places: List<MergeMapPlace>,
    openedId: Long,
    onTapPlace: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    MapLibreStyledMap(
        modifier = modifier,
        frame = { mergeFrame(it, places) },
        onClick = { _, at ->
            val point = at.toCoordinate()
            val hit = places
                .map { it.place to AndroidDistance.meters(point.lat, point.lon, it.place.lat, it.place.lon) }
                .filter { (place, meters) -> meters <= place.radiusM }
                .minByOrNull { (_, meters) -> meters }
            hit?.let { (place, _) -> onTapPlace(place.id) }
            hit != null
        },
        onStyleLoaded = { ctx, style, dark ->
            for (c in MERGE_CIRCLES) {
                style.addSource(GeoJsonSource(c.source))
                c.addLayers(style, dark, c.source, c.fill, c.line)
            }
            style.addSource(GeoJsonSource(MERGE_OPENED_SOURCE))
            style.addLayer(
                LineLayer(MERGE_OPENED_LINE, MERGE_OPENED_SOURCE).withProperties(
                    PropertyFactory.lineColor(CircleInk.PLACE.line),
                    PropertyFactory.lineWidth(2.5f),
                ),
            )
            addUnnamedDotImages(ctx, style)
            addPlacePinImages(ctx, style, PinSet.PlacesAndNeighbors)
            style.addSource(GeoJsonSource(MERGE_MARKER_SOURCE))
            style.addLayer(labeledSymbolLayer(dark, MERGE_MARKER_LAYER, MERGE_MARKER_SOURCE))
        },
        styled = {
            for (c in MERGE_CIRCLES) SourceFeed(c.source, places) { mergeCircles(places, c.role) }
            SourceFeed(MERGE_OPENED_SOURCE, places, openedId) { openedCircle(places, openedId) }
            SourceFeed(MERGE_MARKER_SOURCE, places) { mergeMarkers(places) }
        },
    )
}

private fun mergeCircles(places: List<MergeMapPlace>, role: MergeRole): FeatureCollection =
    FeatureCollection.fromFeatures(
        places.filter { it.role == role }.map { circleFeature(it.place.pin, it.place.radiusM) },
    )

/** One role's circles: a source and the fill and line layers [addLayers] puts on it. */
private class MergeCircles(
    val role: MergeRole,
    id: String,
    val addLayers: (style: Style, dark: Boolean, source: String, fill: String, line: String) -> Unit,
) {
    val source = "$id-src"
    val fill = "$id-fill"
    val line = "$id-line"
}

/** In drawing order: left-alone circles underneath, the keeper's and the merging ones over them. */
private val MERGE_CIRCLES = listOf(
    MergeCircles(MergeRole.LEFT, "merge-left", ::addContextCircleLayers),
    MergeCircles(MergeRole.KEEPER, "merge-keeper") { style, _, source, fill, line ->
        addCaptureCircleLayers(style, source, fill, line)
    },
    MergeCircles(MergeRole.MERGING, "merge-merging") { style, _, source, fill, line ->
        addMergingCircleLayers(style, source, fill, line)
    },
)

private fun openedCircle(places: List<MergeMapPlace>, openedId: Long): FeatureCollection =
    FeatureCollection.fromFeatures(
        places.filter { it.place.id == openedId }.map { circleFeature(it.place.pin, it.place.radiusM) },
    )

private fun mergeMarkers(places: List<MergeMapPlace>): FeatureCollection {
    val features = ArrayList<Feature>(places.size)
    for (p in places) {
        val muted = p.role != MergeRole.KEEPER
        val image = if (!p.place.isNamed && p.place.mark != null) {
            IMG_UNNAMED_IMPORTED
        } else {
            placePinImage(p.place.placeCategory, withGlyph = true, muted = muted)
        }
        features += endpointFeature(p.place.pin, image, p.label, muted = muted)
    }
    return FeatureCollection.fromFeatures(features)
}

private fun mergeFrame(map: MapLibreMap, places: List<MergeMapPlace>): CameraUpdate? {
    val extent = places.flatMap { p ->
        val r = p.place.radiusM
        listOf(
            offsetMeters(p.place.pin, r, 0.0),
            offsetMeters(p.place.pin, -r, 0.0),
            offsetMeters(p.place.pin, 0.0, r),
            offsetMeters(p.place.pin, 0.0, -r),
        ).map { it.toLatLng() }
    }
    return frameUpdate(map, extent, singlePointZoom = 16.0, bearing = NORTH)
}

private const val MERGE_OPENED_SOURCE = "merge-opened-src"
private const val MERGE_OPENED_LINE = "merge-opened-line"
private const val MERGE_MARKER_SOURCE = "merge-marker-src"
private const val MERGE_MARKER_LAYER = "merge-marker-layer"
