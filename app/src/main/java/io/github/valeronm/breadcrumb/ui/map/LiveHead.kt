package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import com.google.gson.JsonObject
import io.github.valeronm.breadcrumb.R
import org.maplibre.android.maps.Style

internal const val IMG_POINTER = "marker-pointer"
internal const val IMG_HEAD_DOT = "marker-head-dot"

internal fun headIcon(course: Float?): String = if (course != null) IMG_POINTER else IMG_HEAD_DOT

internal fun headProperties(course: Float?): JsonObject = JsonObject().apply {
    addProperty(ICON_KEY, headIcon(course))
    addProperty(BEARING_KEY, course ?: 0f)
}

internal fun addHeadImages(ctx: Context, style: Style) {
    style.addImage(IMG_POINTER, shadowedBitmap(ctx, R.drawable.ic_marker_pointer, MarkerShadow.SUBJECT_TURNING))
    style.addImage(IMG_HEAD_DOT, shadowedBitmap(ctx, R.drawable.ic_marker_selected, MarkerShadow.SUBJECT_TURNING))
}

/** Lands a refitted head inside [showsWell]'s margin rather than on its edge; 1.2 keeps each zoom step small. */
internal const val LIVE_HEADROOM = 1.2
