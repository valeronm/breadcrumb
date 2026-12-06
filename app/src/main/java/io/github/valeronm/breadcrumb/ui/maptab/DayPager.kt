package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import java.time.LocalDate

/**
 * Swiping toward the start edge goes to the next day, as the day selector's arrows do. The pages
 * end at today, or at [day] where the date picker went past it.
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
    TurnPager(indexOf(day), count = indexOf(last) + 1, onTurn = { onTurn(dayAt(it)) }, modifier) { page(dayAt(it)) }
}

/** No fix predates the epoch day. */
internal val FIRST_PAGED_DAY: LocalDate = LocalDate.ofEpochDay(0)

private fun indexOf(day: LocalDate): Int = (day.toEpochDay() - FIRST_PAGED_DAY.toEpochDay()).toInt()

private fun dayAt(index: Int): LocalDate = FIRST_PAGED_DAY.plusDays(index.toLong())
