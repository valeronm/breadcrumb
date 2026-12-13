package io.github.valeronm.breadcrumb.ui.maptab

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class DayShownTest {

    @Test fun `a history with rows shows the chosen day`() {
        assertEquals(CHOSEN, dayShown(CHOSEN, hasRows = true, today = TODAY))
    }

    @Test fun `a restore started on a past day shows today, where its progress is`() {
        assertEquals(TODAY, dayShown(CHOSEN, hasRows = false, today = TODAY))
    }

    private companion object {
        val TODAY: LocalDate = LocalDate.of(2000, 1, 10)
        val CHOSEN: LocalDate = LocalDate.of(2000, 1, 3)
    }
}
