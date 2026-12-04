package io.github.valeronm.breadcrumb.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawnDayTest {

    @Test
    fun `a day still loading leaves the last loaded day drawn`() {
        assertEquals(DrawnDay("monday", complete = true), drawnDay(last = "monday", current = "tuesday, half loaded", ready = false))
    }

    @Test
    fun `a loaded day replaces the last one`() {
        assertEquals(DrawnDay("tuesday", complete = true), drawnDay(last = "monday", current = "tuesday", ready = true))
    }

    @Test
    fun `the first day draws as it loads, with nothing before it to hold`() {
        assertEquals(DrawnDay("monday, half", complete = false), drawnDay(last = null, current = "monday, half", ready = false))
    }
}
