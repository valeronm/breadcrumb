package io.github.valeronm.breadcrumb.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.ui.map.MapInsets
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
                    raised = { shown, _ -> Text("raised for $shown") },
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
                    raised = { shown, _ -> if (rows) Text("raised for $shown") },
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
                    raised = { shown, _ -> Text("raised for $shown") },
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
                    raised = { shown, _ -> Text("raised for $shown") },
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
                    raised = { shown, _ -> Text("raised for $shown") },
                    map = { _, _, obscured -> covered = obscured().top },
                )
            }
        }

        compose.waitForIdle()

        assertEquals(48, covered)
    }

    @Test
    fun `the map keeps being told what the lowered sheet covers as the sheet rises`() {
        var resting = 0
        var obscured: () -> MapInsets = { MapInsets.NONE }
        halfStopPage(
            onRestingHeight = { resting = it },
            raised = { manyRows() },
            map = { _, _, insets -> obscured = insets },
        )
        compose.waitForIdle()
        val lowered = resting

        expand()

        assertTrue("the half stop covers ${obscured().bottom}, past $lowered", obscured().bottom > lowered)
        assertEquals(lowered, obscured().lowered)
    }

    @Test
    fun `a sheet expanded once comes to rest at its half stop`() {
        halfStopPage(
            raised = { Box(Modifier.height(4000.dp)) },
        )

        expand()

        val top = peekTop()
        val half = pageHeight() / 2
        assertTrue("the peek starts at $top, above $half", top >= half)
    }

    @Test
    fun `a sheet at its half stop reports the height it covers then`() {
        var resting = 0
        halfStopPage(
            onRestingHeight = { resting = it },
            raised = { Box(Modifier.height(4000.dp)) },
        )
        compose.waitForIdle()
        val lowered = resting

        expand()

        val half = (pageHeight() / 2).toInt()
        assertTrue("lowered $lowered, then $resting of $half", resting > lowered)
        assertEquals(half.toFloat(), resting.toFloat(), 1f)
    }

    @Test
    fun `a second expand raises a sheet past its half stop to the top of the page`() {
        halfStopPage(
            topInset = WindowInsets(top = 48),
            raised = { Box(Modifier.height(4000.dp)) },
        )

        expand()
        expand()

        val top = peekTop()
        val quarter = pageHeight() / 4
        assertTrue("the peek starts at $top, below the top inset and above $quarter", top >= 48 && top < quarter)
    }

    @Test
    fun `a sheet collapsed from the top comes to rest at its half stop`() {
        halfStopPage(
            raised = { Box(Modifier.height(4000.dp)) },
        )
        expand()
        val half = peekTop()

        expand()
        collapse()

        assertEquals(half, peekTop(), 1f)
    }

    @Test
    fun `a sheet raised past its half stop leaves the map framed as at the half stop`() {
        var resting = 0
        halfStopPage(
            onRestingHeight = { resting = it },
            raised = { Box(Modifier.height(4000.dp)) },
        )
        expand()
        val half = resting

        expand()

        assertEquals(half, resting)
    }

    @Test
    fun `a sheet with no half stop raises to the top of the page at once`() {
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "trip",
                    peek = { Text("peek of $it") },
                    raised = { _, _ -> Box(Modifier.height(4000.dp)) },
                    map = { _, _, _ -> },
                )
            }
        }

        expand()

        val quarter = pageHeight() / 4
        assertTrue("the peek starts at ${peekTop()}, above $quarter", peekTop() < quarter)
    }

    @Test
    fun `rows scrolled at the half stop scroll on the page and leave the sheet where it is`() {
        halfStopPage(
            raised = { manyRows() },
        )
        expand()
        val half = peekTop()

        compose.onNodeWithTag("rows").performTouchInput { swipeUp() }
        compose.waitForIdle()

        assertEquals(half, peekTop(), 1f)
        compose.onNodeWithTag("rows").performScrollToIndex(99)
        compose.onNodeWithText("row 99").assertIsDisplayed()
    }

    @Test
    fun `a swipe on the peek raises the sheet past its half stop`() {
        halfStopPage(
            peek = { Text("peek of $it", Modifier.height(80.dp)) },
            raised = { manyRows() },
        )
        expand()
        val half = peekTop()

        compose.onNodeWithText("peek of ", substring = true).performTouchInput { swipeUp(durationMillis = 300) }
        compose.waitForIdle()

        assertTrue("the peek moved from $half to ${peekTop()}", peekTop() < half / 2)
    }

    @Test
    fun `rows end at the page's bottom while the sheet is held between its stops`() {
        halfStopPage(
            bottomInset = WindowInsets(bottom = 0),
            raised = { manyRows() },
        )
        expand()
        val half = peekTop()

        compose.onNodeWithText("peek of ", substring = true).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -10f), delayMillis = 100) }
        }
        compose.waitForIdle()

        assertTrue("the peek moved from $half to ${peekTop()}", peekTop() < half - 50)
        val bottom = compose.onNodeWithTag("rows").fetchSemanticsNode().boundsInRoot.bottom
        assertEquals(pageHeight(), bottom, 1f)
        compose.onNodeWithText("peek of ", substring = true).performTouchInput { up() }
    }

    @Test
    fun `rows at the half stop reach the bottom of the page`() {
        halfStopPage(
            bottomInset = WindowInsets(bottom = 0),
            raised = { manyRows() },
        )

        expand()

        val bottom = compose.onNodeWithTag("rows").fetchSemanticsNode().boundsInRoot.bottom
        assertEquals(pageHeight(), bottom, 1f)
    }

    @Test
    fun `rows swiped down at their start lower a raised sheet`() {
        halfStopPage(
            raised = { manyRows() },
        )
        expand()
        expand()
        val raised = peekTop()

        compose.onNodeWithTag("rows").performTouchInput { swipeDown() }
        compose.waitForIdle()

        assertTrue("the peek moved from $raised to ${peekTop()}", peekTop() > raised + pageHeight() / 4)
    }

    @Test
    fun `a drag that lowered the sheet from its rows raises it again when turned back`() {
        halfStopPage(
            raised = { manyRows() },
        )
        expand()
        expand()
        val raised = peekTop()
        val rowTop = compose.onNodeWithText("row 0").fetchSemanticsNode().boundsInRoot.top

        compose.onNodeWithTag("rows").performTouchInput {
            down(topCenter + Offset(0f, 10f))
            repeat(10) { moveBy(Offset(0f, 20f)) }
            repeat(5) { moveBy(Offset(0f, -20f)) }
            up()
        }
        compose.waitForIdle()

        assertEquals(raised, peekTop(), 1f)
        assertEquals(rowTop, compose.onNodeWithText("row 0").fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test
    fun `a swipe on rows that fit raises the sheet past its half stop`() {
        halfStopPage(
            raised = { manyRows(count = 2) },
        )
        expand()
        val half = peekTop()

        compose.onNodeWithTag("rows").performTouchInput { swipeUp(durationMillis = 300) }
        compose.waitForIdle()

        assertTrue("the peek moved from $half to ${peekTop()}", peekTop() < half / 2)
    }

    @Test
    fun `a sheet raised past its half stop covers the map's controls rather than lifting them`() {
        var covered = -1
        halfStopPage(
            raised = { manyRows() },
            map = { _, _, obscured ->
                Box(
                    Modifier.layout { m, c ->
                        m.measure(c).run {
                            layout(width, height) {
                                covered = obscured().bottom
                                place(0, 0)
                            }
                        }
                    },
                )
            },
        )
        expand()
        val half = covered

        expand()

        assertTrue("half covered $half", half > 0)
        assertEquals(half, covered)
    }

    @Test
    fun `a sheet with a half stop keeps its stops whatever its rows hold`() {
        var count by mutableStateOf(100)
        halfStopPage(
            raised = { manyRows(count) },
        )
        expand()
        val half = peekTop()

        count = 2
        compose.waitForIdle()
        assertEquals(half, peekTop(), 1f)

        expand()
        val quarter = pageHeight() / 4
        assertTrue("the peek starts at ${peekTop()}, above $quarter", peekTop() < quarter)
    }

    @Test
    fun `the map draws its overlays in the page's content color`() {
        var expected = Color.Unspecified
        var seen = Color.Unspecified
        compose.setContent {
            AppTheme {
                expected = MaterialTheme.colorScheme.onBackground
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    peek = { Text("peek of $it") },
                    raised = { _, _ -> },
                    map = { _, _, _ -> seen = LocalContentColor.current },
                )
            }
        }

        compose.waitForIdle()

        assertEquals(expected, seen)
    }

    @Composable
    private fun manyRows(count: Int = 100) {
        LazyColumn(Modifier.testTag("rows")) {
            items(count) { Text("row $it", Modifier.height(48.dp)) }
        }
    }

    @Test
    fun `a sheet dragged from lowered straight to the top frames the map as at its half stop`() {
        var resting = 0
        halfStopPage(onRestingHeight = { resting = it }, raised = { manyRows() })
        compose.waitForIdle()

        compose.onNodeWithText("peek of ", substring = true).performTouchInput {
            swipe(start = center, end = Offset(centerX, -pageHeight()), durationMillis = 1000)
        }
        compose.waitForIdle()

        val quarter = pageHeight() / 4
        assertTrue("the peek starts at ${peekTop()}, above $quarter", peekTop() < quarter)
        assertEquals(pageHeight() / 2, resting.toFloat(), 1f)
    }

    @Test
    fun `a sheet turned to wrap its content lowers, and returns to the stop it left when its stops return`() {
        var size by mutableStateOf<SheetSize>(SheetSize.Stops(halfShare = 0.5f))
        sizedPage { size }
        expand()
        val half = peekTop()

        size = SheetSize.Wraps
        compose.waitForIdle()
        assertTrue("the peek moved from $half to ${peekTop()}", peekTop() > half)

        size = SheetSize.Stops(halfShare = 0.5f)
        compose.waitForIdle()
        assertEquals(half, peekTop(), 1f)
    }

    @Test
    fun `a sheet at the top of the page lowers when turned to wrap its content`() {
        var size by mutableStateOf<SheetSize>(SheetSize.Stops(halfShare = 0.5f))
        sizedPage { size }
        expand()
        val half = peekTop()
        expand()

        size = SheetSize.Wraps
        compose.waitForIdle()

        assertTrue("the peek is at ${peekTop()}, below $half", peekTop() > half)
    }

    @Test
    fun `a lower key turned null leaves the sheet where it is`() {
        var key by mutableStateOf<Any?>("part")
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "trip",
                    lowerKey = key,
                    peek = { Text("peek of $it") },
                    raised = { _, _ -> Box(Modifier.height(4000.dp)) },
                    map = { _, _, _ -> },
                )
            }
        }
        expand()
        val raised = peekTop()

        key = null
        compose.waitForIdle()

        assertEquals(raised, peekTop(), 1f)
    }

    @Test
    fun `a sheet turned to wrap its content glides to its lowered stop`() {
        var size by mutableStateOf<SheetSize>(SheetSize.Stops(halfShare = 0.5f))
        val tops = mutableListOf<Float>()
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    size = size,
                    peek = { Text("peek of $it", Modifier.onGloballyPositioned { at -> tops += at.positionInRoot().y }) },
                    raised = { _, _ -> Box(Modifier.height(4000.dp)) },
                    map = { _, _, _ -> },
                )
            }
        }
        expand()
        val half = peekTop()
        tops.clear()

        size = SheetSize.Wraps
        compose.waitForIdle()

        val lowered = peekTop()
        assertTrue("the peek went from $half to $lowered by $tops", tops.any { it > half + 1f && it < lowered - 1f })
    }

    @Test
    fun `a sheet that changed size reports the height it comes to rest at, and none before`() {
        val reports = sizeReports(wrappedPeek = 200)

        assertEquals(1, reports.distinct().size)
        assertTrue("reported $reports", reports.first() > 200)
    }

    @Test
    fun `a sheet that changed size reports its resting height again where the height is the same`() {
        val reports = sizeReports(wrappedPeek = 20)

        assertEquals(1, reports.size)
    }

    private fun sizeReports(wrappedPeek: Int): List<Int> {
        var size by mutableStateOf<SheetSize>(SheetSize.Stops(halfShare = 0.5f))
        val reports = mutableListOf<Pair<SheetSize, Int>>()
        compose.setContent {
            AppTheme {
                val sizedAs = size
                val peekPx = if (sizedAs == SheetSize.Wraps) wrappedPeek else 20
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    size = sizedAs,
                    onRestingHeight = { reports += sizedAs to it },
                    peek = { Box(Modifier.layout { m, c -> m.measure(c).run { layout(width, peekPx) { place(0, 0) } } }) },
                    raised = { _, _ -> Box(Modifier.height(4000.dp)) },
                    map = { _, _, _ -> },
                )
            }
        }
        compose.waitForIdle()

        size = SheetSize.Wraps
        compose.waitForIdle()

        return reports.filter { it.first == SheetSize.Wraps }.map { it.second }
    }

    @Test
    fun `a sheet wrapping its content reports the height its lowered sheet covers once raised`() {
        var resting = 0
        sizedPage(onRestingHeight = { resting = it }) { SheetSize.Wraps }
        compose.waitForIdle()
        val lowered = resting
        assertTrue("reported $lowered", lowered > 0)
        val loweredTop = peekTop()

        expand()

        assertTrue("the peek rose from $loweredTop to ${peekTop()}", peekTop() < loweredTop)
        assertEquals(lowered, resting)
    }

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
                MapSheetPage(topBar = {}, subject = "trip", size = SheetSize.WrapsInSteps, onRestingHeight = onRestingHeight, map = { _, _, _ -> }) { shown, sheet ->
                    SteppedContent(shown, sheet)
                }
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

    private fun collapse() {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse)).performSemanticsAction(SemanticsActions.Collapse)
        compose.waitForIdle()
    }

    private fun sizedPage(onRestingHeight: (Int) -> Unit = {}, size: () -> SheetSize) {
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    size = size(),
                    onRestingHeight = onRestingHeight,
                    peek = { Text("peek of $it") },
                    raised = { _, _ -> Box(Modifier.height(4000.dp)) },
                    map = { _, _, _ -> },
                )
            }
        }
    }

    /** A page with a half stop at half its height, as the Map tab has. */
    private fun halfStopPage(
        topInset: WindowInsets = WindowInsets(0, 0, 0, 0),
        bottomInset: WindowInsets? = null,
        onRestingHeight: (Int) -> Unit = {},
        peek: @Composable ColumnScope.(String) -> Unit = { Text("peek of $it") },
        raised: @Composable ColumnScope.(String) -> Unit,
        map: @Composable BoxScope.(Int, Int, () -> MapInsets) -> Unit = { _, _, _ -> },
    ) {
        compose.setContent {
            AppTheme {
                MapSheetPage(
                    topBar = {},
                    subject = "day",
                    bottomInset = bottomInset ?: WindowInsets.navigationBars,
                    topInset = topInset,
                    size = SheetSize.Stops(halfShare = 0.5f),
                    onRestingHeight = onRestingHeight,
                    peek = peek,
                    raised = { shown, _ -> raised(shown) },
                    map = map,
                )
            }
        }
    }

    private fun pageHeight() = compose.onRoot().fetchSemanticsNode().boundsInRoot.height

    private fun expand() {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)).performSemanticsAction(SemanticsActions.Expand)
        compose.waitForIdle()
    }

    private fun peekTop() = compose.onNodeWithText("peek of ", substring = true).fetchSemanticsNode().boundsInRoot.top

    private companion object {
        const val MIDDLE_BLOCK = 200
    }
}
