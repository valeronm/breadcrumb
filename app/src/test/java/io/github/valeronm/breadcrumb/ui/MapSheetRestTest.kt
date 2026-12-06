package io.github.valeronm.breadcrumb.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MapSheetRestTest {

    @get:Rule
    val compose = createComposeRule()

    private var size by mutableStateOf<SheetSize>(STOPS)
    private var away by mutableStateOf(false)
    private val tops = mutableListOf<Float>()

    private fun page(rest: () -> SheetRest?) {
        compose.setContent {
            AppTheme {
                if (!away) {
                    MapSheetPage(
                        topBar = {},
                        subject = "day",
                        size = size,
                        rest = rest(),
                        peek = { Text("peek of $it", Modifier.onGloballyPositioned { at -> tops += at.positionInRoot().y }) },
                        raised = { _, _ -> Box(Modifier.height(4000.dp)) },
                        map = { _, _, _ -> },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun peekTop() = compose.onNodeWithText("peek of ", substring = true).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun `a sheet with stops keeps where it is headed in its rest`() {
        val rest = SheetRest()
        page { rest }
        assertEquals(SheetStop.Lowered, rest[STOPS])

        compose.expandSheet()
        assertEquals(SheetStop.Half, rest[STOPS])

        compose.expandSheet()
        assertEquals(SheetStop.Raised, rest[STOPS])
    }

    @Test
    fun `a sheet with stops back in composition opens at the top its rest holds, with no way there`() {
        val rest = SheetRest()
        page { rest }
        compose.expandSheet()
        compose.expandSheet()
        val raised = peekTop()
        val page = compose.pageHeight()

        away = true
        compose.waitForIdle()
        tops.clear()
        away = false
        compose.waitForIdle()

        assertEquals(raised, peekTop(), 1f)
        assertTrue("the peek came by $tops to $raised", tops.isNotEmpty() && tops.all { it >= page || it <= raised + 1f })
    }

    @Test
    fun `a sheet turned to its stops goes to the stop its rest holds for them`() {
        val rest = SheetRest().apply { this[STOPS] = SheetStop.Half }
        size = SheetSize.Wraps
        page { rest }
        assertEquals(SheetStop.Lowered, rest[SheetSize.Wraps])

        size = STOPS
        compose.waitForIdle()

        assertEquals(SheetStop.Half, rest[STOPS])
        compose.collapseSheet()
        assertEquals(SheetStop.Lowered, rest[STOPS])
    }

    private companion object {
        val STOPS = SheetSize.Stops(halfShare = 0.5f)
    }
}
