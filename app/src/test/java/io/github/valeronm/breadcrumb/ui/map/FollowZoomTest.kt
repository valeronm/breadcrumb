package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.ORIGIN_LAT
import io.github.valeronm.breadcrumb.domain.flatDistance
import io.github.valeronm.breadcrumb.domain.lonAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FollowZoomTest {

    @Test fun `each speed band has its zoom, nearer the slower`() {
        assertEquals(17.0, followZoom(1.4, held = null).zoom, 0.0)
        assertEquals(16.0, followZoom(5.0, held = null).zoom, 0.0)
        assertEquals(15.0, followZoom(14.0, held = null).zoom, 0.0)
        assertEquals(13.5, followZoom(30.0, held = null).zoom, 0.0)
    }

    @Test fun `a band is held until the speed is clearly under it`() {
        val road = followZoom(14.0, held = null)
        assertEquals(15.0, followZoom(6.5, held = road).zoom, 0.0)
        assertEquals(16.0, followZoom(5.0, held = road).zoom, 0.0)
    }

    @Test fun `a faster band is taken at once`() {
        assertEquals(15.0, followZoom(7.5, held = followZoom(5.0, held = null)).zoom, 0.0)
    }

    @Test fun `an unknown speed keeps the zoom held, or starts at street level`() {
        assertEquals(15.0, followZoom(null, held = followZoom(14.0, held = null)).zoom, 0.0)
        assertEquals(17.0, followZoom(null, held = null).zoom, 0.0)
    }

    @Test fun `the speed is the reported speeds of the last ten seconds`() {
        val fixes = listOf(fix(0, 0.0, speed = 30f), fix(20_000, 100.0, speed = 4f), fix(25_000, 120.0, speed = 6f))

        assertEquals(5.0, followSpeed(fixes, flatDistance)!!, 1e-9)
    }

    @Test fun `with no speed reported it is the ground covered over the time`() {
        val fixes = listOf(fix(0, 0.0), fix(4_000, 40.0), fix(8_000, 80.0))

        assertEquals(10.0, followSpeed(fixes, flatDistance)!!, 1e-9)
    }

    @Test fun `one fix with no speed has none`() {
        assertNull(followSpeed(listOf(fix(0, 0.0)), flatDistance))
    }

    private fun fix(atMs: Long, east: Double, speed: Float? = null) = TrackPoint(
        trackId = 1,
        latitude = ORIGIN_LAT,
        longitude = lonAt(east),
        altitude = null,
        accuracy = null,
        speed = speed,
        bearing = null,
        timestamp = atMs,
    )
}
