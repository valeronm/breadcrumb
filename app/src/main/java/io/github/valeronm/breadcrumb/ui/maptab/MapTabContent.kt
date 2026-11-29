package io.github.valeronm.breadcrumb.ui.maptab

import io.github.valeronm.breadcrumb.domain.Coordinate
import java.time.LocalDate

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
