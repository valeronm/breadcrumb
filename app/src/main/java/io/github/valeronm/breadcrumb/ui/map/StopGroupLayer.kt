package io.github.valeronm.breadcrumb.ui.map

import android.graphics.Color
import com.google.gson.JsonObject
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.tracks.StopGroups
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection

internal const val STOP_ACTIVITY_KEY = "activity"
internal const val STOP_GROUP_HUE_KEY = "hue"
internal const val STOP_GROUP_COUNT_KEY = "count"
internal const val STOP_TRACK_KEY = "track"

private const val STOP_GROUP_SOURCE = "dev-stop-groups-src"
private const val STOP_GROUP_RING = "dev-stop-groups-ring"
private const val STOP_GROUP_DOT = "dev-stop-groups-dot"
private const val STOP_GROUP_COUNT = "dev-stop-groups-count"

/** Neighboring rings differ in color often enough to be told apart. */
private val RING_HUES = listOf("#E53935", "#8E24AA", "#1E88E5", "#00897B", "#F4511E", "#6D4C41", "#3949AB", "#9E9D24")

/** [RING_HUES] lightened to stand out on the dark basemap, one for one. */
private val RING_HUES_DARK = listOf("#E57373", "#BA68C8", "#64B5F6", "#4DB6AC", "#FF8A65", "#BCAAA4", "#9FA8DA", "#DCE775")

/**
 * Debug tools: the stored stops of every kept track, each dot in the color of the track it opens,
 * with a ring of the grouping radius around each group of several stops ([StopGroups]).
 */
internal fun stopGroupFeatures(groups: List<StopGroups.Group>): FeatureCollection {
    val features = mutableListOf<Feature>()
    for ((index, group) in groups.withIndex()) {
        if (group.members.size > 1) {
            features += circleFeature(group.seed.at, StopGroups.RADIUS_M).also { it.addNumberProperty(STOP_GROUP_HUE_KEY, index % RING_HUES.size) }
            features += Feature.fromGeometry(
                group.seed.at.toPoint(),
                JsonObject().apply { addProperty(STOP_GROUP_COUNT_KEY, group.members.size) },
            )
        }
        for (member in group.members) {
            features += Feature.fromGeometry(
                member.at.toPoint(),
                JsonObject().apply {
                    addProperty(STOP_ACTIVITY_KEY, member.activity?.name.orEmpty())
                    addProperty(STOP_TRACK_KEY, member.trackId)
                },
            )
        }
    }
    return FeatureCollection.fromFeatures(features)
}

/** The track of the stop dot under [latLng], if the layer is drawn and a dot is within reach. */
internal fun stopTrackNear(map: MapLibreMap, latLng: LatLng): Long? =
    featureNear(map, latLng, STOP_GROUP_DOT)?.getNumberProperty(STOP_TRACK_KEY)?.toLong()

/** Added on first use, above every layer the map already holds. */
internal fun setStopGroupLayers(style: Style, dark: Boolean, groups: FeatureCollection?) {
    if (style.getSource(STOP_GROUP_SOURCE) == null && groups != null) addStopGroupLayers(style, dark)
    val source = style.getSourceAs<GeoJsonSource>(STOP_GROUP_SOURCE) ?: return
    if (groups != null) source.setGeoJson(groups) else source.setGeoJson(NO_FEATURES)
}

private fun addStopGroupLayers(style: Style, dark: Boolean) {
    val hues = if (dark) RING_HUES_DARK else RING_HUES
    style.addSource(GeoJsonSource(STOP_GROUP_SOURCE))
    style.addLayer(
        LineLayer(STOP_GROUP_RING, STOP_GROUP_SOURCE)
            .withFilter(Expression.has(STOP_GROUP_HUE_KEY))
            .withProperties(
                PropertyFactory.lineColor(
                    Expression.match(
                        Expression.get(STOP_GROUP_HUE_KEY),
                        Expression.color(Color.parseColor(hues.last())),
                        *hues.withIndex().map { (i, hue) -> Expression.stop(i, Expression.color(Color.parseColor(hue))) }.toTypedArray(),
                    ),
                ),
                PropertyFactory.lineWidth(2f),
            ),
    )
    style.addLayer(
        CircleLayer(STOP_GROUP_DOT, STOP_GROUP_SOURCE)
            .withFilter(Expression.has(STOP_ACTIVITY_KEY))
            .withProperties(
                PropertyFactory.circleRadius(4f),
                PropertyFactory.circleColor(
                    Expression.match(
                        Expression.get(STOP_ACTIVITY_KEY),
                        Expression.color(mapActivityArgb(null, dark)),
                        *ActivityType.entries.map { Expression.stop(it.name, Expression.color(mapActivityArgb(it, dark))) }.toTypedArray(),
                    ),
                ),
                PropertyFactory.circleStrokeColor(if (dark) "#14211A" else "#FFFFFF"),
                PropertyFactory.circleStrokeWidth(1f),
            ),
    )
    style.addLayer(
        SymbolLayer(STOP_GROUP_COUNT, STOP_GROUP_SOURCE)
            .withFilter(Expression.has(STOP_GROUP_COUNT_KEY))
            .withProperties(
                *labelLettering(dark),
                PropertyFactory.textField(Expression.toString(Expression.get(STOP_GROUP_COUNT_KEY))),
                PropertyFactory.textSize(13f),
                PropertyFactory.textColor(labelInk(dark)),
                PropertyFactory.textOffset(arrayOf(0f, -1.2f)),
                PropertyFactory.textAllowOverlap(true),
            ),
    )
}
