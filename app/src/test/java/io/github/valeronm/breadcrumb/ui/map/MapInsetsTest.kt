package io.github.valeronm.breadcrumb.ui.map

import org.junit.Assert.assertEquals
import org.junit.Test

class MapInsetsTest {

    @Test
    fun `the compass sits below a corner covered further down than the top`() {
        assertEquals(300, MapInsets(top = 100, bottom = 0, topEnd = 300).compassTop())
    }

    @Test
    fun `the compass sits on the top when nothing covers its corner further down`() {
        assertEquals(100, MapInsets(top = 100, bottom = 0).compassTop())
    }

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

    @Test
    fun `a cover told no lowered height keeps the credit on the sheet's edge`() {
        val cover = MapCover().apply {
            mapBottom = 1000f
            sheetTop = 1000f - HALF
        }
        assertEquals(HALF, cover.insets().lowered)
    }

    @Test
    fun `a cover told its lowered height leaves the credit there under a risen sheet`() {
        val cover = MapCover().apply {
            mapBottom = 1000f
            sheetTop = 1000f - HALF
            loweredPx = LOWERED
        }
        assertEquals(LOWERED, cover.insets().lowered)
    }

    private companion object {
        const val LOWERED = 200
        const val HALF = 900
        const val CREDIT = 40
    }
}
