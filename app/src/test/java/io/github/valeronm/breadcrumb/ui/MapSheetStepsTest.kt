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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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

    private val tops = mutableListOf<Float>()

    @Test
    fun `a sheet wrapping in steps opens with its middle block showing and the rest below the page`() {
        steppedPage()
        compose.waitForIdle()

        assertEquals(pageHeight(), middleBottom(), 1f)
    }

    @Test
    fun `a sheet wrapping in steps with no middle stop opens at its peek and rests there`() {
        var resting = 0
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "stay",
                    size = SheetSize.WrapsInSteps,
                    hasMiddle = false,
                    onRestingHeight = { resting = it },
                    map = { _, _, _ -> },
                ) { shown, sheet ->
                    Column(sheet.middle) { Column(sheet.peek) { Text("peek of $shown") } }
                    Box(Modifier.height(400.dp))
                }
            }
        }
        compose.waitForIdle()

        assertEquals(pageHeight(), peekBottom(), 1f)
        assertTrue("reported $resting", resting > 0)
    }

    @Test
    fun `a sheet given the peek as its rest opens at its peek alone`() {
        steppedPage(SheetRest().apply { this[SheetSize.WrapsInSteps] = SheetStop.Lowered })
        compose.waitForIdle()

        assertEquals(pageHeight(), peekBottom(), 1f)
    }

    @Test
    fun `a sheet given the top as its rest opens with all it holds`() {
        steppedPage(SheetRest().apply { this[SheetSize.WrapsInSteps] = SheetStop.Raised })
        compose.waitForIdle()

        assertTrue("the middle block ends at ${middleBottom()} of ${pageHeight()}", middleBottom() < pageHeight() - 1f)
    }

    @Test
    fun `a sheet given the top as its rest before it has a subject opens there with no way up`() {
        var subject by mutableStateOf<String?>(null)
        steppedPage(SheetRest().apply { this[SheetSize.WrapsInSteps] = SheetStop.Raised }, subject = { subject })
        compose.waitForIdle()

        subject = "trip"
        compose.waitForIdle()

        val page = pageHeight()
        val raised = tops.last()
        assertTrue("the peek came by $tops on a page of $page", raised < page - MIDDLE_BLOCK && tops.all { it >= page || it <= raised + 1f })
    }

    @Test
    fun `a sheet keeps where it is headed in the rest it is given`() {
        val rest = SheetRest()
        steppedPage(rest)
        compose.waitForIdle()
        assertEquals(SheetStop.Half, rest[SheetSize.WrapsInSteps])

        collapse()

        assertEquals(SheetStop.Lowered, rest[SheetSize.WrapsInSteps])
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

    @Test
    fun `a sheet resting at a middle block that grows glides to its new height`() {
        var middle by mutableStateOf(MIDDLE_BLOCK)
        val bottoms = mutableListOf<Float>()
        compose.setContent {
            AppTheme {
                MapSheetPage(topBar = {}, subject = "trip", size = SheetSize.WrapsInSteps, map = { _, _, _ -> }) { shown, sheet ->
                    Column(sheet.middle) {
                        Column(sheet.peek) { Text("peek of $shown") }
                        Box(Modifier.fillMaxWidth().height(middle.dp).onGloballyPositioned { bottoms += it.positionInRoot().y + it.size.height })
                    }
                    Box(Modifier.height(400.dp))
                }
            }
        }
        compose.waitForIdle()
        val page = pageHeight()
        bottoms.clear()

        middle = MIDDLE_BLOCK + 100
        compose.waitForIdle()

        assertEquals(page, bottoms.last(), 1f)
        assertTrue("the block's end went by $bottoms to $page", bottoms.any { it > page + 1f && it < page + 99f })
    }

    @Test
    fun `a sheet reports its resting height again for a new rest key, as measured for it`() {
        var key by mutableStateOf("first")
        val reports = mutableListOf<Pair<String, Int>>()
        compose.setContent {
            AppTheme {
                val keyed = key
                MapSheetPage(
                    topBar = {},
                    subject = "trip",
                    size = SheetSize.WrapsInSteps,
                    onRestingHeight = { reports += keyed to it },
                    restKey = keyed,
                    map = { _, _, _ -> },
                ) { shown, sheet ->
                    Column(sheet.middle) {
                        Column(sheet.peek) { Text("peek of $shown") }
                        Box(Modifier.fillMaxWidth().height(if (keyed == "first") MIDDLE_BLOCK.dp else (MIDDLE_BLOCK + 100).dp))
                    }
                    Box(Modifier.height(400.dp))
                }
            }
        }
        compose.waitForIdle()
        val first = reports.last().second

        key = "second"
        compose.waitForIdle()

        assertEquals(listOf(first + 100), reports.filter { it.first == "second" }.map { it.second }.distinct())
    }

    @Test
    fun `a sheet reports its resting height again for a new rest key at the same height`() {
        var key by mutableStateOf("first")
        val reports = mutableListOf<String>()
        compose.setContent {
            AppTheme {
                val keyed = key
                MapSheetPage(
                    topBar = {},
                    subject = "trip",
                    size = SheetSize.WrapsInSteps,
                    onRestingHeight = { reports += keyed },
                    restKey = keyed,
                    map = { _, _, _ -> },
                ) { shown, sheet -> SteppedContent(shown, sheet) }
            }
        }
        compose.waitForIdle()

        key = "second"
        compose.waitForIdle()

        assertTrue("reported for $reports", "second" in reports)
    }

    private fun steppedPage(rest: SheetRest? = null, subject: () -> String? = { "trip" }, onRestingHeight: (Int) -> Unit = {}) {
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = subject(),
                    size = SheetSize.WrapsInSteps,
                    onRestingHeight = onRestingHeight,
                    rest = rest,
                    map = { _, _, _ -> },
                ) { shown, sheet -> SteppedContent(shown, sheet) }
            }
        }
    }

    @Composable
    private fun ColumnScope.SteppedContent(shown: String, sheet: SheetSlots) {
        Column(sheet.middle) {
            Column(sheet.peek) { Text("peek of $shown", Modifier.onGloballyPositioned { tops += it.positionInRoot().y }) }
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
