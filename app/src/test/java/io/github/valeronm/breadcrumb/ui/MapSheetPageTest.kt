package io.github.valeronm.breadcrumb.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MapSheetPageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a page whose subject arrives after its first frame opens lowered`() {
        var subject by mutableStateOf<String?>(null)
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = subject,
                    peek = { Text("peek of $it") },
                    raised = { Text("raised for $it") },
                    map = { _, _, _ -> },
                )
            }
        }

        subject = "trip"

        compose.onNodeWithText("peek of trip").assertIsDisplayed()
        compose.onNodeWithText("raised for trip").assertIsNotDisplayed()
    }

    @Test
    fun `a page that opens with nothing raised stays lowered when raised rows appear`() {
        var rows by mutableStateOf(false)
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "gap",
                    peek = { Text("peek of $it") },
                    raised = { if (rows) Text("raised for $it") },
                    map = { _, _, _ -> },
                )
            }
        }

        rows = true

        compose.onNodeWithText("peek of gap").assertIsDisplayed()
        compose.onNodeWithText("raised for gap").assertIsNotDisplayed()
    }

    @Test
    fun `a page reports the height its lowered sheet covers`() {
        var lowered = 0
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    onRestingHeight = { lowered = it },
                    peek = { Text("peek of $it") },
                    raised = { Text("raised for $it") },
                    map = { _, _, _ -> },
                )
            }
        }

        compose.waitForIdle()

        assertTrue("lowered height $lowered", lowered > 0)
    }

    @Test
    fun `the lowered height counts the bottom inset`() {
        var inset by mutableStateOf(WindowInsets(bottom = 0))
        var lowered = 0
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    bottomInset = inset,
                    onRestingHeight = { lowered = it },
                    peek = { Text("peek of $it") },
                    raised = { Text("raised for $it") },
                    map = { _, _, _ -> },
                )
            }
        }
        compose.waitForIdle()
        val bare = lowered

        inset = WindowInsets(bottom = 48)
        compose.waitForIdle()

        assertEquals(bare + 48, lowered)
    }

    @Test
    fun `the map is told what the top inset covers`() {
        var covered = -1
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    topInset = WindowInsets(top = 48),
                    peek = { Text("peek of $it") },
                    raised = { Text("raised for $it") },
                    map = { _, _, obscured -> covered = obscured().top },
                )
            }
        }

        compose.waitForIdle()

        assertEquals(48, covered)
    }

    @Test
    fun `a raised sheet takes no more than its share of the page`() {
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    raisedShare = 0.5f,
                    peek = { Text("peek of $it") },
                    raised = { Box(Modifier.height(4000.dp)) },
                    map = { _, _, _ -> },
                )
            }
        }

        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)).performSemanticsAction(SemanticsActions.Expand)
        compose.waitForIdle()

        val top = compose.onNodeWithText("peek of day").fetchSemanticsNode().boundsInRoot.top
        val half = compose.onRoot().fetchSemanticsNode().boundsInRoot.height / 2
        assertTrue("the peek starts at $top, above $half", top >= half)
    }

    @Test
    fun `a sheet that comes to rest raised reports the height it covers then`() {
        var resting = 0
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    raisedShare = 0.5f,
                    onRestingHeight = { resting = it },
                    peek = { Text("peek of $it") },
                    raised = { Box(Modifier.height(4000.dp)) },
                    map = { _, _, _ -> },
                )
            }
        }
        compose.waitForIdle()
        val lowered = resting

        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)).performSemanticsAction(SemanticsActions.Expand)
        compose.waitForIdle()

        val half = (compose.onRoot().fetchSemanticsNode().boundsInRoot.height / 2).toInt()
        assertTrue("lowered $lowered, then $resting of $half", resting > lowered)
        assertEquals(half.toFloat(), resting.toFloat(), 1f)
    }
}
