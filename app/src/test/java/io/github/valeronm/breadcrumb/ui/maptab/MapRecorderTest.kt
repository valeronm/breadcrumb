package io.github.valeronm.breadcrumb.ui.maptab

import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
import io.github.valeronm.breadcrumb.domain.recording.cardStateWithSetup
import io.github.valeronm.breadcrumb.domain.recording.recordCardState
import org.junit.Assert.assertEquals
import org.junit.Test

class MapRecorderTest {

    private fun read(
        autoOn: Boolean = true,
        setupComplete: Boolean = true,
        tracking: Boolean = true,
        recording: Boolean = false,
        gpsSuspended: Boolean = false,
        points: Int = 0,
        hasOpenTrack: Boolean = false,
        deaf: Boolean = false,
        activity: ActivityType? = null,
    ) = mapRecorder(
        cardStateWithSetup(recordCardState(autoOn, tracking, recording, gpsSuspended, points, hasOpenTrack), setupComplete),
        autoOn,
        deaf,
        activity,
    )

    private fun status(state: RecordCardState) = MapRecorder.Status(state)

    @Test fun `an armed recorder with nothing moving waits for movement`() {
        assertEquals(status(RecordCardState.WAITING_FOR_MOVEMENT), read())
    }

    @Test fun `a detection gone deaf while idle is stalled`() {
        assertEquals(MapRecorder.Stalled, read(deaf = true))
    }

    @Test fun `a detection gone deaf during a trip is not a stall of that trip`() {
        assertEquals(status(RecordCardState.LIVE_MAP), read(recording = true, hasOpenTrack = true, points = 2, deaf = true))
    }

    @Test fun `a stretch with no track yet waits for GPS`() {
        assertEquals(status(RecordCardState.WAITING_FOR_GPS), read(recording = true))
    }

    @Test fun `a stretch whose GPS the no-fix guard switched off has no signal`() {
        assertEquals(status(RecordCardState.NO_GPS_SIGNAL), read(recording = true, gpsSuspended = true))
    }

    @Test fun `a track with a line to draw is recording`() {
        assertEquals(status(RecordCardState.LIVE_MAP), read(recording = true, hasOpenTrack = true, points = 2))
    }

    @Test fun `a trip being recorded carries its activity, and no other state does`() {
        assertEquals(MapRecorder.Status(RecordCardState.LIVE_MAP, ActivityType.WALKING), read(recording = true, hasOpenTrack = true, points = 2, activity = ActivityType.WALKING))
        assertEquals(status(RecordCardState.WAITING_FOR_GPS), read(recording = true, activity = ActivityType.WALKING))
        assertEquals(status(RecordCardState.WAITING_FOR_MOVEMENT), read(activity = ActivityType.STILL))
    }

    @Test fun `a service not yet up is starting`() {
        assertEquals(status(RecordCardState.STARTING), read(tracking = false))
    }

    @Test fun `recording off offers to turn it on, whatever the recorder still does`() {
        assertEquals(MapRecorder.Off, read(autoOn = false, recording = true))
    }

    @Test fun `recording off with setup owed still offers to turn it on, which is what asks for setup`() {
        assertEquals(MapRecorder.Off, read(autoOn = false, setupComplete = false))
    }

    @Test fun `recording on with setup owed offers the setup`() {
        assertEquals(MapRecorder.Setup, read(setupComplete = false))
    }

    @Test fun `a track drawing outranks setup revoked during it`() {
        assertEquals(status(RecordCardState.LIVE_MAP), read(setupComplete = false, recording = true, hasOpenTrack = true, points = 2))
    }

    @Test fun `an idle recorder can be started by hand, its detection stalled or not`() {
        assertEquals(true, read().canStart)
        assertEquals(true, read(deaf = true).canStart)
    }

    @Test fun `a recorder off, owing setup, not yet up or already under way cannot be started by hand`() {
        assertEquals(false, read(autoOn = false).canStart)
        assertEquals(false, read(setupComplete = false).canStart)
        assertEquals(false, read(tracking = false).canStart)
        assertEquals(false, read(recording = true).canStart)
        assertEquals(false, read(recording = true, gpsSuspended = true).canStart)
        assertEquals(false, read(recording = true, hasOpenTrack = true, points = 2).canStart)
    }
}
