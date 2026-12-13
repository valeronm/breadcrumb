package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.timeline.TimelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class DayRowsTest {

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

    private fun rows(items: List<TimelineItem>, today: Boolean) {
        compose.setContent {
            AppTestTheme { DayRows(items, today, actions, endPadding = 16.dp, openEnd = { Text("Open end") }) {} }
        }
    }

    @Test fun `today ends on its open end`() {
        rows(listOf(stay()), today = true)

        compose.onNodeWithText("Open end").assertIsDisplayed()
    }

    @Test fun `a day already over has no open end`() {
        rows(listOf(stay()), today = false)

        compose.onNodeWithText("Open end").assertDoesNotExist()
    }

    @Test fun `today with nothing recorded yet still shows its open end`() {
        rows(emptyList(), today = true)

        compose.onNodeWithText("Open end").assertIsDisplayed()
    }

    private fun stay(): TimelineItem.StayItem {
        val start = LocalDate.of(2021, 3, 4).atStartOfDay(timelineZone()).toInstant().toEpochMilli()
        return TimelineItem.StayItem(
            stay = StayDeriver.Stay(start = start, end = null, afterTrackId = start, clusterId = 0),
            place = PlaceResolver.ResolvedStay(
                place = Place(id = 1, label = "Home", lat = ORIGIN.lat, lon = ORIGIN.lon, createdAt = 0, radiusM = 60.0),
                visitCount = 1,
                centroid = ORIGIN,
                radiusM = 150.0,
            ),
            zone = timelineZone(),
        )
    }

    private companion object {
        val ORIGIN = Coordinate(lat = 1.0, lon = -2.0)
    }
}
