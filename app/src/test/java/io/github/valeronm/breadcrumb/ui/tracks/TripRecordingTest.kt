package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.flatDistance
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.domain.trackSummary
import io.github.valeronm.breadcrumb.location.TrackingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripRecordingTest {

    private val walk = trackSummary(1, ActivityType.WALKING.name, 0, endedAt = 10)
    private val bus = trackSummary(2, ActivityType.WALKING.name, 10, endedAt = null)
    private val recording = Trip(listOf(walk, bus))
    private val finished = Trip(listOf(walk, trackSummary(2, ActivityType.WALKING.name, 10, endedAt = 20)))

    private val fixes = mapOf(1L to listOf(fix(1.0), fix(1.5)), 2L to listOf(fix(2.0), fix(3.0)))

    @Test fun `an earlier part of a recording trip shows the recording's head, where the recording is now`() {
        assertEquals(Coordinate(3.0, 0.0), recordingHead(TripFocus.Part(recording, walk), fixes::get, flatDistance)?.at)
    }

    @Test fun `the part being recorded and the whole trip show its head`() {
        assertEquals(Coordinate(3.0, 0.0), recordingHead(TripFocus.Part(recording, bus), fixes::get, flatDistance)?.at)
        assertEquals(Coordinate(3.0, 0.0), recordingHead(TripFocus.Whole(recording), fixes::get, flatDistance)?.at)
    }

    @Test fun `a finished trip has no head`() {
        assertNull(recordingHead(TripFocus.Whole(finished), fixes::get, flatDistance))
    }

    @Test fun `only a view of the recording follows it`() {
        assertFalse(showsRecording(TripFocus.Part(recording, walk)))
        assertTrue(showsRecording(TripFocus.Part(recording, bus)))
        assertTrue(showsRecording(TripFocus.Whole(recording)))
        assertFalse(showsRecording(TripFocus.Whole(finished)))
    }

    private val waiting = TrackingStatus.State(
        tracking = true,
        recording = true,
        openTrack = TrackingStatus.OpenTrack(id = 2, label = ActivityType.WALKING, startedAt = 10),
        points = 1,
    )

    @Test fun `the part being recorded waits for a position until it has a line`() {
        val part = TripFocus.Part(recording, bus)
        assertEquals(RecordCardState.WAITING_FOR_GPS, recordingWait(part, waiting))
        assertEquals(RecordCardState.NO_GPS_SIGNAL, recordingWait(part, waiting.copy(gpsSuspended = true)))
        assertNull(recordingWait(part, waiting.copy(points = 2)))
    }

    @Test fun `a view with figures of its own does not wait`() {
        assertNull(recordingWait(TripFocus.Part(recording, walk), waiting))
        assertNull(recordingWait(TripFocus.Whole(recording), waiting))
    }

    @Test fun `a part the recorder is no longer recording into does not wait`() {
        val part = TripFocus.Part(recording, bus)
        assertNull(recordingWait(part, waiting.copy(openTrack = waiting.openTrack?.copy(id = 3))))
        assertNull(recordingWait(part, waiting.copy(recording = false, openTrack = null)))
    }

    private fun fix(lat: Double) = TrackPoint(
        trackId = 1, latitude = lat, longitude = 0.0, altitude = null, accuracy = null, speed = null,
        bearing = null, timestamp = 0,
    )
}
