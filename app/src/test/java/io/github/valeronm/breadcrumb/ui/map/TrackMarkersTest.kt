package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackMarkersTest {

    private val points = listOf(fix(1.0), fix(2.0))

    private fun fix(lat: Double) = TrackPoint(
        trackId = 1, latitude = lat, longitude = 0.0, altitude = null, accuracy = null, speed = null,
        bearing = 45f, timestamp = 0,
    )

    private fun head(heading: Float?) = LocationMark.Head(Coordinate(2.0, 0.0), heading)

    private fun end(head: LocationMark.Head?) = markerCollection(points, emptyList(), head).features()!!.last()

    @Test fun `a finished track ends in the end dot, whatever course it reported`() {
        assertEquals(IMG_END, end(head = null).getStringProperty(ICON_KEY))
    }

    @Test fun `a recording's head points along its heading`() {
        val head = end(head(90f))
        assertEquals(IMG_POINTER, head.getStringProperty(ICON_KEY))
        assertEquals(90f, head.getNumberProperty(BEARING_KEY).toFloat())
    }

    @Test fun `a recording's head with no heading yet is the selection dot, not the end dot`() {
        assertEquals(IMG_HEAD_DOT, end(head(null)).getStringProperty(ICON_KEY))
    }

    @Test fun `a finished part shows its end dot beside the recording's head elsewhere`() {
        val icons = markerCollection(points, emptyList(), LocationMark.Head(Coordinate(5.0, 0.0), 90f)).features()!!
            .map { it.getStringProperty(ICON_KEY) }
        assertEquals(listOf(IMG_START, IMG_END, IMG_POINTER), icons)
    }

    @Test fun `a recording still starts at the start dot`() {
        assertEquals(IMG_START, markerCollection(points, emptyList(), head(90f)).features()!!.first().getStringProperty(ICON_KEY))
    }
}
