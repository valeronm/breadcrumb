package io.github.valeronm.breadcrumb.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeTabTest {

    @Test fun `the map layout shows the map in place of recording and the timeline`() {
        assertEquals(listOf(HomeTab.MAP, HomeTab.PLACES, HomeTab.INSIGHTS), homeTabs(mapLayout = true))
    }

    @Test fun `the classic layout has no map tab`() {
        assertEquals(listOf(HomeTab.RECORD, HomeTab.TIMELINE, HomeTab.PLACES, HomeTab.INSIGHTS), homeTabs(mapLayout = false))
    }

    @Test fun `a tab the layout hides gives way to the layout's first`() {
        assertEquals(HomeTab.MAP, shownTab(HomeTab.RECORD, mapLayout = true))
        assertEquals(HomeTab.RECORD, shownTab(HomeTab.MAP, mapLayout = false))
        assertEquals(HomeTab.PLACES, shownTab(HomeTab.PLACES, mapLayout = true))
    }

    @Test fun `a jump to the days lands on the map in the map layout`() {
        assertEquals(HomeTab.MAP, timelineTab(mapLayout = true))
        assertEquals(HomeTab.TIMELINE, timelineTab(mapLayout = false))
    }

    @Test fun `the recorder is watched on the map in the map layout`() {
        assertEquals(HomeTab.MAP, recordingTab(mapLayout = true))
        assertEquals(HomeTab.RECORD, recordingTab(mapLayout = false))
    }
}
