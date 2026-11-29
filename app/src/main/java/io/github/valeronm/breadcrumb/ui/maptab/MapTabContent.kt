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

/** [home] counts the open tab tapped again, each tap framing the day anew even where it is already shown. */
internal data class MapFraming(val day: LocalDate? = null, val pastOpening: Boolean = false, val home: Int = 0) {
    fun framed(next: LocalDate, home: Int): MapFraming = when {
        next != day -> MapFraming(next, pastOpening = day != null, home = home)
        home != this.home -> copy(home = home)
        else -> this
    }
}
