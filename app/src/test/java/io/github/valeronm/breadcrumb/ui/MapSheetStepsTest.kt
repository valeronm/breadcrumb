package io.github.valeronm.breadcrumb.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
class MapSheetStepsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a sheet wrapping in steps opens with its middle block showing and the rest below the page`() {
        steppedPage()
        compose.waitForIdle()

        assertEquals(pageHeight(), middleBottom(), 1f)
    }

    @Test
    fun `a sheet wrapping in steps collapses to its peek alone`() {
        steppedPage()
        compose.waitForIdle()

        collapse()

        assertEquals(pageHeight(), peekBottom(), 1f)
    }

    @Test
    fun `a sheet wrapping in steps rises from its middle block to all it holds`() {
        steppedPage()
        compose.waitForIdle()

        expand()

        assertTrue("the middle block ends at ${middleBottom()} of ${pageHeight()}", middleBottom() < pageHeight() - 1f)
    }

    @Test
    fun `a sheet wrapping in steps reports what it covers at its peek and its middle block, and the middle block's once raised`() {
        var resting = 0
        steppedPage(onRestingHeight = { resting = it })
        compose.waitForIdle()
        val middle = resting
        assertTrue("reported $middle at the middle block", middle > MIDDLE_BLOCK)

        expand()
        assertEquals(middle, resting)

        collapse()
        collapse()
        assertTrue("reported $resting at the peek, $middle at the middle block", resting in 1 until MIDDLE_BLOCK)
    }

    @Test
    fun `a sheet turned to wrap in steps reports no height before it rests at its middle block`() {
        var size by mutableStateOf<SheetSize>(SheetSize.Stops(halfShare = 0.5f))
        val reports = mutableListOf<Pair<SheetSize, Int>>()
        compose.setContent {
            AppTheme {
                val sizedAs = size
                MapSheetPage(topBar = {}, subject = "trip", size = sizedAs, onRestingHeight = { reports += sizedAs to it }, map = { _, _, _ -> }) { shown, sheet ->
                    SteppedContent(shown, sheet)
                }
            }
        }
        compose.waitForIdle()

        size = SheetSize.WrapsInSteps
        compose.waitForIdle()

        val stepped = reports.filter { it.first == SheetSize.WrapsInSteps }.map { it.second }
        assertEquals(pageHeight(), middleBottom(), 1f)
        assertTrue("reported $stepped", stepped.isNotEmpty() && stepped.all { it > MIDDLE_BLOCK })
    }

    private fun steppedPage(onRestingHeight: (Int) -> Unit = {}) {
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "trip",
                    size = SheetSize.WrapsInSteps,
                    onRestingHeight = onRestingHeight,
                    map = { _, _, _ -> },
                ) { shown, sheet -> SteppedContent(shown, sheet) }
            }
        }
    }

    @Composable
    private fun ColumnScope.SteppedContent(shown: String, sheet: SheetSlots) {
        Column(sheet.middle) {
            Column(sheet.peek) { Text("peek of $shown") }
            Box(Modifier.fillMaxWidth().height(MIDDLE_BLOCK.dp).testTag("middle"))
        }
        Box(Modifier.height(400.dp))
    }

    private fun middleBottom() = compose.onNodeWithTag("middle").fetchSemanticsNode().boundsInRoot.bottom

    private fun peekBottom() = compose.onNodeWithText("peek of ", substring = true).fetchSemanticsNode().boundsInRoot.bottom

    private fun pageHeight() = compose.pageHeight()

    private fun expand() = compose.expandSheet()

    private fun collapse() = compose.collapseSheet()

    private companion object {
        const val MIDDLE_BLOCK = 200
    }
}
