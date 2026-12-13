package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecorderWaitRowTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After fun tearDown() = TrackingStatus.reset()

    private fun row(autoOn: Boolean = true, setupComplete: Boolean = true) {
        compose.setContent { AppTestTheme { RecorderWaitRow(autoOn, setupComplete, Color.Black) } }
    }

    @Test fun `an armed recorder with nothing moving says it is idle`() {
        TrackingStatus.update { it.copy(tracking = true) }
        row()

        compose.onNodeWithText(context.getString(R.string.recorder_idle)).assertIsDisplayed()
    }

    @Test fun `a stretch with no track yet says it is positioning`() {
        TrackingStatus.update { it.copy(tracking = true, recording = true, activity = ActivityType.WALKING) }
        row()

        compose.onNodeWithText(context.getString(R.string.recorder_positioning), substring = true, ignoreCase = true).assertIsDisplayed()
    }

    @Test fun `a stretch whose GPS was switched off says there is no GPS`() {
        TrackingStatus.update { it.copy(tracking = true, recording = true, activity = ActivityType.WALKING, gpsSuspended = true) }
        row()

        compose.onNodeWithText(context.getString(R.string.recorder_no_gps), substring = true, ignoreCase = true).assertIsDisplayed()
    }

    @Test fun `an open track leaves the open end to its own row`() {
        TrackingStatus.update {
            it.copy(tracking = true, recording = true, activity = ActivityType.WALKING, openTrack = TrackingStatus.OpenTrack(1, ActivityType.WALKING, 0))
        }
        row()

        assertNothingDrawn()
    }

    @Test fun `with recording off the open end stays empty`() {
        TrackingStatus.update { it.copy(tracking = true) }
        row(autoOn = false)

        assertNothingDrawn()
    }

    private fun assertNothingDrawn() {
        assertEquals(0, compose.onRoot().fetchSemanticsNode().children.size)
    }
}
