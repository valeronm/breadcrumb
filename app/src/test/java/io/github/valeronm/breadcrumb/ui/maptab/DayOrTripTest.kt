package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DayOrTripTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the day's rows are where they were scrolled to when the trip opened over them closes`() {
        var trip by mutableStateOf<String?>(null)
        compose.setContent {
            DayOrTrip(
                trip = trip,
                day = {
                    LazyColumn(Modifier.testTag("rows").height(200.dp), rememberLazyListState()) {
                        items(100) { Text("row $it", Modifier.height(48.dp)) }
                    }
                },
            ) { Text("rows of $it") }
        }
        compose.onNodeWithTag("rows").performScrollToIndex(50)

        trip = "trip"
        compose.onNodeWithText("rows of trip").assertIsDisplayed()
        trip = null

        compose.onNodeWithText("row 50").assertIsDisplayed()
    }
}
