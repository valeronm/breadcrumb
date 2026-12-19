package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.record.SetupState
import io.github.valeronm.breadcrumb.util.LocationGrant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MapTopControlsTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private var settingsOpened = 0

    private val covers = mutableListOf<Int>()

    @After fun tearDown() = TrackingStatus.reset()

    @Test fun `a tap on the icon opens a working recorder's card, and a tap on the map closes it`() {
        TrackingStatus.update { it.copy(tracking = true) }
        controls(autoOn = true)
        text(R.string.maptab_recorder_ready).assertDoesNotExist()

        icon(R.string.maptab_recorder_ready).performClick()
        text(R.string.maptab_recorder_ready).assertIsDisplayed()

        compose.onRoot().performTouchInput { click(bottomCenter) }
        text(R.string.maptab_recorder_ready).assertDoesNotExist()
    }

    @Test fun `recording off shows its card without a tap, which a tap on the map leaves open and a tap on the icon closes`() {
        controls(autoOn = false)
        text(R.string.maptab_recording_off).assertIsDisplayed()

        compose.onRoot().performTouchInput { click(bottomCenter) }
        text(R.string.maptab_recording_off).assertIsDisplayed()

        icon(R.string.maptab_recording_off).performClick()
        text(R.string.maptab_recording_off).assertDoesNotExist()
    }

    @Test fun `a card opened and closed by taps never changes how far the controls cover the map`() {
        TrackingStatus.update { it.copy(tracking = true) }
        controls(autoOn = true)

        icon(R.string.maptab_recorder_ready).performClick()
        compose.waitForIdle()
        compose.onRoot().performTouchInput { click(bottomCenter) }
        compose.waitForIdle()

        assertEquals(1, covers.distinct().size)
    }

    @Test fun `a stall under a card opened by a tap covers the map once the tap's opening is over`() {
        TrackingStatus.update { it.copy(tracking = true) }
        controls(autoOn = true)
        icon(R.string.maptab_recorder_ready).performClick()
        compose.waitForIdle()

        TrackingStatus.update { it.copy(deaf = true) }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { click(bottomCenter) }
        compose.waitForIdle()

        assertTrue(covers.last() > covers.first())
    }

    @Test fun `settings opens beside the card`() {
        controls(autoOn = true)

        icon(R.string.action_settings).performClick()

        assertEquals(1, settingsOpened)
    }

    private fun text(@StringRes res: Int) = compose.onNodeWithText(context.getString(res))

    private fun icon(@StringRes res: Int) = compose.onNodeWithContentDescription(context.getString(res))

    private fun controls(autoOn: Boolean) {
        compose.setContent {
            AppTestTheme {
                Box(Modifier.size(400.dp, 800.dp)) {
                    MapTopControls(autoOn, COMPLETE, onTurnOn = {}, onGrant = {}, onOpenSettings = { settingsOpened++ }, card = remember { mutableStateOf(CardOpening()) }) { covers += it }
                }
            }
        }
    }

    private companion object {
        val COMPLETE = SetupState(location = LocationGrant.PRECISE, backgroundOk = true, activityOk = true, notificationsOk = true, batteryOk = true)
    }
}
