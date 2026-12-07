package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.OpenTrackFixes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTrackTest {

    private val open = TrackingStatus.OpenTrack(id = 7, label = ActivityType.WALKING, startedAt = 1_000)
    private val fixes = listOf(fix(2_000), fix(5_000), fix(9_000))

    @Test fun `the trip being recorded has no end, and stands at the recorder's distance`() {
        val live = liveTrackOn(null, open, distanceMeters = 1_234.0, OpenTrackFixes(7, fixes), ::timesAsAltitudes)

        assertNull(live.summary.endedAt)
        assertEquals(1_234.0, live.summary.distanceMeters, 0.0)
        assertEquals(ActivityType.WALKING.name, live.summary.activityType)
        assertEquals(1_000L, live.summary.startedAt)
        assertEquals(fixes, live.points.good)
        assertEquals(listOf(2_000.0, 5_000.0, 9_000.0), live.points.shownAltitudes)
    }

    @Test fun `fixes read for another track are not the recording's`() {
        val live = liveTrackOn(null, open, distanceMeters = 0.0, OpenTrackFixes(8, fixes), ::timesAsAltitudes)

        assertEquals(emptyList<TrackPoint>(), live.points.good)
    }

    @Test fun `a recording's stats run to its last fix read so far`() {
        val live = live()

        assertEquals(9_000L, statsEnd(Trip(live.summary), mapOf(7L to live.points)))
    }

    @Test fun `a finished trip's stats run to its end`() {
        val finished = live().summary.copy(endedAt = 20_000)

        assertEquals(20_000L, statsEnd(Trip(finished), mapOf(7L to live().points)))
    }

    @Test fun `altitudes already worked out are kept as the recording's fixes are read on`() {
        val worked = mutableListOf<Long>()
        val shown = { points: List<TrackPoint> ->
            worked += points.map { it.timestamp }
            timesAsAltitudes(points)
        }
        val held = liveTrackOn(null, open, distanceMeters = 0.0, OpenTrackFixes(7, fixes.take(2)), shown)

        val live = liveTrackOn(held, open, distanceMeters = 0.0, OpenTrackFixes(7, fixes.take(2) + fixes.last()), shown)

        assertEquals(listOf(2_000.0, 5_000.0, 9_000.0), live.points.shownAltitudes)
        assertEquals(listOf(2_000L, 5_000L, 9_000L), worked)
    }

    @Test fun `fixes read again from the start have every altitude worked out again`() {
        val held = liveTrackOn(null, open, distanceMeters = 0.0, OpenTrackFixes(7, fixes.take(2)), { points -> points.map { 0.0 } })

        val live = liveTrackOn(held, open, distanceMeters = 0.0, OpenTrackFixes(7, fixes.map { it.copy() }), ::timesAsAltitudes)

        assertEquals(listOf(2_000.0, 5_000.0, 9_000.0), live.points.shownAltitudes)
    }

    // Not listOf(): it hands both reads the one empty list.
    private val read: List<TrackSummary> = ArrayList()
    private val readAgain: List<TrackSummary> = ArrayList()

    @Test fun `a recording just stopped stays until the tracks are read again`() {
        val stopped = StoppedRecording()
        stopped.present(resolved = true, live = true, read)

        assertTrue(stopped.present(resolved = false, live = false, read))
        assertTrue(stopped.present(resolved = false, live = false, read))
        assertFalse(stopped.present(resolved = false, live = false, readAgain))
    }

    @Test fun `a finished trip that leaves the tracks is gone at once`() {
        val stopped = StoppedRecording()
        stopped.present(resolved = true, live = false, read)

        assertFalse(stopped.present(resolved = false, live = false, read))
    }

    private fun live() = liveTrackOn(null, open, distanceMeters = 0.0, OpenTrackFixes(7, fixes), ::timesAsAltitudes)

    private fun timesAsAltitudes(points: List<TrackPoint>): List<Double?> = points.map { it.timestamp.toDouble() }

    private fun fix(atMs: Long) = TrackPoint(
        trackId = 7,
        latitude = 1.0,
        longitude = -2.0,
        altitude = null,
        accuracy = null,
        speed = null,
        bearing = null,
        timestamp = atMs,
    )
}
