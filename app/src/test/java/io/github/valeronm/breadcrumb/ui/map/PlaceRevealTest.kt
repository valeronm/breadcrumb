package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.domain.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan
import kotlin.random.Random

class PlaceRevealTest {

    private fun named(lat: Double, lon: Double) = RevealCandidate(Coordinate(lat, lon), Shows.PIN)
    private fun unnamed(lat: Double, lon: Double) = RevealCandidate(Coordinate(lat, lon), Shows.DOT)

    @Test
    fun `a lone place shows as its pin from the widest zoom`() {
        assertEquals(listOf(Reveal(dotZoom = 0, pinZoom = 0)), revealZooms(listOf(named(0.0, 0.0))))
    }

    @Test
    fun `of two places on top of each other at a wide zoom, the first ranked shows first`() {
        val (first, second) = revealZooms(listOf(named(0.0, 0.0), named(0.0, 0.001)))

        assertEquals(0, first.pinZoom)
        assertTrue("second shows later: $second", second.dotZoom > 0)
        assertTrue("second's pin waits for more room than its dot: $second", second.pinZoom!! > second.dotZoom)
    }

    @Test
    fun `no two markers drawn at one zoom overlap, up to the zoom where every place shows`() {
        val random = Random(7)
        val places = List(400) {
            val at = Coordinate(random.nextDouble(-0.05, 0.05), random.nextDouble(-0.05, 0.05))
            RevealCandidate(at, if (random.nextInt(3) == 0) Shows.PIN else Shows.DOT)
        }
        val reveals = revealZooms(places)

        for (zoom in 0 until REVEAL_ALL_ZOOM) {
            val drawn = places.indices.mapNotNull { i -> drawnRadius(places[i], reveals[i], zoom)?.let { i to it } }
            for (a in drawn.indices) {
                for (b in a + 1 until drawn.size) {
                    val (i, ri) = drawn[a]
                    val (j, rj) = drawn[b]
                    val apart = distanceDp(places[i].location, places[j].location, zoom)
                    assertTrue("places $i and $j overlap at zoom $zoom", apart >= ri + rj)
                }
            }
        }
    }

    @Test
    fun `a place that must keep its pin has it from the widest zoom, even over another such place`() {
        val (first, second, other) = revealZooms(
            listOf(
                RevealCandidate(Coordinate(0.0, 0.0), Shows.ALWAYS_PIN),
                RevealCandidate(Coordinate(0.0, 0.0), Shows.ALWAYS_PIN),
                named(0.0, 0.0001),
            ),
        )

        assertEquals(Reveal(dotZoom = 0, pinZoom = 0), first)
        assertEquals(Reveal(dotZoom = 0, pinZoom = 0), second)
        assertTrue("the other waits for room: $other", other.dotZoom > 0)
    }

    @Test
    fun `every place shows by the last zoom, named ones as pins`() {
        val crowded = List(50) { if (it % 2 == 0) named(0.0, 0.0) else unnamed(0.0, 0.0) }

        for ((place, reveal) in crowded.zip(revealZooms(crowded))) {
            assertTrue(reveal.dotZoom <= REVEAL_ALL_ZOOM)
            if (place.pin) assertTrue(reveal.pinZoom!! <= REVEAL_ALL_ZOOM) else assertEquals(null, reveal.pinZoom)
        }
    }

    private fun drawnRadius(place: RevealCandidate, reveal: Reveal, zoom: Int): Float? = when {
        reveal.pinZoom != null && zoom >= reveal.pinZoom -> OverviewMarkers.pinRadiusDp(zoom)
        zoom >= reveal.dotZoom -> OverviewMarkers.dotRadiusDp(zoom, pin = place.pin)
        else -> null
    }

    private fun distanceDp(a: Coordinate, b: Coordinate, zoom: Int): Double {
        val world = 512.0 * 2.0.pow(zoom)
        fun x(c: Coordinate) = (c.lon + 180) / 360 * world
        fun y(c: Coordinate): Double {
            val phi = Math.toRadians(c.lat)
            return (1 - ln(tan(phi) + 1 / kotlin.math.cos(phi)) / PI) / 2 * world
        }
        return hypot(x(a) - x(b), y(a) - y(b))
    }
}
