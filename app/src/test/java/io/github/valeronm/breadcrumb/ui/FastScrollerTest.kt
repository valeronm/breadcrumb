package io.github.valeronm.breadcrumb.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FastScrollerTest {

    @get:Rule
    val compose = createComposeRule()

    private val list = LazyListState()
    private var parentDragged = false

    private fun scroller() {
        compose.setContent {
            AppTestTheme {
                Box(Modifier.fillMaxSize().draggable(rememberDraggableState { }, Orientation.Vertical, onDragStarted = { parentDragged = true })) {
                    LazyColumn(Modifier.fillMaxSize().testTag(LIST), list) {
                        items(ROWS) { Text("Row $it", Modifier.padding(16.dp)) }
                    }
                    FastScroller(list, List(ROWS) { ScrollStop(it, it) }, HANDLE) { "Row $it" }
                }
            }
        }
        // The handle shows while the list scrolls, and fades a while after.
        compose.onNodeWithTag(LIST).performTouchInput { swipeUp() }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(200)
    }

    @Test
    fun `a finger resting on the handle mid-drag keeps the drag from the sheet`() {
        scroller()
        val before = list.firstVisibleItemIndex

        compose.onNodeWithContentDescription(HANDLE).performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, 20f)) }
            repeat(3) { moveBy(Offset.Zero) }
            repeat(5) { moveBy(Offset(0f, 20f)) }
            up()
        }
        compose.mainClock.advanceTimeBy(100)

        assertFalse(parentDragged)
        assertTrue(list.firstVisibleItemIndex > before)
    }

    private companion object {
        const val LIST = "list"
        const val HANDLE = "Scroll"
        const val ROWS = 200
    }
}
