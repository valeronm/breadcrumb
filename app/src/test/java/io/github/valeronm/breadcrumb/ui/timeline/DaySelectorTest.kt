package io.github.valeronm.breadcrumb.ui.timeline

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class DaySelectorTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun selector(day: LocalDate, history: ClosedRange<LocalDate>?) {
        compose.setContent { AppTestTheme { DaySelector(day, history) {} } }
    }

    private fun previous() = compose.onNodeWithContentDescription(context.getString(R.string.timeline_map_prev_day))

    private fun next() = compose.onNodeWithContentDescription(context.getString(R.string.timeline_map_next_day))

    private val today: LocalDate get() = LocalDate.now(timelineZone())

    @Test
    fun `the history's first day offers no day before it`() {
        selector(EARLIEST, history = EARLIEST..today)

        previous().assertIsNotEnabled()
    }

    @Test
    fun `a day after the history's first steps back`() {
        selector(EARLIEST.plusDays(1), history = EARLIEST..today)

        previous().assertIsEnabled()
    }

    @Test
    fun `with no history, today steps neither way`() {
        selector(today, history = null)

        previous().assertIsNotEnabled()
        next().assertIsNotEnabled()
    }

    @Test
    fun `today offers no day after it`() {
        selector(today, history = EARLIEST..today)

        next().assertIsNotEnabled()
    }

    @Test
    fun `today steps on to a row filed after it`() {
        selector(today, history = EARLIEST..today.plusDays(1))

        next().assertIsEnabled()
    }

    private companion object {
        val EARLIEST: LocalDate = LocalDate.of(2000, 1, 1)
    }
}
