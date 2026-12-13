package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.record.SetupState
import io.github.valeronm.breadcrumb.ui.record.SetupStep
import io.github.valeronm.breadcrumb.util.LocationGrant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecordingOfferCardTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private var turnedOn = 0
    private val granted = mutableListOf<SetupStep>()

    @Test fun `recording off offers to turn it on`() {
        card(RecordingOffer.TURN_ON)

        compose.onNodeWithText(context.getString(R.string.maptab_recording_off)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.maptab_turn_on)).performClick()

        assertEquals(1, turnedOn)
    }

    @Test fun `owed setup lists the owed step and grants it`() {
        card(RecordingOffer.SETUP, setup = OWING_ACTIVITY)

        compose.onNodeWithText(context.getString(R.string.setup_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.setup_allow)).performClick()

        assertEquals(listOf(SetupStep.ACTIVITY), granted)
    }

    @Test fun `a stalled detection says so with its remedy`() {
        card(RecordingOffer.STALLED)

        compose.onNodeWithText(context.getString(R.string.recorder_detection_stalled)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.recorder_restart_advice), substring = true, ignoreCase = true).assertIsDisplayed()
    }

    @Test fun `nothing to offer shows nothing`() {
        card(offer = null)

        assertEquals(0, compose.onRoot().fetchSemanticsNode().children.size)
    }

    private fun card(offer: RecordingOffer?, setup: SetupState = COMPLETE) {
        compose.setContent {
            AppTestTheme { RecordingOfferCard(offer, setup, onTurnOn = { turnedOn++ }, onGrant = { granted += it }) }
        }
    }

    private companion object {
        val COMPLETE = SetupState(location = LocationGrant.PRECISE, backgroundOk = true, activityOk = true, notificationsOk = true, batteryOk = true)
        val OWING_ACTIVITY = COMPLETE.copy(activityOk = false)
    }
}
