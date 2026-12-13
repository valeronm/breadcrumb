package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.valeronm.breadcrumb.ui.map.rememberKeptMap
import io.github.valeronm.breadcrumb.ui.timeline.SharedDay
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class MapTabStateTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var mapTab: MapTabState

    @Test fun `opening a stay on the Map tab closes the trip open there`() {
        compose.setContent {
            val map = rememberKeptMap()
            mapTab = remember { MapTabState(map, SharedDay(LocalDate.of(2026, 1, 20))) }
        }
        mapTab.openTrip(TripSelection(trackId = 1, whole = false))

        mapTab.openStay(afterTrackId = 1)

        assertNull(mapTab.selection)
    }
}
