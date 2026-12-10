package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.ui.maptab.TripPage
import io.github.valeronm.breadcrumb.ui.maptab.TripSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class TripPageDayTest {

    private val day = LocalDate.of(2026, 1, 20)
    private val nextDay = day.plusDays(1)
    private val opened = TripSelection(1, whole = false)
    private val sameDay = TripSelection(2, whole = false)
    private val otherDay = TripSelection(3, whole = false)
    private val pages = listOf(TripPage(opened, day), TripPage(sameDay, day), TripPage(otherDay, nextDay))

    @Test fun `a page closed on another day hands that day on`() {
        assertEquals(nextDay, dayLeftOn(pages, opened, shown = otherDay))
    }

    @Test fun `a page closed back on the opened trip hands no day on`() {
        assertNull(dayLeftOn(pages, opened, shown = opened))
    }

    @Test fun `a page closed on another trip of the opened trip's day hands no day on`() {
        assertNull(dayLeftOn(pages, opened, shown = sameDay))
    }

    @Test fun `a page whose opened trip is gone hands no day on`() {
        assertNull(dayLeftOn(pages.drop(1), opened, shown = otherDay))
    }

    @Test fun `a lone page hands no day on`() {
        assertNull(dayLeftOn(emptyList(), opened, shown = opened))
    }
}
