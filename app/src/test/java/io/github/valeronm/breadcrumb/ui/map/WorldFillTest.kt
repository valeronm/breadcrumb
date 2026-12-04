package io.github.valeronm.breadcrumb.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorldFillTest {

    @Test
    fun `a frame padded below past the north edge is centered on the map where the world reaches its top`() {
        val center = worldBoundCenter(77.6177, worldPx = 2048.0, mapPx = 1024.0, topPx = 0.0, bottomPx = 200.0)
        assertEquals(66.5133, center!!, 1e-4)
    }

    @Test
    fun `a frame padded above past the south edge is centered on the map where the world reaches its foot`() {
        val center = worldBoundCenter(-82.2142, worldPx = 2048.0, mapPx = 1024.0, topPx = 200.0, bottomPx = 0.0)
        assertEquals(-66.5133, center!!, 1e-4)
    }

    @Test
    fun `a frame well inside the world needs no recentering`() {
        assertNull(worldBoundCenter(40.0, worldPx = 524_288.0, mapPx = 2000.0, topPx = 0.0, bottomPx = 600.0))
    }

    @Test
    fun `a world shorter than the map is left where the fit put it`() {
        assertNull(worldBoundCenter(10.0, worldPx = 512.0, mapPx = 1000.0, topPx = 0.0, bottomPx = 200.0))
    }
}
