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

    private fun selector(day: LocalDate, earliest: LocalDate?) {
        compose.setContent { AppTestTheme { DaySelector(day, earliest = earliest) {} } }
    }

    private fun previous() = compose.onNodeWithContentDescription(context.getString(R.string.timeline_map_prev_day))

    @Test
    fun `the earliest day offers no day before it`() {
        selector(EARLIEST, EARLIEST)

        previous().assertIsNotEnabled()
    }

    @Test
    fun `a day after the earliest steps back`() {
        selector(EARLIEST.plusDays(1), EARLIEST)

        previous().assertIsEnabled()
    }

    @Test
    fun `with no earliest day, every day steps back`() {
        selector(EARLIEST, earliest = null)

        previous().assertIsEnabled()
    }

    private companion object {
        val EARLIEST: LocalDate = LocalDate.of(2000, 1, 1)
    }
}
