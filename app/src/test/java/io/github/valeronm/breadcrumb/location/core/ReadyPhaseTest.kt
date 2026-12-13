package io.github.valeronm.breadcrumb.location.core

import io.github.valeronm.breadcrumb.domain.ActivityType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Between a moving reading and its track: GPS is on, and the track opens at the first good fix. */
class ReadyPhaseTest : ActivityIngestFixture() {

    @Test fun `a moving reading asks for GPS and opens no track`() {
        val out = reading(ActivityType.WALKING, T0)

        assertTrue(Effect.EnsureGps in out)
        assertTrue(out.none { it is Effect.OpenTrack })
        assertFalse(core.recording)
    }

    @Test fun `the first good fix opens the track at its own time`() {
        reading(ActivityType.WALKING, T0)

        val batch = fix(T0 + 20_000, 0.0)

        assertOpens(ActivityType.WALKING, T0 + 20_000, batch)
        assertTrue(core.recording)
    }

    @Test fun `a track opened by a departure opens at its first good fix as Moving`() {
        departure(T0)

        val batch = fix(T0 + 30_000, 0.0)

        assertOpens(ActivityType.UNKNOWN, T0 + 30_000, batch)
    }

    @Test fun `fixes before the first good one are not written`() {
        reading(ActivityType.WALKING, T0)

        val rejected = fix(T0 + 5_000, 0.0, accuracyM = 500f)
        val opened = fix(T0 + 10_000, 0.0)

        assertTrue(rejected.points.isEmpty())
        assertTrue(rejected.effects.isEmpty())
        assertTrue("the opening fix is written once the row exists", opened.points.isEmpty())
        assertEquals(listOf(T0 + 10_000), openingPoints.map { it.timestamp })
        assertEquals(listOf(TRACK_ID), openingPoints.map { it.trackId })
    }

    @Test fun `fixes after the track opens are written to it`() {
        reading(ActivityType.WALKING, T0)
        fix(T0 + 10_000, 0.0)

        val next = fix(T0 + 11_000, 1.0)

        assertEquals(listOf(TRACK_ID), next.points.map { it.trackId })
    }

    @Test fun `a continued track's first fix starts a segment`() {
        reading(ActivityType.WALKING, T0)

        fix(T0 + 10_000, 0.0, continuedAs = ActivityType.WALKING)
        val next = fix(T0 + 11_000, 1.0)

        assertTrue(openingPoints.single().segmentStart)
        assertFalse(next.points.single().segmentStart)
    }

    @Test fun `a stop before the first good fix closes nothing`() {
        reading(ActivityType.WALKING, T0)

        val out = stop(T0 + MINUTE)

        assertTrue(Effect.StopGps in out)
        assertTrue(out.none { it is Effect.CloseTrack })
        assertFalse(core.underWay)
    }

    @Test fun `a new activity before the first good fix keeps GPS searching for it`() {
        reading(ActivityType.WALKING, T0)
        core.onSearchStarted(E0)

        val out = reading(ActivityType.DRIVING, T0 + 10_000)

        assertTrue(out.none { it is Effect.StopGps || it is Effect.CloseTrack })
        assertOpens(ActivityType.DRIVING, T0 + 20_000, fix(T0 + 20_000, 0.0))
    }

    @Test fun `a give-up before the first good fix keeps the activity waiting`() {
        reading(ActivityType.DRIVING, T0)
        core.onSearchStarted(E0)

        core.onGnssTick(T0 + GIVE_UP_MS, E0 + GIVE_UP_MS, GIVE_UP_MS, settings)
        assertTrue(core.gpsSuspended)
        assertTrue(Effect.EnsureGps in core.onResumeSignal(ResumeSignal.PASSIVE_FIX, E0 + GIVE_UP_MS + 1, settings))
        core.onSearchStarted(E0 + GIVE_UP_MS + 1)

        assertOpens(ActivityType.DRIVING, T0 + 3 * MINUTE, fix(T0 + 3 * MINUTE, 0.0))
    }

    @Test fun `a track opened after a give-up before its first fix starts no segment`() {
        reading(ActivityType.DRIVING, T0)
        core.onSearchStarted(E0)
        core.onGnssTick(T0 + GIVE_UP_MS, E0 + GIVE_UP_MS, GIVE_UP_MS, settings)
        core.onResumeSignal(ResumeSignal.PASSIVE_FIX, E0 + GIVE_UP_MS + 1, settings)
        core.onSearchStarted(E0 + GIVE_UP_MS + 1)

        fix(T0 + 3 * MINUTE, 0.0)

        assertFalse("nothing came before it to break from", openingPoints.single().segmentStart)
    }

    @Test fun `a reading before a departure's first fix names the track it opens`() {
        departure(T0)
        reading(ActivityType.WALKING, T0 + 10_000)

        assertEquals(ActivityType.WALKING, openedBy(fix(T0 + 20_000, 0.0)))
    }

    private fun assertOpens(activity: ActivityType, atMs: Long, batch: ActivityIngest.FixBatch) {
        val open = batch.effects.single() as Effect.OpenTrack
        assertEquals(activity, open.activity)
        assertEquals(atMs, open.startedAt)
        assertEquals(STITCH_WINDOW_MS, open.stitchWindowMs)
    }
}
