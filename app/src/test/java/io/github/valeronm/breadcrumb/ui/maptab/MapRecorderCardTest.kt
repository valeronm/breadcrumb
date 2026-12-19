package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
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
class MapRecorderCardTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private var toggled = 0
    private var turnedOn = 0
    private var started = 0
    private val granted = mutableListOf<SetupStep>()

    @Test fun `closed, the card is its icon alone, named for the state, and a tap toggles it`() {
        card(status(RecordCardState.WAITING_FOR_MOVEMENT), open = false)

        text(R.string.maptab_recorder_ready).assertDoesNotExist()
        text(R.string.maptab_record).assertDoesNotExist()
        icon(R.string.maptab_recorder_ready).performClick()

        assertEquals(1, toggled)
    }

    @Test fun `each closed state names its icon`() {
        val names = listOf(
            MapRecorder.Off to R.string.maptab_recording_off,
            MapRecorder.Setup to R.string.setup_title,
            MapRecorder.Stalled to R.string.recorder_detection_stalled,
            status(RecordCardState.STARTING) to R.string.recorder_starting,
            status(RecordCardState.WAITING_FOR_GPS) to R.string.recorder_positioning,
            status(RecordCardState.NO_GPS_SIGNAL) to R.string.maptab_recorder_ready,
            status(RecordCardState.LIVE_MAP) to R.string.recorder_recording,
        )
        var shown by mutableStateOf(names.first().first)
        compose.setContent { AppTestTheme { MapRecorderCard(shown, open = false, COMPLETE, {}, {}, {}, {}) } }

        for ((recorder, name) in names) {
            shown = recorder
            icon(name).assertIsDisplayed()
        }
    }

    @Test fun `open, a tap on the icon toggles it`() {
        card(status(RecordCardState.WAITING_FOR_MOVEMENT))

        icon(R.string.maptab_recorder_ready).performClick()

        assertEquals(1, toggled)
    }

    @Test fun `recording off offers to turn it on`() {
        card(MapRecorder.Off)

        text(R.string.maptab_recording_off).assertIsDisplayed()
        text(R.string.maptab_turn_on).performClick()

        assertEquals(1, turnedOn)
    }

    @Test fun `owed setup lists the owed step and grants it`() {
        card(MapRecorder.Setup, setup = OWING_ACTIVITY)

        text(R.string.setup_title).assertIsDisplayed()
        text(R.string.setup_allow).performClick()

        assertEquals(listOf(SetupStep.ACTIVITY), granted)
    }

    @Test fun `a stalled detection says so with its remedy and still starts a trip by hand`() {
        card(MapRecorder.Stalled)

        text(R.string.recorder_detection_stalled).assertIsDisplayed()
        part(R.string.recorder_restart_advice).assertIsDisplayed()
        text(R.string.maptab_record).performClick()

        assertEquals(1, started)
    }

    @Test fun `an idle recorder says what it waits for, with no detail, and starts a trip by hand`() {
        card(status(RecordCardState.WAITING_FOR_MOVEMENT))

        text(R.string.maptab_recorder_ready).assertIsDisplayed()
        part(R.string.recorder_nothing_to_record).assertDoesNotExist()
        text(R.string.maptab_record).performClick()

        assertEquals(1, started)
    }

    @Test fun `a stretch with no track yet says it is positioning, with no detail, and offers no start`() {
        card(status(RecordCardState.WAITING_FOR_GPS))

        compose.onNodeWithText(context.getString(R.string.recorder_positioning), ignoreCase = true).assertIsDisplayed()
        part(R.string.recorder_detected).assertDoesNotExist()
        text(R.string.maptab_record).assertDoesNotExist()
    }

    @Test fun `a stretch whose GPS was switched off waits for movement, with no detail`() {
        card(status(RecordCardState.NO_GPS_SIGNAL))

        text(R.string.maptab_recorder_ready).assertIsDisplayed()
        part(R.string.recorder_no_gps).assertDoesNotExist()
    }

    @Test fun `a trip under way says it is recording, with no detail`() {
        card(status(RecordCardState.LIVE_MAP))

        text(R.string.recorder_recording).assertIsDisplayed()
        part(R.string.recorder_track_in_progress).assertDoesNotExist()
    }

    @Test fun `a trip under way names its activity where the detector has one`() {
        card(MapRecorder.Status(RecordCardState.LIVE_MAP, ActivityType.WALKING))

        text(R.string.recorder_recording).assertDoesNotExist()
        part(R.string.recorder_recording).assertIsDisplayed()
    }

    @Test fun `a service not yet up says it is starting`() {
        card(status(RecordCardState.STARTING))

        text(R.string.recorder_starting).assertIsDisplayed()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun `the settings button sits where the top bar's gear does`() {
        compose.setContent {
            AppTestTheme {
                Box(Modifier.size(400.dp, 800.dp)) {
                    TopAppBar(
                        title = {},
                        actions = { IconButton({}) { Icon(Icons.Filled.Settings, contentDescription = "gear") } },
                    )
                }
                Box(Modifier.size(400.dp, 800.dp)) {
                    MapSettingsButton({}, Modifier.align(Alignment.TopEnd))
                }
            }
        }

        val gear = compose.onNodeWithContentDescription("gear").getBoundsInRoot()
        val settings = icon(R.string.action_settings).getBoundsInRoot()
        assertEquals((gear.left + gear.right) / 2, (settings.left + settings.right) / 2)
        assertEquals((gear.top + gear.bottom) / 2, (settings.top + settings.bottom) / 2)
    }

    private fun status(state: RecordCardState) = MapRecorder.Status(state)

    private fun text(@StringRes res: Int) = compose.onNodeWithText(context.getString(res))

    private fun part(@StringRes res: Int) = compose.onNodeWithText(context.getString(res), substring = true, ignoreCase = true)

    private fun icon(@StringRes res: Int) = compose.onNodeWithContentDescription(context.getString(res), ignoreCase = true)

    private fun card(recorder: MapRecorder, open: Boolean = true, setup: SetupState = COMPLETE) {
        compose.setContent {
            AppTestTheme {
                MapRecorderCard(recorder, open, setup, onToggle = { toggled++ }, onTurnOn = { turnedOn++ }, onGrant = { granted += it }, onStart = { started++ })
            }
        }
    }

    private companion object {
        val COMPLETE = SetupState(location = LocationGrant.PRECISE, backgroundOk = true, activityOk = true, notificationsOk = true, batteryOk = true)
        val OWING_ACTIVITY = COMPLETE.copy(activityOk = false)
    }
}
