package io.github.valeronm.breadcrumb.ui.record

import android.Manifest
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.util.LOCATION_PERMISSIONS
import io.github.valeronm.breadcrumb.util.LocationGrant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupStateTest {

    @Test fun `recording is ready with notifications refused`() {
        assertTrue(GRANTED.copy(notificationsOk = false).complete)
    }

    @Test fun `a run asks for notifications after everything recording needs`() {
        val asked = mutableListOf<SetupStep>()
        val ladder = SetupLadder()
        var state = NOTHING
        ladder.start(state) { asked += it }
        while (ladder.current != null) {
            val step = ladder.current!!
            state = state.granting(step)
            ladder.answer(step, state) { asked += it }
        }

        assertEquals(
            listOf(
                SetupStep.LOCATION,
                SetupStep.LOCATION,
                SetupStep.ACTIVITY,
                SetupStep.BATTERY,
                SetupStep.NOTIFICATIONS,
            ),
            asked,
        )
    }

    @Test fun `a refused notification ask ends the run`() {
        val ladder = SetupLadder()
        val state = GRANTED.copy(notificationsOk = false)
        ladder.start(state) {}
        assertEquals(SetupStep.NOTIFICATIONS, ladder.current)

        ladder.onDialogAnswered(state) {}

        assertNull(ladder.current)
    }

    @Test fun `every step the recorder arms without is asked through a dialog`() {
        assertEquals(emptyList<SetupStep>(), SetupStep.entries.filter { !it.required && !it.asksThroughDialog })
    }

    @Test fun `a run does not ask for notifications a second time`() {
        val refused = GRANTED.copy(
            batteryOk = false,
            notificationsOk = false,
            offered = setOf(SetupStep.NOTIFICATIONS),
        )

        assertEquals(listOf(SetupStep.BATTERY), refused.pending)
    }

    @Test fun `approximate location owes the precise upgrade, asked for with both location permissions`() {
        val approximate = NOTHING.copy(location = LocationGrant.APPROXIMATE)

        assertTrue(SetupStep.LOCATION in approximate.owed)
        assertEquals(R.string.setup_location_body_precise, SetupStep.LOCATION.bodyRes(approximate))
        assertEquals(LOCATION_PERMISSIONS, SetupStep.LOCATION.permissions(approximate))
    }

    @Test fun `approximate location allowed all the time still owes precise`() {
        val approximate = GRANTED.copy(location = LocationGrant.APPROXIMATE)

        assertEquals(listOf(SetupStep.LOCATION), approximate.owed)
        assertEquals(R.string.setup_location_body_precise, SetupStep.LOCATION.bodyRes(approximate))
        assertEquals(LOCATION_PERMISSIONS, SetupStep.LOCATION.permissions(approximate))
    }

    @Test fun `precise location in the foreground asks for all the time`() {
        val foreground = GRANTED.copy(backgroundOk = false)

        assertEquals(R.string.setup_location_body_all_time, SetupStep.LOCATION.bodyRes(foreground))
        assertEquals(listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), SetupStep.LOCATION.permissions(foreground))
    }

    @Test fun `a run carries on to precise after approximate, then to all the time`() {
        val asked = mutableListOf<SetupStep>()
        val ladder = SetupLadder()
        var state = NOTHING.copy(activityOk = true, batteryOk = true, notificationsOk = true)
        ladder.start(state) { asked += it }
        val answers = listOf(
            state.copy(location = LocationGrant.APPROXIMATE),
            state.copy(location = LocationGrant.PRECISE),
            state.copy(location = LocationGrant.PRECISE, backgroundOk = true),
        )
        for (answer in answers) {
            state = answer
            ladder.onDialogAnswered(state) { asked += it }
        }

        assertEquals(listOf(SetupStep.LOCATION, SetupStep.LOCATION, SetupStep.LOCATION), asked)
        assertTrue(state.complete)
    }

    @Test fun `the card lists only what the recorder cannot arm without`() {
        assertEquals(listOf(SetupStep.LOCATION, SetupStep.ACTIVITY, SetupStep.BATTERY), NOTHING.owed)
    }

    private fun SetupLadder.answer(step: SetupStep, state: SetupState, ask: (SetupStep) -> Unit) =
        if (step == SetupStep.BATTERY) {
            onOutsideScreenOpened()
            onPaused()
            onResumed(state, ask)
        } else {
            onDialogAnswered(state, ask)
        }

    private fun SetupState.granting(step: SetupStep): SetupState = when (step) {
        SetupStep.LOCATION -> if (locationOk) copy(backgroundOk = true) else copy(location = LocationGrant.PRECISE)
        SetupStep.ACTIVITY -> copy(activityOk = true)
        SetupStep.NOTIFICATIONS -> copy(notificationsOk = true)
        SetupStep.BATTERY -> copy(batteryOk = true)
    }

    private companion object {
        val GRANTED = SetupState(
            location = LocationGrant.PRECISE,
            backgroundOk = true,
            activityOk = true,
            notificationsOk = true,
            batteryOk = true,
        )
        val NOTHING = SetupState(
            location = LocationGrant.NONE,
            backgroundOk = false,
            activityOk = false,
            notificationsOk = false,
            batteryOk = false,
        )
    }
}
