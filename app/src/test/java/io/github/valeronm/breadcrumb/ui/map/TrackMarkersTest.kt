package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackMarkersTest {

    private fun fix(lat: Double, bearing: Float?) = TrackPoint(
        trackId = 1, latitude = lat, longitude = 0.0, altitude = null, accuracy = null, speed = null,
        bearing = bearing, timestamp = 0,
    )

    private fun end(points: List<TrackPoint>, liveHead: Boolean) = markerCollection(points, emptyList(), liveHead).features()!!.last()

    @Test fun `a finished track ends in the end dot, whatever course it reported`() {
        assertEquals(IMG_END, end(listOf(fix(1.0, 45f), fix(2.0, 90f)), liveHead = false).getStringProperty(ICON_KEY))
    }

    @Test fun `a recording's head points along its last known course`() {
        val head = end(listOf(fix(1.0, 45f), fix(2.0, null)), liveHead = true)
        assertEquals(IMG_POINTER, head.getStringProperty(ICON_KEY))
        assertEquals(45f, head.getNumberProperty(BEARING_KEY).toFloat())
    }

    @Test fun `a recording's head with no course yet is the selection dot, not the end dot`() {
        assertEquals(IMG_HEAD_DOT, end(listOf(fix(1.0, null), fix(2.0, null)), liveHead = true).getStringProperty(ICON_KEY))
    }

    @Test fun `a recording still starts at the start dot`() {
        val start = markerCollection(listOf(fix(1.0, null), fix(2.0, 10f)), emptyList(), liveHead = true).features()!!.first()
        assertEquals(IMG_START, start.getStringProperty(ICON_KEY))
    }
}
