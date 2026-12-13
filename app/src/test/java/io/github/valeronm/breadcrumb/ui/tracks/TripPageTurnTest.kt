package io.github.valeronm.breadcrumb.ui.tracks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.ui.maptab.TripPage
import io.github.valeronm.breadcrumb.ui.maptab.TripSelection
import io.github.valeronm.breadcrumb.ui.maptab.TripTurn
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class TripPageTurnTest {

    @get:Rule
    val compose = createComposeRule()

    private val opened = TripSelection(trackId = 7, whole = false)
    private val day = LocalDate.of(2000, 1, 3)

    private var pages by mutableStateOf(listOf(TripPage(opened, day)))
    private val tracks = emptyList<TrackSummary>()
    private var turn: TripTurn? = null

    @Test fun `a trip that leaves the pages and the tracks keeps its turn on the day it was on`() {
        compose.setContent { turn = rememberTripTurn(pages, tracks, opened) }
        compose.waitForIdle()

        pages = emptyList()
        compose.waitForIdle()

        assertEquals(listOf(TripPage(opened, day)), turn?.near)
    }
}
