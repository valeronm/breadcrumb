package io.github.valeronm.breadcrumb.domain.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecorderWaitTest {

    private fun wait(
        armed: Boolean = true,
        setupComplete: Boolean = true,
        tracking: Boolean = true,
        recording: Boolean = false,
        gpsSuspended: Boolean = false,
        hasOpenTrack: Boolean = false,
    ) = recorderWait(
        cardStateWithSetup(recordCardState(armed, tracking, recording, gpsSuspended, points = 0, hasOpenTrack), setupComplete),
        hasOpenTrack,
    )

    @Test fun `an armed recorder with nothing moving waits for movement`() {
        assertEquals(RecordCardState.WAITING_FOR_MOVEMENT, wait())
    }

    @Test fun `a stretch with no track yet waits for GPS`() {
        assertEquals(RecordCardState.WAITING_FOR_GPS, wait(recording = true))
    }

    @Test fun `a stretch whose GPS the no-fix guard switched off has no signal`() {
        assertEquals(RecordCardState.NO_GPS_SIGNAL, wait(recording = true, gpsSuspended = true))
    }

    @Test fun `an open track is the trip row's, not a wait`() {
        assertNull(wait(recording = true, hasOpenTrack = true))
        assertNull(wait(recording = true, gpsSuspended = true, hasOpenTrack = true))
    }

    @Test fun `nothing is waited for while recording is off or still starting`() {
        assertNull(wait(armed = false))
        assertNull(wait(armed = false, recording = true))
        assertNull(wait(tracking = false))
    }

    @Test fun `a recorder owing setup shows no wait it cannot keep`() {
        assertNull(wait(setupComplete = false))
        assertNull(wait(setupComplete = false, recording = true))
    }
}
