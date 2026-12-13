package io.github.valeronm.breadcrumb.ui.timeline

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.recording.FixWait
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpineRecorderWaitTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After fun tearDown() = TrackingStatus.reset()

    @Test fun `a stretch with no track yet says it is positioning`() {
        TrackingStatus.update { it.copy(tracking = true, recording = true, activity = ActivityType.WALKING) }
        compose.setContent { AppTestTheme { SpineRecorderWait(FixWait.POSITIONING, Color.Black) } }

        compose.onNodeWithText(context.getString(R.string.recorder_positioning), substring = true, ignoreCase = true).assertIsDisplayed()
    }

    @Test fun `a stretch whose GPS was switched off says there is no GPS`() {
        TrackingStatus.update { it.copy(tracking = true, recording = true, activity = ActivityType.WALKING, gpsSuspended = true) }
        compose.setContent { AppTestTheme { SpineRecorderWait(FixWait.NO_GPS, Color.Black) } }

        compose.onNodeWithText(context.getString(R.string.recorder_no_gps), substring = true, ignoreCase = true).assertIsDisplayed()
    }
}
