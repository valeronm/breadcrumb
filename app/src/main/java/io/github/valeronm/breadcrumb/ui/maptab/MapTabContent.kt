package io.github.valeronm.breadcrumb.ui.maptab

import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.ui.places.filterPlacesMap
import io.github.valeronm.breadcrumb.ui.places.isListed
import java.time.LocalDate

/** A place [dayKeys] names is drawn whatever the chips say. */
internal fun mapTabPlaces(
    summaries: List<PlaceResolver.PlaceSummary>,
    showRareStops: Boolean,
    showLongAgo: Boolean,
    longAgoBeforeMs: Long,
    dayKeys: Set<String>,
): List<PlaceResolver.PlaceSummary> {
    val listed = summaries.filter { it.isListed }
    val kept = filterPlacesMap(listed, showRareStops, showLongAgo, longAgoBeforeMs).visible.mapTo(HashSet()) { it.key }
    return summaries.filter { it.key in kept || it.key in dayKeys }
}

/** An empty result leaves the camera where it is. */
internal fun mapTabFrame(
    lineCorners: List<Coordinate>,
    dayPlaces: List<Coordinate>,
    allPlaces: List<Coordinate>,
    opening: Boolean,
): List<Coordinate> = (lineCorners + dayPlaces).ifEmpty { if (opening) allPlaces else emptyList() }

internal data class MapFraming(val day: LocalDate? = null, val pastOpening: Boolean = false) {
    fun framed(next: LocalDate): MapFraming =
        if (next == day) this else MapFraming(next, pastOpening = day != null)
}
