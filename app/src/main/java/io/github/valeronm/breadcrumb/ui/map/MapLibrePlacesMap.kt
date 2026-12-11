package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.google.gson.JsonObject
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.ui.DebugTools
import io.github.valeronm.breadcrumb.ui.mark
import io.github.valeronm.breadcrumb.ui.places.overviewPlacesOf
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection

internal data class OverviewPlace(
    val marker: PlaceMarker,
    val key: String,
    /** Where markers would overlap, the more visited claims the room. */
    val visits: Int,
    /** What it draws as while unnamed; a named or highlighted place is a pin whatever this says. */
    val dot: UnnamedDot = UnnamedDot.CLUSTER,
    /** Capture radius to draw, or null to omit the ring; callers decide which places warrant one. */
    val radiusM: Double? = null,
)

internal enum class UnnamedDot(val imageId: String) {
    CLUSTER(IMG_UNNAMED),

    /** Its only stay is a merge-eligible short stop: a likely split-track artifact, not a real visit. */
    BRIEF(IMG_UNNAMED_BRIEF),

    IMPORTED(IMG_UNNAMED_IMPORTED),
    ;

    companion object {
        /** An import's place outranks a short stop: the source stated the place, which one stop cannot
         *  make an artifact. */
        fun of(place: Place?, brief: Boolean): UnnamedDot = when {
            place?.mark != null -> IMPORTED
            brief -> BRIEF
            else -> CLUSTER
        }
    }
}

/**
 * Keyed through [stayKeysOf] so selection changes covering the same places keep the same list
 * instance and skip a map source re-upload.
 */
@Composable
internal fun rememberStayPlaces(
    items: List<TimelineItem>,
    summaries: List<PlaceResolver.PlaceSummary>?,
    mergeableAnchors: Set<Long>,
): List<OverviewPlace> {
    val stayKeys = remember(items) { stayKeysOf(items) }
    return remember(summaries, stayKeys, mergeableAnchors) { stayPlacesOf(stayKeys, summaries.orEmpty(), mergeableAnchors) }
}

internal fun stayKeysOf(items: List<TimelineItem>): Set<String> =
    items.filterIsInstance<TimelineItem.StayItem>().mapNotNullTo(HashSet()) { it.place?.key }

internal fun stayPlacesOf(
    stayKeys: Set<String>,
    summaries: List<PlaceResolver.PlaceSummary>,
    mergeableAnchors: Set<Long>,
): List<OverviewPlace> = overviewPlacesOf(summaries.filter { it.key in stayKeys }, mergeableAnchors)

@Composable
internal fun MapLibrePlacesMap(
    places: List<OverviewPlace>,
    onOpen: (String) -> Unit,
    camera: CameraCarry,
    modifier: Modifier = Modifier,
    /** Re-fits the camera when this differs from the value last applied. */
    frameKey: Any? = null,
    goTo: MapCenterRequest? = null,
    /** The phone's position as drawn, or null while it is hidden. */
    mark: LocationMark? = null,
    /** Caps the fit zoom and sets single-place open zoom; null leaves the fit uncapped. */
    maxZoom: Double? = null,
    crosshair: Boolean = false,
    topStart: (@Composable ColumnScope.() -> Unit)? = null,
    corner: @Composable () -> Unit = {},
    outlines: String? = null,
    stopGroups: FeatureCollection? = null,
    onOpenTrack: (Long) -> Unit = {},
    kept: KeptMap? = null,
) {
    val visibleOutlines = outlines.takeIf { DebugTools.enabled }
    val opened = camera.opened
    val pins = remember(places) { places.map { it.marker.location } }
    MapLibreStyledMap(
        modifier = modifier,
        camera = camera,
        kept = kept,
        crosshair = crosshair,
        frame = { map -> if (opened != null) CameraUpdateFactory.newCameraPosition(opened) else allPlacesFrame(map, places, maxZoom) },
        frameKey = frameKey,
        // Places arriving after the fit change what it covers without moving the camera.
        frameCovers = pins.takeIf { opened == null },
        openAt = goTo?.let { request -> { map -> moveCameraTo(map, request, glide = false) } },
        centerRequest = goTo,
        onCenterRequest = ::moveCameraTo,
        topStart = topStart,
        corner = corner,
        onClick = { map, at ->
            overviewPlaceKeyNear(map, at)?.also(onOpen) != null ||
                (stopGroups != null && stopTrackNear(map, at)?.also(onOpenTrack) != null)
        },
        onStyleLoaded = { ctx, style, dark ->
            addOverviewCircles(style, dark, OVERVIEW_CIRCLE_ZOOM)
            addOverviewLayers(ctx, style, dark)
            addUserLocationLayer(ctx, style)
        },
        styled = {
            OverviewCirclesFeed(places)
            OverviewPlacesFeed(places)
            LaunchedEffect(visibleOutlines) { setOutlineLayers(style, dark, visibleOutlines, OVERVIEW_CIRCLE_FILL) }
            LaunchedEffect(stopGroups) { setStopGroupLayers(style, dark, stopGroups) }
            UserLocationFeed(mark)
        },
    )
}

internal fun allPlacesFrame(map: MapLibreMap, places: List<OverviewPlace>, maxZoom: Double? = null): CameraUpdate? {
    val positions = places.map { it.marker.location.toLatLng() }
    return if (maxZoom == null) frameUpdate(map, positions, singlePointZoom = 13.0, bearing = NORTH) else cappedFrameUpdate(map, positions, maxZoom)
}

/** At zoom 12 a default capture radius is about 5 px across; below it rings collapse into smudges behind markers. */
internal const val OVERVIEW_CIRCLE_ZOOM = 12f

/** Must be called before [addOverviewLayers] so capture rings draw beneath markers. */
internal fun addOverviewCircles(style: Style, dark: Boolean, minZoom: Float) {
    style.addSource(GeoJsonSource(OVERVIEW_CIRCLE_SOURCE))
    addContextCircleLayers(style, dark, OVERVIEW_CIRCLE_SOURCE, OVERVIEW_CIRCLE_FILL, OVERVIEW_CIRCLE_LINE)
    style.getLayer(OVERVIEW_CIRCLE_FILL)?.minZoom = minZoom
    style.getLayer(OVERVIEW_CIRCLE_LINE)?.minZoom = minZoom
}

@Composable
internal fun StyledMap.OverviewCirclesFeed(places: List<OverviewPlace>) {
    BackgroundSourceFeed(OVERVIEW_CIRCLE_SOURCE, places) { overviewCircles(places) }
}

internal fun overviewCircles(places: List<OverviewPlace>): FeatureCollection =
    FeatureCollection.fromFeatures(
        places.mapNotNull { place ->
            place.radiusM?.let { circleFeature(place.marker.location, it) }
        },
    )

internal fun overviewPlaceKeyNear(map: MapLibreMap, latLng: LatLng): String? =
    overviewFeatureNear(map, latLng)?.getStringProperty(PLACE_KEY)

/** A pin within reach answers before a nearer dot. */
internal fun overviewFeatureNear(map: MapLibreMap, latLng: LatLng): Feature? =
    featureNear(map, latLng, OVERVIEW_LAYER) ?: featureNear(map, latLng, OVERVIEW_DOT_LAYER)

/** Hiding the layers takes their markers out of [featureNear]'s reach too. */
internal fun showOverview(style: Style, shown: Boolean) {
    val visibility = PropertyFactory.visibility(if (shown) Property.VISIBLE else Property.NONE)
    for (layer in style.layers) {
        if (layer.id.startsWith(OVERVIEW_PREFIX)) layer.setProperties(visibility)
    }
}

internal fun featureNear(map: MapLibreMap, latLng: LatLng, layer: String): Feature? {
    val screen = map.projection.toScreenLocation(latLng)
    val touch = RectF(screen.x - 36, screen.y - 36, screen.x + 36, screen.y + 36)
    return map.queryRenderedFeatures(touch, layer).firstOrNull()
}

/** Carries the live map camera across `MapView` rebuilds, since shade changes replace rather than restyle the map. */
internal class CameraCarry(private var carried: CameraPosition? = null) {
    private var map: MapLibreMap? = null

    /** The camera the map was handed to open on, which replaces fitting its content as its frame. */
    val opened = carried

    var carriedStand = CameraStand.FRAMED
        private set

    fun attach(map: MapLibreMap) {
        this.map = map
    }

    /** Must run before the map is destroyed, while its camera can still be read. */
    fun detach(stand: CameraStand) {
        // A map torn down before it opened has no camera to replace the one carried for it.
        map?.let {
            carried = it.cameraPosition
            carriedStand = stand
        }
        map = null
    }

    fun takeCarried(): CameraPosition? = carried.also { carried = null }

    /** Projects the center of the area [covered] leaves visible, since `cameraPosition.target` reflects whatever padding the last camera move set. */
    fun center(): Coordinate? = map?.let {
        val shown = covered(it)
        it.projection.fromScreenLocation(PointF(it.width / 2f, (shown.top + it.height - shown.bottom) / 2f))
            .toCoordinate()
    }

    fun position(): CameraPosition? = map?.cameraPosition
}

/** Every overview source and layer id starts with this, which is how [showOverview] finds all the layers. */
private const val OVERVIEW_PREFIX = "places-overview-"
private const val OVERVIEW_SOURCE = "${OVERVIEW_PREFIX}src"
private const val OVERVIEW_LAYER = "${OVERVIEW_PREFIX}layer"
private const val OVERVIEW_DOT_LAYER = "${OVERVIEW_PREFIX}dot-layer"
private const val OVERVIEW_SPECK_LAYER = "${OVERVIEW_PREFIX}speck-layer"
private const val OVERVIEW_ROOM_LAYER = "${OVERVIEW_PREFIX}room-layer"
private const val OVERVIEW_CIRCLE_SOURCE = "${OVERVIEW_PREFIX}circle-src"
private const val OVERVIEW_CIRCLE_FILL = "${OVERVIEW_PREFIX}circle-fill"
private const val OVERVIEW_CIRCLE_LINE = "${OVERVIEW_PREFIX}circle-line"
internal const val IMG_UNNAMED = "marker-unnamed"
internal const val IMG_UNNAMED_BRIEF = "marker-unnamed-brief"
internal const val IMG_UNNAMED_IMPORTED = "marker-unnamed-imported"

private const val PLACE_KEY = "key"
private const val GLYPH_KEY = "glyph"
private const val DOT_ZOOM_KEY = "dotZoom"

/** Absent on features drawn only as a dot. */
private const val PIN_ZOOM_KEY = "pinZoom"

/**
 * Matches [OverviewMarkers.pinScale]'s middle stop so glyphs appear only once pins are near full size.
 * Must be a whole number: MapLibre evaluates camera expressions on layout properties (`icon-image`,
 * `text-field`, `icon-size`) at integer zooms only.
 */
internal const val GLYPH_ZOOM = 9f

/** Above [GLYPH_ZOOM] so pins show glyphs before labels, and zoomed in enough to avoid region-wide label clutter. */
private const val LABEL_ZOOM = 11f

/** Reads precomputed [revealZooms] filters so camera moves run no collision pass. */
internal fun addOverviewLayers(ctx: Context, style: Style, dark: Boolean, highlights: Boolean = false) {
    addUnnamedDotImages(ctx, style)
    addPlacePinImages(ctx, style)
    if (highlights) addMutedPinImages(ctx, style)
    addPinRoomImage(ctx, style)
    style.addSource(GeoJsonSource(OVERVIEW_SOURCE))
    val pinZoom = Expression.toNumber(Expression.get(PIN_ZOOM_KEY))
    val pinShown = Expression.all(Expression.has(PIN_ZOOM_KEY), Expression.gte(Expression.zoom(), pinZoom))
    val pinSize = OverviewMarkers.pinScale.expression()
    val dotZoom = Expression.toNumber(Expression.get(DOT_ZOOM_KEY))
    style.addLayer(
        markerSymbolLayer(OVERVIEW_SPECK_LAYER, OVERVIEW_SOURCE)
            .withProperties(
                PropertyFactory.iconSize(byImage(OverviewMarkers::speckScale)),
                PropertyFactory.iconOpacity(mutedOpacity(dark)),
            )
            .withFilter(Expression.lt(Expression.zoom(), dotZoom)),
    )
    style.addLayer(
        markerSymbolLayer(OVERVIEW_DOT_LAYER, OVERVIEW_SOURCE)
            .withProperties(
                PropertyFactory.iconSize(overviewDotSize()),
                PropertyFactory.iconOpacity(mutedOpacity(dark)),
            )
            .withFilter(
                Expression.all(
                    Expression.gte(Expression.zoom(), dotZoom),
                    Expression.not(pinShown),
                ),
            ),
    )
    style.addLayer(
        labeledSymbolLayer(dark, OVERVIEW_LAYER, OVERVIEW_SOURCE)
            .withProperties(
                // Emptied rather than faded out: an invisible label still participates in collision.
                PropertyFactory.textField(
                    Expression.step(
                        Expression.zoom(),
                        Expression.literal(""),
                        Expression.stop(LABEL_ZOOM, Expression.get(LABEL_KEY)),
                    ),
                ),
                PropertyFactory.iconImage(
                    Expression.step(
                        Expression.zoom(),
                        Expression.get(ICON_KEY),
                        Expression.stop(GLYPH_ZOOM, Expression.get(GLYPH_KEY)),
                    ),
                ),
                PropertyFactory.iconSize(pinSize),
                // A name hangs only ~1.6 dp below its own pin's room at full size, less than the default padding.
                PropertyFactory.textPadding(0f),
            )
            .withFilter(pinShown),
    )
    // Names give way to every shown pin: this layer sits above the pins' own, and MapLibre places the upper layer first.
    style.addLayer(
        SymbolLayer(OVERVIEW_ROOM_LAYER, OVERVIEW_SOURCE)
            .withProperties(
                PropertyFactory.iconImage(PIN_ROOM_IMAGE),
                PropertyFactory.iconSize(pinSize),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconPadding(0f),
            )
            .withFilter(pinShown),
    )
}

/**
 * Steps rather than glides: `icon-size` is a layout property, so it is sampled at whole zooms.
 */
private fun ZoomRamp.expression(): Expression =
    Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        *stops.map { (zoom, scale) -> Expression.stop(zoom.toFloat(), scale) }.toTypedArray(),
    )

/**
 * MapLibre forbids `zoom()` nested inside a per-feature expression, so the ramp interpolates over
 * zoom with each stop choosing per feature.
 */
private fun overviewDotSize(): Expression =
    Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        *OverviewMarkers.dotScale.stops.map { (zoom, _) ->
            Expression.stop(zoom.toFloat(), byImage { OverviewMarkers.dotScaleAt(zoom, it) })
        }.toTypedArray(),
    )

/** A feature with a pin zoom names a pin image under [ICON_KEY], so its scale is the pin image's. */
private fun byImage(scale: (pin: Boolean) -> Float): Expression = Expression.switchCase(
    Expression.has(PIN_ZOOM_KEY),
    Expression.literal(scale(true)),
    Expression.literal(scale(false)),
)

@Composable
internal fun StyledMap.OverviewPlacesFeed(places: List<OverviewPlace>, highlightKey: String? = null, unmuted: Set<String>? = null) {
    BackgroundSourceFeed(OVERVIEW_SOURCE, places, highlightKey, unmuted) { overviewCollection(places, highlightKey, unmuted) }
}

/**
 * [highlightKey]'s place is drawn as a pin whatever it is and takes its room first, the rest muted. With [unmuted],
 * every place outside it is muted and those inside draw as they would with none. Either needs the muted images
 * (`addOverviewLayers` with `highlights`).
 */
internal fun overviewCollection(places: List<OverviewPlace>, highlightKey: String?, unmuted: Set<String>? = null): FeatureCollection {
    val ranked = places.sortedWith(
        compareByDescending<OverviewPlace> { it.key == highlightKey }
            .thenByDescending { it.marker.label != null }
            .thenByDescending { it.visits },
    )
    val reveals = revealZooms(
        ranked.map {
            val shows = when {
                it.key == highlightKey -> Shows.ALWAYS_PIN
                it.marker.label != null -> Shows.PIN
                else -> Shows.DOT
            }
            RevealCandidate(it.marker.location, shows)
        },
    )
    // Drawn in source order, so the last feature is on top where markers still meet, and takes the tap.
    return FeatureCollection.fromFeatures(
        ranked.zip(reveals).asReversed().map { (p, reveal) ->
            val highlighted = p.key == highlightKey
            val unnamed = if (highlighted) placePinImage(null, withGlyph = true) else p.dot.imageId
            val muted = (highlightKey != null && !highlighted) || (unmuted != null && p.key !in unmuted)
            Feature.fromGeometry(
                p.marker.location.toPoint(),
                JsonObject().apply {
                    addProperty(DOT_ZOOM_KEY, reveal.dotZoom)
                    reveal.pinZoom?.let { addProperty(PIN_ZOOM_KEY, it) }
                    addProperty(ICON_KEY, markerIcon(p.marker, withGlyph = false, unnamed = unnamed))
                    addProperty(GLYPH_KEY, markerIcon(p.marker, withGlyph = true, unnamed = unnamed, muted = muted))
                    addProperty(LABEL_KEY, p.marker.label ?: "")
                    addProperty(PLACE_KEY, p.key)
                    if (muted) addProperty(MUTED_KEY, true)
                },
            )
        },
    )
}
