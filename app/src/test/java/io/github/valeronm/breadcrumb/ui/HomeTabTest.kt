package io.github.valeronm.breadcrumb.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTabTest {

    @Test fun `the map tab shows only with debug tools on`() {
        assertFalse(HomeTab.MAP in homeTabs(debugTools = false))
        assertTrue(HomeTab.MAP in homeTabs(debugTools = true))
    }

    @Test fun `the map tab sits second`() {
        assertEquals(HomeTab.MAP, homeTabs(debugTools = true)[1])
    }

    @Test fun `turning debug tools off on the map tab lands on the timeline`() {
        assertEquals(HomeTab.TIMELINE, shownTab(HomeTab.MAP, debugTools = false))
        assertEquals(HomeTab.MAP, shownTab(HomeTab.MAP, debugTools = true))
        assertEquals(HomeTab.PLACES, shownTab(HomeTab.PLACES, debugTools = false))
    }
}
