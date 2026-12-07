package io.github.valeronm.breadcrumb.ui.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SharedDayTest {

    private val today = LocalDate.of(2026, 1, 20)
    private val earlier = today.minusDays(5)
    private val other = today.minusDays(9)

    @Test fun `a map opens on the day the list was left on`() {
        val shared = SharedDay(today)
        shared.list.read = { earlier }

        shared.leaveList()

        assertEquals(earlier, shared.day)
    }

    @Test fun `a list that cannot say its day leaves the shared day as it was`() {
        val shared = SharedDay(today)
        shared.list.read = { null }

        shared.leaveList()

        assertEquals(today, shared.day)
    }

    @Test fun `the list scrolls on return to a day a map moved to`() {
        val shared = SharedDay(today)
        shared.list.read = { earlier }
        shared.leaveList()

        shared.day = other

        assertEquals(other, shared.returnToList())
    }

    @Test fun `the list keeps its place on return when no map moved the day`() {
        val shared = SharedDay(today)
        shared.list.read = { earlier }
        shared.leaveList()

        assertNull(shared.returnToList())
    }

    @Test fun `a fresh list stays at its top on today`() {
        assertNull(SharedDay(today).returnToList())
    }

    @Test fun `a return scrolls the list once, not again on the next return`() {
        val shared = SharedDay(today)
        shared.day = other
        shared.returnToList()

        assertNull(shared.returnToList())
    }
}
