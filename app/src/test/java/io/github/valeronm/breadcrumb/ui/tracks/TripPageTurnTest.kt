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

    @Test fun `a part of a combined trip turns among its trip's parts`() {
        val first = track(id = 1, startedAt = 0, endedAt = 60_000)
        val second = track(id = 2, startedAt = 60_000, endedAt = 120_000)
        val part = TripSelection(trackId = 2, whole = false)
        val tripDay = TripPage(TripSelection(trackId = 1, whole = true), day)
        compose.setContent { turn = rememberTripTurn(listOf(tripDay), listOf(second, first), part) }
        compose.waitForIdle()

        assertEquals(listOf(1L, 2L), turn?.pages?.map { it.selection.trackId })
        assertEquals(part, turn?.let { it.pages[it.index].selection })
    }

    private fun track(id: Long, startedAt: Long, endedAt: Long) = TrackSummary(
        id = id, activityType = "walking", startedAt = startedAt, endedAt = endedAt,
        distanceMeters = 0.0, pointCount = 2, ignoredCount = 0, source = "recorded",
        startPlaceId = null, endPlaceId = null, hidesStayBefore = false, hidesStayAfter = false,
    )
}
