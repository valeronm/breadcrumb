package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.flatDistance
import io.github.valeronm.breadcrumb.domain.latAt
import io.github.valeronm.breadcrumb.domain.lonAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TravelHeadingTest {

    @Test fun `a straight walk heads along the line, whatever course each fix reported`() {
        val walk = (0..6).map { fix(north = 0.0, east = it * 5.0, course = if (it % 2 == 0) 40f else 140f) }

        assertEquals(90f, travelHeading(walk, flatDistance)!!, 0.5f)
    }

    @Test fun `a turn shows once the new leg is longer than the reach`() {
        val east = (0..6).map { fix(north = 0.0, east = it * 5.0) }
        val north = (1..6).map { fix(north = it * 5.0, east = 30.0) }

        assertEquals(0f, travelHeading(east + north, flatDistance)!!, 0.5f)
    }

    @Test fun `standing still stays within a few degrees of the heading the walk arrived on`() {
        val walk = (0..6).map { fix(north = 0.0, east = it * 5.0) }
        val jitter = listOf(fix(2.0, 31.0), fix(-1.5, 28.0), fix(1.0, 32.5), fix(-2.0, 29.5))

        jitter.indices.forEach { assertEquals(90f, travelHeading(walk + jitter.take(it + 1), flatDistance)!!, 6f) }
    }

    @Test fun `a recording that has not yet gone the reach has no heading`() {
        val start = (0..3).map { fix(north = 0.0, east = it * 5.0, course = 90f) }

        assertNull(travelHeading(start, flatDistance))
    }

    private fun fix(north: Double, east: Double, course: Float? = null) = TrackPoint(
        trackId = 1, latitude = latAt(north), longitude = lonAt(east), altitude = null, accuracy = null, speed = null,
        bearing = course, timestamp = 0,
    )
}
