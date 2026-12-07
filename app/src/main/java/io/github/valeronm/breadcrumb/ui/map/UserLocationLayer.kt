package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import androidx.compose.runtime.Composable
import com.google.gson.JsonObject
import io.github.valeronm.breadcrumb.R
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Feature as GeoFeature

private const val USER_LOCATION_SOURCE = "user-location-src"
private const val USER_LOCATION_LAYER = "user-location-layer"
private const val USER_HEADING_LAYER = "user-heading-layer"
private const val USER_HEADING_IMAGE = "user-heading"

/** The zoom a "go to my location" lands on at least — near enough to pick a house by. */
internal const val USER_LOCATION_ZOOM = 17.0

/** The phone's position, styled as the platform's blue dot, or as the recording's pointer where a course is known.
 *  Add it after every other layer: it is the one mark on a map that is not the history. */
internal fun addUserLocationLayer(ctx: Context, style: Style) {
    style.addSource(GeoJsonSource(USER_LOCATION_SOURCE))
    val headed = Expression.has(BEARING_KEY)
    style.addLayer(
        CircleLayer(USER_LOCATION_LAYER, USER_LOCATION_SOURCE).withProperties(
            PropertyFactory.circleRadius(7f),
            PropertyFactory.circleColor("#1A73E8"),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleStrokeWidth(2.5f),
        ).withFilter(Expression.not(headed)),
    )
    style.addImage(USER_HEADING_IMAGE, shadowedBitmap(ctx, R.drawable.ic_marker_pointer, MarkerShadow.SUBJECT_TURNING))
    style.addLayer(iconSymbolLayer(USER_HEADING_LAYER, USER_LOCATION_SOURCE).withFilter(headed))
}

/** Fills the source [addUserLocationLayer] made with [mark], or empties it while the position is hidden. */
@Composable
internal fun StyledMap.UserLocationFeed(mark: LocationMark?) {
    SourceFeed(USER_LOCATION_SOURCE, mark?.at, mark?.heading) {
        if (mark == null) return@SourceFeed FeatureCollection.fromFeatures(emptyList())
        val properties = mark.heading?.let {
            JsonObject().apply {
                addProperty(ICON_KEY, USER_HEADING_IMAGE)
                addProperty(BEARING_KEY, it)
            }
        }
        FeatureCollection.fromFeature(GeoFeature.fromGeometry(mark.at.toPoint(), properties))
    }
}

/** Under the sampling-interval setting's floor of a second, so a glide lands before the next fix. */
private const val FOLLOW_GLIDE_MS = 900

/** Puts the camera on the request's position at its zoom, or else zooming in to [USER_LOCATION_ZOOM] but never out
 *  from nearer. A map just opened takes it with [glide] off: there is no view yet to glide from. */
internal fun moveCameraTo(map: MapLibreMap, request: MapCenterRequest, glide: Boolean = request.glide) {
    val zoom = request.zoom ?: maxOf(map.cameraPosition.zoom, USER_LOCATION_ZOOM)
    val camera = paddedCamera(map, request.at.toLatLng(), zoom, bearing = request.bearing)
    if (glide) {
        map.easeCamera(CameraUpdateFactory.newCameraPosition(camera), FOLLOW_GLIDE_MS)
    } else {
        map.cameraPosition = camera
    }
    leftFrame(map)
}
