package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.ui.tracks.TouchingTrack
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sqrt

class StayFadeTest {

    @Test fun `a stay's touching tracks fade over its frame's radius, after as much travel again`() {
        val fade = stayFade(ends = emptyList(), middle = null, framed = listOf(PLACE))!!

        assertEquals(150.0 * sqrt(2.0), fade.fromM, 0.5)
        assertEquals(2 * fade.fromM, fade.toM, 1e-9)
    }

    @Test fun `a stay with no place takes its frame's radius from its middle`() {
        val arrival = offsetMeters(CENTER, 100.0, 0.0)
        val departure = offsetMeters(CENTER, -100.0, 0.0)

        val fade = stayFade(listOf(arrival, departure), middle = CENTER, framed = emptyList())!!

        assertEquals(hypot(150.0, 50.0), fade.fromM, 0.5)
    }

    @Test fun `an arriving trip's travel is counted back from where it reached the stay, across its parts`() {
        val first = journeyLine(north(300.0, 200.0), trackId = 1)
        val last = journeyLine(north(200.0, 100.0, 0.0), trackId = 2)
        val arriving = TouchingTrack(listOf(first, last), "walking", CENTER, boundMs = 0, placeId = null, precedes = true)

        val traveled = traveledFromStay(listOf(arriving))

        assertArrayEquals(doubleArrayOf(300.0, 200.0), traveled.getValue(1), 0.5)
        assertArrayEquals(doubleArrayOf(200.0, 100.0, 0.0), traveled.getValue(2), 0.5)
    }

    @Test fun `a touching trip blends to muted over the first half of its fade, then turns see-through and ends`() {
        val fade = TravelFade(fromM = 100.0, toM = 200.0)

        val line = touchingLines(listOf(leaving(north(0.0, 100.0, 125.0, 150.0, 170.0, 200.0))), dark = true, fade).single()

        val muted = mutedKeep(dark = true)
        listOf(1f, 1f, (1 + muted) / 2, muted, muted).forEachIndexed { fix, keep -> assertEquals(keep, line.keep(fix), 1e-6f) }
        assertEquals(listOf(255, 255, 255, 255, 153, 0), (0..5).map { line.color(it) ushr 24 })
    }

    @Test fun `a trip that turns back toward the stay keeps fading by the way it went`() {
        val fade = TravelFade(fromM = 100.0, toM = 200.0)

        val line = touchingLines(listOf(leaving(north(0.0, 100.0, 150.0, 170.0, 140.0))), dark = true, fade).single()

        assertEquals(listOf(255, 255, 255, 153, 0), (0..4).map { line.color(it) ushr 24 })
    }

    @Test fun `a faded stretch's border and band are as faded as its color`() {
        val half = 0x80_FF0000.toInt()
        val line = CasedLine(listOf(CENTER, offsetMeters(CENTER, 0.0, 100.0)), intArrayOf(half), BooleanArray(2), false, false)

        val alphas = casedStrokes(listOf(line), zoom = 16).map { it.argb ushr 24 }

        assertEquals(listOf(0x80, 0x80, 0x80), alphas)
    }

    @Test fun `a stretch faded to nothing draws no stroke`() {
        val line = CasedLine(listOf(CENTER, offsetMeters(CENTER, 0.0, 100.0)), intArrayOf(0x00_FF0000.toInt()), BooleanArray(2), false, false)

        assertTrue(casedStrokes(listOf(line), zoom = 16).isEmpty())
    }

    @Test fun `a stretch kept more than another is drawn less muted, casing and all`() {
        val fixes = listOf(0.0, 10.0, 20.0, 30.0).map { offsetMeters(CENTER, 0.0, it) }
        val ground = 0xFF000000.toInt()
        val line = CasedLine(journeyLine(fixes), intArrayOf(RED), keeps = floatArrayOf(1f, 1f, 0.5f, 0.5f), ground)
        val plain = casedStrokes(listOf(CasedLine(journeyLine(fixes), RED)), zoom = 16)

        val strokes = casedStrokes(listOf(line), zoom = 16)

        val near = plain.filter { 0 in it.fixes }.map { it.pen to it.argb }
        val far = plain.filter { 3 in it.fixes }.map { it.pen to mutedArgb(it.argb, ground, keep = 0.5f) }
        assertEquals(near + far, strokes.filter { 0 in it.fixes }.map { it.pen to it.argb } + strokes.filter { 3 in it.fixes }.map { it.pen to it.argb })
    }

    @Test fun `a muted color keeps its alpha`() {
        assertEquals(0x80, mutedArgb(0x80_FF0000.toInt(), landArgb(dark = true), mutedKeep(dark = true)) ushr 24)
    }

    private fun leaving(fixes: List<Coordinate>) =
        TouchingTrack(listOf(journeyLine(fixes)), "walking", fixes.first(), boundMs = 0, placeId = null, precedes = false)

    private fun north(vararg meters: Double) = meters.map { offsetMeters(CENTER, it, 0.0) }

    private fun journeyLine(fixes: List<Coordinate>, trackId: Long = 1): JourneyLine {
        val lonLat = DoubleArray(fixes.size * 2) { if (it % 2 == 0) fixes[it / 2].lon else fixes[it / 2].lat }
        return JourneyLine(trackId, "walking", greatCircle = false, segments = listOf(lonLat), unmeasured = false, startedAt = 0)
    }

    private companion object {
        val CENTER = Coordinate(1.0, -2.0)
        const val RED = 0xFFFF0000.toInt()
        val PLACE = OverviewPlace(PlaceMarker(CENTER), key = "c:1", visits = 0, radiusM = 150.0)
    }
}
