package io.github.valeronm.breadcrumb.ui.maptab

import io.github.valeronm.breadcrumb.domain.recording.FixWait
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
    ) = mapRecorder(
        cardStateWithSetup(recordCardState(autoOn, tracking, recording, gpsSuspended, points, hasOpenTrack), setupComplete),
        autoOn,
        deaf,
        hasOpenTrack,
    )

    @Test fun `an armed recorder with nothing moving is ready at its stay`() {
        assertEquals(MapRecorder(offer = null, ready = true, fixWait = null), read())
    }

    @Test fun `a stalled detection is offered over the map and leaves the stay unmarked`() {
        assertEquals(MapRecorder(RecordingOffer.STALLED, ready = false, fixWait = null), read(deaf = true))
    }

    @Test fun `a stretch with no track yet waits for GPS`() {
        assertEquals(MapRecorder(offer = null, ready = false, fixWait = FixWait.POSITIONING), read(recording = true))
    }

    @Test fun `a stretch whose GPS the no-fix guard switched off has no signal`() {
        assertEquals(FixWait.NO_GPS, read(recording = true, gpsSuspended = true).fixWait)
    }

    @Test fun `an open track leaves the open end to its own row`() {
        assertEquals(MapRecorder(offer = null, ready = false, fixWait = null), read(recording = true, hasOpenTrack = true, points = 1))
    }

    @Test fun `recording off offers to turn it on and draws nothing else`() {
        assertEquals(MapRecorder(RecordingOffer.TURN_ON, ready = false, fixWait = null), read(autoOn = false, recording = true))
    }

    @Test fun `recording off with setup owed still offers to turn it on, which is what asks for setup`() {
        assertEquals(RecordingOffer.TURN_ON, read(autoOn = false, setupComplete = false).offer)
    }

    @Test fun `recording on with setup owed offers the setup`() {
        assertEquals(MapRecorder(RecordingOffer.SETUP, ready = false, fixWait = null), read(setupComplete = false))
    }

    @Test fun `a track drawing outranks setup revoked during it`() {
        assertEquals(null, read(setupComplete = false, recording = true, hasOpenTrack = true, points = 2).offer)
    }

    @Test fun `a service not yet up shows nothing`() {
        assertEquals(MapRecorder(offer = null, ready = false, fixWait = null), read(tracking = false))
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
