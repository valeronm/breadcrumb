package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class DayPagerTest {

    @get:Rule
    val compose = createComposeRule()

    private var day by mutableStateOf(LocalDate.MIN)
    private var turned: LocalDate? = null
    private var tapped = false

    private val today: LocalDate get() = LocalDate.now(timelineZone())

    private fun pager(start: LocalDate, direction: LayoutDirection = LayoutDirection.Ltr, rows: Int = ROWS) {
        day = start
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                DayPager(
                    day,
                    onTurn = {
                        turned = it
                        day = it
                    },
                    modifier = Modifier.fillMaxSize().testTag(PAGER),
                ) { pageDay ->
                    Column {
                        Text("Day $pageDay")
                        LazyColumn {
                            items(rows) { row ->
                                Text("Row $row", Modifier.fillMaxWidth().clickable { tapped = true }.padding(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun swipe(gesture: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithTag(PAGER).performTouchInput(gesture)
        compose.waitForIdle()
    }

    @Test
    fun `a swipe toward the start turns to the next day`() {
        pager(today.minusDays(3))

        swipe { swipeLeft() }

        assertEquals(today.minusDays(2), turned)
        compose.onNodeWithText("Day ${today.minusDays(2)}").assertIsDisplayed()
        assertEquals(false, tapped)
    }

    @Test
    fun `a swipe turns the day as it is let go, not once the page settles`() {
        pager(today.minusDays(3))
        compose.mainClock.autoAdvance = false

        compose.onNodeWithTag(PAGER).performTouchInput { swipeLeft(startX = centerX, endX = centerX - width / 4f, durationMillis = 50) }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()

        assertEquals(today.minusDays(2), turned)
        assertTrue(compose.onNodeWithText("Day ${today.minusDays(2)}").getBoundsInRoot().left > 0.dp)
    }

    @Test
    fun `a swipe toward the end turns to the day before`() {
        pager(today.minusDays(3))

        swipe { swipeRight() }

        assertEquals(today.minusDays(4), turned)
    }

    @Test
    fun `today turns back but not ahead`() {
        pager(today)

        swipe { swipeLeft() }
        assertNull(turned)

        swipe { swipeRight() }
        assertEquals(today.minusDays(1), turned)
    }

    @Test
    fun `a short slow drag leaves the day`() {
        pager(today.minusDays(3))

        swipe { swipeLeft(startX = centerX, endX = centerX - width / 10f, durationMillis = 1_000) }

        assertNull(turned)
        compose.onNodeWithText("Day ${today.minusDays(3)}").assertIsDisplayed()
    }

    @Test
    fun `a right-to-left layout mirrors the directions`() {
        pager(today.minusDays(3), LayoutDirection.Rtl)

        swipe { swipeRight() }

        assertEquals(today.minusDays(2), turned)
    }

    @Test
    fun `a short day sits at the top of its page`() {
        pager(today.minusDays(3), rows = 1)

        val pagerTop = compose.onNodeWithTag(PAGER).getBoundsInRoot().top
        val dayTop = compose.onNodeWithText("Day ${today.minusDays(3)}").getBoundsInRoot().top
        assertEquals(pagerTop, dayTop)
    }

    @Test
    fun `a day set from outside turns the pager to it`() {
        pager(today.minusDays(3))

        day = today.minusDays(4)
        compose.waitForIdle()
        compose.onNodeWithText("Day ${today.minusDays(4)}").assertIsDisplayed()

        day = today.minusDays(40)
        compose.waitForIdle()
        compose.onNodeWithText("Day ${today.minusDays(40)}").assertIsDisplayed()
    }

    private companion object {
        const val PAGER = "pager"
        const val ROWS = 30
    }
}
