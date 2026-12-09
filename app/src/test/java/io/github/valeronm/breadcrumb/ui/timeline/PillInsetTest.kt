package io.github.valeronm.breadcrumb.ui.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PillInsetTest {

    private fun insideLeftEnd(height: Float, x: Float, y: Float): Boolean {
        val radius = height / 2
        return x >= radius || hypot(radius - x, radius - y) <= radius + 0.01f
    }

    @Test fun `the content's top corner sits within the rounded end however many lines it holds`() {
        for (height in listOf(36f, 58f, 80f, 102f, 146f)) {
            val inset = pillContentInset(height, vertical = 8f)
            assertTrue("height $height", insideLeftEnd(height, inset, 8f))
            assertTrue("height $height", insideLeftEnd(height, inset, height - 8f))
        }
    }

    @Test fun `the inset is the least that clears the curve`() {
        val inset = pillContentInset(height = 102f, vertical = 8f)

        assertEquals(51f, hypot(51f - inset, 51f - 8f), 0.01f)
    }
}
