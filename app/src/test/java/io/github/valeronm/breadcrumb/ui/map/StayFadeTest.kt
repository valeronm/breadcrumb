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

    @Test fun `a track fades over the radius of the frame around its end's place, after as much travel again`() {
        val touching = StayTouching(emptyList(), arrivedAt = CENTER, arrivedPlace = PLACE, leftFrom = null, leftPlace = null)

        val fade = touching.arriving!!
        assertEquals(150.0 * sqrt(2.0), fade.fromM, 0.5)
        assertEquals(2 * fade.fromM, fade.toM, 1e-9)
    }

    @Test fun `with no place a track fades over the frame around its own end`() {
        val touching = StayTouching(emptyList(), arrivedAt = null, arrivedPlace = null, leftFrom = CENTER, leftPlace = null)

        assertEquals(hypot(50.0, 50.0), touching.leaving!!.fromM, 0.5)
        assertEquals(null, touching.arriving)
    }

    @Test fun `each side's tracks fade by their own end, however far apart the ends lie`() {
        val from = offsetMeters(CENTER, 0.0, -2_700.0)
        val to = offsetMeters(CENTER, 0.0, 2_700.0)

        val touching = StayTouching(emptyList(), arrivedAt = from, arrivedPlace = null, leftFrom = to, leftPlace = null)

        assertEquals(hypot(50.0, 50.0), touching.arriving!!.fromM, 0.5)
        assertEquals(hypot(50.0, 50.0), touching.leaving!!.fromM, 0.5)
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
        listOf(50.0 to 1f, 125.0 to (1 + muted) / 2, 160.0 to muted).forEach { (m, keep) -> assertEquals(keep, line.keepAt(m), 1e-6f) }
        assertEquals(listOf(255, 255, 255, 204, 153), listOf(50.0, 125.0, 145.0, 160.0, 170.0).map { line.alphaAt(it) })
    }

    @Test fun `a trip with fixes far apart still fades over the fade's own distances`() {
        val fade = TravelFade(fromM = 100.0, toM = 200.0)

        val line = touchingLines(listOf(leaving(north(0.0, 300.0))), dark = true, fade).single()

        assertEquals(1f, line.keepAt(50.0), 1e-6f)
        assertEquals((1 + mutedKeep(dark = true)) / 2, line.keepAt(125.0), 1e-6f)
        assertEquals(listOf(255, 255, 153, 0), listOf(50.0, 125.0, 170.0, 250.0).map { line.alphaAt(it) })
    }

    @Test fun `a trip that turns back toward the stay keeps fading by the way it went`() {
        val fade = TravelFade(fromM = 100.0, toM = 200.0)

        val line = touchingLines(listOf(leaving(north(0.0, 100.0, 150.0, 170.0, 140.0))), dark = true, fade).single()

        assertEquals(102, line.alphaOfLegAt(fix = line.positions.size - 1, northM = 160.0))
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

    /** The leg of a line running north from [CENTER] that passes [meters] north of it, by the fix it arrives at. */
    private fun CasedLine.legAt(meters: Double): Int {
        val north = positions.map { flatMeters(CENTER, it) }
        return (1 until positions.size).first { meters > north[it - 1] && meters < north[it] }
    }

    private fun CasedLine.keepAt(meters: Double): Float = keep(legAt(meters))

    private fun CasedLine.alphaAt(meters: Double): Int = color(legAt(meters)) ushr 24

    /** The alpha of the leg arriving at or before [fix] that passes [northM], searching back from [fix]. */
    private fun CasedLine.alphaOfLegAt(fix: Int, northM: Double): Int {
        val north = positions.map { flatMeters(CENTER, it) }
        val leg = (fix downTo 1).first { northM < north[it - 1] && northM > north[it] }
        return color(leg) ushr 24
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
