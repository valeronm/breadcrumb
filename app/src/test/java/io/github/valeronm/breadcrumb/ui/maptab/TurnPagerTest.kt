package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TurnPagerTest {

    @get:Rule
    val compose = createComposeRule()

    private var index by mutableIntStateOf(0)

    private fun pager(start: Int, count: Int, ahead: Int = 0) {
        index = start
        compose.setContent {
            TurnPager(index, count, onTurn = { index = it }, Modifier.fillMaxSize().testTag(PAGER), ahead = ahead) { Text("Page $it") }
        }
    }

    @Test
    fun `the pages either side of the shown one are composed ahead of a swipe`() {
        pager(start = 2, count = 5, ahead = 1)

        compose.onNodeWithText("Page 2").assertIsDisplayed()
        compose.onNodeWithText("Page 1").assertExists().assertIsNotDisplayed()
        compose.onNodeWithText("Page 3").assertExists().assertIsNotDisplayed()
        compose.onNodeWithText("Page 4").assertDoesNotExist()
    }

    @Test
    fun `a pager handed another list of pages shows the one asked for, not the place it was at`() {
        var count by mutableIntStateOf(5)
        var list by mutableIntStateOf(0)
        index = 3
        compose.setContent {
            TurnPager(index, count, onTurn = { index = it }, Modifier.fillMaxSize().testTag(PAGER), listKey = list) { Text("List $list page $it") }
        }

        list = 1
        count = 2
        index = 0
        compose.waitForIdle()

        assertEquals(0, index)
        compose.onNodeWithText("List 1 page 0").assertIsDisplayed()
    }

    @Test
    fun `the last page turns back but not ahead`() {
        pager(start = 2, count = 3)

        compose.onNodeWithTag(PAGER).performTouchInput { swipeLeft() }
        compose.waitForIdle()

        assertEquals(2, index)
    }

    @Test
    fun `a drag on a row scrolling sideways inside a page leaves the page`() {
        index = 1
        compose.setContent {
            TurnPager(index, count = 3, onTurn = { index = it }, Modifier.fillMaxSize().testTag(PAGER)) {
                Row(Modifier.keepsSidewaysScroll().fillMaxWidth().testTag("$ROW$it").horizontalScroll(rememberScrollState())) { Text("Page $it") }
            }
        }

        compose.onNodeWithTag("${ROW}1").performTouchInput { swipeLeft() }
        compose.waitForIdle()

        assertEquals(1, index)
        compose.onNodeWithText("Page 1").assertIsDisplayed()
    }

    @Test
    fun `a pager back in composition shows the page set while it was away`() {
        var away by mutableStateOf(false)
        index = 1
        compose.setContent {
            val kept = rememberSaveableStateHolder()
            if (!away) {
                kept.SaveableStateProvider("pager") {
                    TurnPager(index, count = 5, onTurn = { index = it }, Modifier.fillMaxSize()) { Text("Page $it") }
                }
            }
        }
        compose.waitForIdle()

        away = true
        compose.waitForIdle()
        index = 3
        away = false
        compose.waitForIdle()

        assertEquals(3, index)
        compose.onNodeWithText("Page 3").assertIsDisplayed()
    }

    private companion object {
        const val PAGER = "pager"
        const val ROW = "row"
    }
}
