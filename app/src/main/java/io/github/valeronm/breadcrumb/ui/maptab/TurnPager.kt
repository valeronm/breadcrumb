package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.abs

/**
 * Pages side by side, the one at [index] of [count] shown. [onTurn] hears the page a swipe is let go toward, while the
 * page still slides, so what follows the page moves with it; an [index] set from outside slides to a neighbor and
 * jumps farther. [ahead] pages either side of the shown one are composed before a swipe reaches them.
 */
@Composable
internal fun TurnPager(
    index: Int,
    count: Int,
    onTurn: (Int) -> Unit,
    modifier: Modifier = Modifier,
    ahead: Int = 0,
    /** A pager kept across another list would report its old place in it as a turn. */
    listKey: Any? = null,
    page: @Composable (Int) -> Unit,
) = key(listKey) {
    val pager = rememberPagerState(initialPage = index) { count }
    val shown by rememberUpdatedState(index)
    val turn by rememberUpdatedState(onTurn)
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(pager) {
        // A pager restored to a page other than [index] would report it as a turn.
        if (pager.currentPage != shown) pager.scrollToPage(shown)
        snapshotFlow { pager.targetPage.takeUnless { dragged } }.filterNotNull().collect { if (it != shown) turn(it) }
    }
    LaunchedEffect(index) {
        when {
            // A page the pager is already sliding to was reported from it.
            pager.settledPage == index || pager.targetPage == index -> Unit

            abs(index - pager.currentPage) == 1 -> pager.animateScrollToPage(index)

            else -> pager.scrollToPage(index)
        }
    }
    // A pager centers a page shorter than itself, which would sink a short page down the sheet.
    HorizontalPager(pager, modifier, beyondViewportPageCount = ahead, verticalAlignment = Alignment.Top) { page(it) }
}

/** Keeps what a row scrolling sideways inside a page leaves of a drag, which would otherwise turn the page. */
internal fun Modifier.keepsSidewaysScroll(): Modifier = nestedScroll(SidewaysScrollKept)

private object SidewaysScrollKept : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = available.copy(y = 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available.copy(y = 0f)
}
