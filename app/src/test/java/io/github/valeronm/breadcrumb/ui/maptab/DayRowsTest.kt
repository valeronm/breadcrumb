package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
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

    private val context: Context get() = ApplicationProvider.getApplicationContext()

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

    private fun rows(items: List<TimelineItem>, today: Boolean, standIn: (@Composable () -> Unit)? = null) {
        compose.setContent {
            AppTestTheme { DayRows(items, today, standIn, actions, endPadding = 16.dp) {} }
        }
    }

    @Test fun `a history with nothing to show yet stands in for today's empty day`() {
        rows(emptyList(), today = true, standIn = { Text("Restore") })

        compose.onNodeWithText("Restore").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.timeline_map_empty_day)).assertDoesNotExist()
    }

    @Test fun `an empty day already over says it is empty`() {
        rows(emptyList(), today = false, standIn = { Text("Restore") })

        compose.onNodeWithText("Restore").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.timeline_map_empty_day)).assertIsDisplayed()
    }

    @Test fun `a day with rows shows them`() {
        rows(listOf(stay()), today = true, standIn = { Text("Restore") })

        compose.onNodeWithText("Home").assertIsDisplayed()
        compose.onNodeWithText("Restore").assertDoesNotExist()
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
