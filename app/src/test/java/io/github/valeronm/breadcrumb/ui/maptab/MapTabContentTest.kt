package io.github.valeronm.breadcrumb.ui.maptab

import io.github.valeronm.breadcrumb.domain.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class MapTabContentTest {

    @Test fun `the frame is the day's lines and places, not every place`() {
        val frame = mapTabFrame(listOf(A), listOf(B), allPlaces = listOf(C), opening = true)
        assertEquals(listOf(A, B), frame)
    }

    @Test fun `a page opening on an empty day frames every place`() {
        assertEquals(listOf(C), mapTabFrame(emptyList(), emptyList(), listOf(C), opening = true))
    }

    @Test fun `an empty day reached later frames nothing`() {
        assertEquals(emptyList<Coordinate>(), mapTabFrame(emptyList(), emptyList(), listOf(C), opening = false))
    }

    @Test fun `the first day framed is still the opening`() {
        assertEquals(MapFraming(DAY, pastOpening = false), MapFraming().framed(DAY, 0))
    }

    @Test fun `framing the same day again changes nothing`() {
        val framing = MapFraming().framed(DAY, 0)
        assertEquals(framing, framing.framed(DAY, 0))
    }

    @Test fun `a home request frames the shown day again`() {
        val framing = MapFraming().framed(DAY, 0)
        val home = framing.framed(DAY, home = 1)
        assertEquals(MapFraming(DAY, pastOpening = false, home = 1), home)
    }

    @Test fun `a home request already framed changes nothing`() {
        val home = MapFraming().framed(DAY, 0).framed(DAY, home = 1)
        assertEquals(home, home.framed(DAY, home = 1))
    }

    @Test fun `framing another day ends the opening, even back on the first`() {
        val moved = MapFraming().framed(DAY, 0).framed(DAY.minusDays(1), 0)
        assertEquals(MapFraming(DAY.minusDays(1), pastOpening = true), moved)
        assertEquals(MapFraming(DAY, pastOpening = true), moved.framed(DAY, 0))
    }

    private companion object {
        val DAY: LocalDate = LocalDate.of(2000, 1, 2)
        val A = Coordinate(1.0, -2.0)
        val B = Coordinate(1.1, -2.0)
        val C = Coordinate(1.2, -2.0)
    }
}
