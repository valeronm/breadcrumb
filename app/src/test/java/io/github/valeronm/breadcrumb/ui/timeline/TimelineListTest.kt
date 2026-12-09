package io.github.valeronm.breadcrumb.ui.timeline

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class TimelineListTest {

    @get:Rule
    val compose = createComposeRule()

    private val actions = TimelineRowActions(
        onOpen = {},
        onOpenTrip = {},
        onDelete = {},
        onReplay = null,
        onShowStay = {},
        onMerge = {},
        onHide = {},
        onOpenStay = {},
        onOpenGap = {},
    )

    private fun stay(day: Int, index: Int): TimelineItem.StayItem {
        val start = DAYS[day].atStartOfDay(timelineZone()).toInstant().toEpochMilli() + (8 + index) * HOUR
        return TimelineItem.StayItem(
            stay = StayDeriver.Stay(start = start, end = start + HOUR / 2, afterTrackId = day * 100L + index, clusterId = 0),
            place = PlaceResolver.ResolvedStay(
                place = Place(id = 1, label = nameOf(day, index), lat = ORIGIN.lat, lon = ORIGIN.lon, createdAt = 0, radiusM = 60.0),
                visitCount = 1,
                centroid = ORIGIN,
                radiusM = 60.0,
            ),
            swipe = null,
        )
    }

    private fun nameOf(day: Int, index: Int) = "Day $day stay $index"

    /** Newest first, as the timeline arrives. */
    private val items: List<TimelineItem> = DAYS.indices.flatMap { day -> (0 until STAYS).map { stay(day, it) } }.asReversed()

    private val viewedDay = TimelineViewedDay()

    private fun list(jump: TimelineJump) {
        compose.setContent {
            AppTestTheme {
                TimelineListPage(
                    items = items,
                    actions = actions,
                    onShareDay = {},
                    jump = jump,
                    onJumpShown = {},
                    viewedDay = viewedDay,
                    onOpenJourney = {},
                    awayDays = emptyMap(),
                )
            }
        }
    }

    @Test fun `a jump to a row lands it just below the pinned date`() {
        val target = stay(day = 1, index = 3)

        list(TimelineJump.Visit(target.stay))

        val top = compose.onNode(hasScrollAction()).getBoundsInRoot().top
        val row = compose.onNodeWithText(nameOf(1, 3)).getBoundsInRoot()
        // The pinned heading is the day's 48 dp date line alone; the row's title sits within its row.
        assertTrue(row.top >= top + 48.dp)
        assertTrue(row.top < top + 48.dp + 32.dp)
        compose.onAllNodesWithText(nameOf(1, 4)).fetchSemanticsNodes().forEach {
            assertTrue(it.boundsInRoot.bottom <= (top + 48.dp).value)
        }
    }

    @Test fun `a day's stop lands on its date, with none of the day after it above`() {
        list(TimelineJump.Day(DAYS[0]))

        assertEquals(DAYS[0], viewedDay.read())
        val top = compose.onNode(hasScrollAction()).getBoundsInRoot().top
        compose.onAllNodesWithText(nameOf(1, 0)).fetchSemanticsNodes().forEach {
            assertTrue(it.boundsInRoot.bottom <= top.value)
        }
        assertTrue(compose.onNodeWithText(nameOf(0, STAYS - 1)).getBoundsInRoot().top >= top + 48.dp)
    }

    private companion object {
        val DAYS: List<LocalDate> = listOf(LocalDate.of(2021, 3, 2), LocalDate.of(2021, 3, 3), LocalDate.of(2021, 3, 4))
        const val STAYS = 8
        const val HOUR = 3_600_000L
        val ORIGIN = Coordinate(lat = 1.0, lon = -2.0)
    }
}
