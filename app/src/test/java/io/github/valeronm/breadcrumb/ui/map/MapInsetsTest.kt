package io.github.valeronm.breadcrumb.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test

class MapInsetsTest {

    @Test
    fun `over a lowered sheet the legend sits on the credit`() {
        assertEquals(LOWERED + CREDIT, MapInsets(top = 0, bottom = LOWERED, lowered = LOWERED).aboveCredit(CREDIT))
    }

    @Test
    fun `a sheet risen past the credit carries the legend on its edge`() {
        assertEquals(HALF, MapInsets(top = 0, bottom = HALF, lowered = LOWERED).aboveCredit(CREDIT))
    }

    @Test
    fun `a sheet risen less than the credit's height leaves the legend on the credit`() {
        val bottom = LOWERED + CREDIT / 2
        assertEquals(LOWERED + CREDIT, MapInsets(top = 0, bottom = bottom, lowered = LOWERED).aboveCredit(CREDIT))
    }

    @Test
    fun `a map no sheet moves over keeps its credit on what covers it`() {
        assertEquals(LOWERED + CREDIT, MapInsets(top = 0, bottom = LOWERED).aboveCredit(CREDIT))
    }

    private companion object {
        const val LOWERED = 200
        const val HALF = 900
        const val CREDIT = 40
    }
}
