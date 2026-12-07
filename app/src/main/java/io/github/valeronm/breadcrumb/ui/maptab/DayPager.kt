package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import io.github.valeronm.breadcrumb.ui.timeline.selectableDays
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import java.time.LocalDate

/**
 * Swiping toward the start edge goes to the next day, as the day selector's arrows do. The pages are the selector's
 * [selectableDays] of [history], reaching on to [day] where it lies outside them.
 */
@Composable
internal fun DayPager(
    day: LocalDate,
    history: ClosedRange<LocalDate>?,
    onTurn: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    page: @Composable (LocalDate) -> Unit,
) {
    val days = selectableDays(history, LocalDate.now(timelineZone()))
    val start = minOf(days.start, day)
    val last = maxOf(days.endInclusive, day)
    fun indexOf(day: LocalDate): Int = (day.toEpochDay() - start.toEpochDay()).toInt()
    fun dayAt(index: Int): LocalDate = start.plusDays(index.toLong())
    // A page keeps its index as the last day moves; a new first day moves every index, so the pages start over.
    key(start) {
        TurnPager(indexOf(day), count = indexOf(last) + 1, onTurn = { onTurn(dayAt(it)) }, modifier) { page(dayAt(it)) }
    }
}
