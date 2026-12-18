package io.github.valeronm.breadcrumb.ui.timeline

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpineStartTripTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun `a tap on the row starts the trip`() {
        var starts = 0
        compose.setContent { AppTestTheme { SpineStartTrip(Color.Black) { starts++ } } }

        val row = compose.onNodeWithText(context.getString(R.string.maptab_record_now))
        row.assertIsDisplayed()
        row.performClick()

        assertEquals(1, starts)
    }
}
