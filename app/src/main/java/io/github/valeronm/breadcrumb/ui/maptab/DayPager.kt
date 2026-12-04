package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import kotlinx.coroutines.flow.filterNotNull
import java.time.LocalDate
import kotlin.math.abs

/**
 * Swiping toward the start edge goes to the next day, as the day selector's arrows do. The pages
 * end at today, or at [day] where the date picker went past it. [onTurn] hears the day a swipe is
 * let go toward, while the page still slides, so what follows the day moves with it as it does for
 * an arrow; a [day] set from outside slides to a neighbor and jumps farther.
 */
@Composable
internal fun DayPager(
    day: LocalDate,
    onTurn: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    page: @Composable (LocalDate) -> Unit,
) {
    val last = maxOf(LocalDate.now(timelineZone()), day)
    // Counted from a fixed first day, so a page keeps its index as the last day moves.
    val pager = rememberPagerState(initialPage = indexOf(day)) { indexOf(last) + 1 }
    val shown by rememberUpdatedState(day)
    val turn by rememberUpdatedState(onTurn)
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(pager) {
        snapshotFlow { pager.targetPage.takeUnless { dragged } }.filterNotNull().collect { if (dayAt(it) != shown) turn(dayAt(it)) }
    }
    LaunchedEffect(day) {
        val target = indexOf(day)
        when {
            // A day the pager is already sliding to was reported from it.
            pager.settledPage == target || pager.targetPage == target -> Unit

            abs(target - pager.currentPage) == 1 -> pager.animateScrollToPage(target)

            else -> pager.scrollToPage(target)
        }
    }
    // A pager centers a page shorter than itself, which would sink a short day down the sheet.
    HorizontalPager(pager, modifier, verticalAlignment = Alignment.Top) { page(dayAt(it)) }
}

/** The first page, which the day selector's back arrow and picker stop at too. No fix predates it. */
internal val FIRST_PAGED_DAY: LocalDate = LocalDate.EPOCH

private fun indexOf(day: LocalDate): Int = (day.toEpochDay() - FIRST_PAGED_DAY.toEpochDay()).toInt()

private fun dayAt(index: Int): LocalDate = FIRST_PAGED_DAY.plusDays(index.toLong())
