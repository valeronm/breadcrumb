package io.github.valeronm.breadcrumb.ui

import android.content.Context
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.ui.map.rememberKeptMap
import io.github.valeronm.breadcrumb.ui.maptab.MapTabState
import io.github.valeronm.breadcrumb.ui.maptab.TripPage
import io.github.valeronm.breadcrumb.ui.maptab.TripSelection
import io.github.valeronm.breadcrumb.ui.timeline.SharedDay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class HomeTabChoiceTest {

    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.of(2026, 1, 20)
    private val earlier = today.minusDays(5)
    private val shared = SharedDay(today)
    private lateinit var mapTab: MapTabState
    private lateinit var tabs: HomeTabChoice
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun showMapTab() = DebugTools.setEnabled(context, true)

    @After fun hideMapTab() = DebugTools.setEnabled(context, false)

    private fun app() {
        compose.setContent {
            val map = rememberKeptMap()
            mapTab = remember { MapTabState(map, shared) }
            tabs = remember { HomeTabChoice(shared, mapTab) }
        }
    }

    @Test fun `the Map tab opens on the day the Timeline's list was left on`() {
        app()
        tabs.select(HomeTab.TIMELINE)
        shared.list.read = { earlier }

        tabs.select(HomeTab.MAP)

        assertEquals(earlier, mapTab.day)
    }

    @Test fun `re-tapping the Timeline leaves the shared day where it was`() {
        app()
        tabs.select(HomeTab.TIMELINE)
        shared.list.read = { earlier }

        tabs.select(HomeTab.TIMELINE)

        assertEquals(today, shared.day)
    }

    @Test fun `a trip left open on the Map tab closes when the Timeline moved the day`() {
        app()
        tabs.select(HomeTab.MAP)
        mapTab.openTrip(TripSelection(trackId = 1, whole = false))
        tabs.select(HomeTab.TIMELINE)
        shared.list.read = { earlier }

        tabs.select(HomeTab.MAP)

        assertNull(mapTab.selection)
    }

    @Test fun `a stay left open on the Map tab closes when the Timeline moved the day`() {
        app()
        tabs.select(HomeTab.MAP)
        mapTab.openStay(afterTrackId = 1)
        tabs.select(HomeTab.TIMELINE)
        shared.list.read = { earlier }

        tabs.select(HomeTab.MAP)

        assertNull(mapTab.opened)
    }

    @Test fun `opening a stay on the Map tab closes the trip open there`() {
        app()
        tabs.select(HomeTab.MAP)
        mapTab.openTrip(TripSelection(trackId = 1, whole = false))

        mapTab.openStay(afterTrackId = 1)

        assertNull(mapTab.selection)
    }

    @Test fun `a trip turned to on the Map tab is still open when the tab is returned to`() {
        app()
        val trip = TripSelection(trackId = 1, whole = false)
        tabs.select(HomeTab.MAP)
        mapTab.turnTo(TripPage(trip, earlier))
        tabs.select(HomeTab.TIMELINE)

        tabs.select(HomeTab.MAP)

        assertEquals(trip, mapTab.selection)
    }
}
