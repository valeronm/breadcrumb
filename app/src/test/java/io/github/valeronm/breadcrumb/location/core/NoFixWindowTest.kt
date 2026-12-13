package io.github.valeronm.breadcrumb.location.core

import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.recording.NoFixGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How long a GPS search runs before the recorder gives up on it, and how far each retry backs off. */
class NoFixWindowTest : ActivityIngestFixture() {

    // --- The window ---------------------------------------------------------------

    @Test fun `a drive gives up exactly when its window has run`() {
        drive()

        assertTrue(tick(E0 + GIVE_UP_MS - 1).isEmpty())
        assertTrue(Effect.StopGps in tick(E0 + GIVE_UP_MS))
    }

    @Test fun `a window of zero never gives up, nor waits for a first fix`() {
        walk()

        assertTrue(tick(E0 + 10 * HOUR, giveUpMs = 0).isEmpty())
        assertFalse(core.gpsSuspended)
    }

    @Test fun `an accepted fix runs the window again from that fix`() {
        drive()
        val fixAt = 200_000L
        fix(T0 + fixAt, 0.0)

        assertTrue(tick(E0 + fixAt + GIVE_UP_MS - 1).isEmpty())
        assertTrue(Effect.StopGps in tick(E0 + fixAt + GIVE_UP_MS))
    }

    @Test fun `a search already given up on gives up no second time`() {
        drive()
        tick(E0 + GIVE_UP_MS)

        assertTrue(tick(E0 + 10 * GIVE_UP_MS).isEmpty())
    }

    @Test fun `a retry runs a window of its own`() {
        drive()
        tick(E0 + GIVE_UP_MS)
        val retryAt = E0 + 500_000
        retry(retryAt)

        assertTrue(tick(retryAt + GIVE_UP_MS - 1).isEmpty())
        assertTrue(Effect.StopGps in tick(retryAt + GIVE_UP_MS))
    }

    @Test fun `the veto lapses once the ground stops proving movement`() {
        drive()
        flyFrom(T0, until = T0 + MINUTE)

        assertTrue(core.onGnssTick(T0 + MINUTE, E0 + GIVE_UP_MS, GIVE_UP_MS, settings).isEmpty())
        assertTrue(Effect.StopGps in core.onGnssTick(T0 + 3 * MINUTE, E0 + GIVE_UP_MS + 1, GIVE_UP_MS, settings))
    }

    // --- Backoff --------------------------------------------------------------------

    @Test fun `failed retries back off 2, 4 and 8 minutes, then stay at 8`() {
        drive()

        val gated = (0 until 4).map { n ->
            val probeAt = E0 + n * 1_000_000L
            if (n > 0) retry(probeAt)
            tick(probeAt + GIVE_UP_MS)
            retryGated()
        }

        assertEquals(listOf(120_000L, 240_000L, 480_000L, 480_000L), gated)
    }

    @Test fun `an accepted fix brings the backoff back to its base`() {
        drive()
        tick(E0 + GIVE_UP_MS)
        retry(E0 + 1_000_000)
        tick(E0 + 1_000_000 + GIVE_UP_MS)
        assertEquals("fixture precondition", 240_000L, retryGated())
        retry(E0 + 2_000_000)
        fix(T0 + 2_010_000, 0.0)
        tick(E0 + 2_010_000 + GIVE_UP_MS)
        assertEquals("a loss after a fix holds no retry", ActivityIngest.GiveUp.KeptOpen(0, noFixAtAll = false), core.giveUp)

        retry(E0 + 3_000_000)
        tick(E0 + 3_000_000 + GIVE_UP_MS)

        assertEquals(ActivityIngest.GiveUp.KeptOpen(NoFixGuard.RETRY_BASE_MS, noFixAtAll = true), core.giveUp)
    }

    @Test fun `a new stretch starts back at the base backoff`() {
        drive()
        tick(E0 + GIVE_UP_MS)
        retry(E0 + 1_000_000)
        tick(E0 + 1_000_000 + GIVE_UP_MS)
        assertEquals("fixture precondition", 240_000L, retryGated())
        reading(ActivityType.STILL, T0 + 1_500_000)
        assertFalse("fixture precondition", core.underWay)

        reading(ActivityType.DRIVING, T0 + 1_600_000)
        core.onSearchStarted(E0 + 2_000_000)
        tick(E0 + 2_000_000 + GIVE_UP_MS)

        assertEquals(NoFixGuard.RETRY_BASE_MS, retryGated())
    }

    // --- A walk's wait for its first fix ------------------------------------------------

    @Test fun `a rejected fix ends a walk's first-fix wait, timed from the search's start`() {
        walk()

        assertEquals(10_000L, fix(T0 + 10_000, 0.0, accuracyM = 500f).firstFixWaitedMs)
        assertNull("only the first fix is timed", fix(T0 + 11_000, 0.0, accuracyM = 500f).firstFixWaitedMs)
        assertTrue(tick(E0 + FIRST_FIX_WAIT).isEmpty())
        assertTrue(Effect.StopGps in tick(E0 + GIVE_UP_MS))
    }

    @Test fun `a retry waits for its own first fix`() {
        walk()
        fix(T0 + 10_000, 0.0, accuracyM = 500f)
        tick(E0 + GIVE_UP_MS)
        val retryAt = E0 + 500_000
        retry(retryAt)

        assertTrue(tick(retryAt + FIRST_FIX_WAIT - 1).isEmpty())
        assertTrue(Effect.StopGps in tick(retryAt + FIRST_FIX_WAIT))
    }

    @Test fun `a window shorter than the first-fix wait still bounds it`() {
        walk()

        assertTrue(Effect.StopGps in tick(E0 + 30_000, giveUpMs = 30_000))
    }

    @Test fun `a restarted first-fix wait never outlasts the window`() {
        walk()
        core.onResumeSignal(ResumeSignal.WIFI_LOST, E0 + GIVE_UP_MS - 1, settings)
        assertTrue("fixture precondition", core.firstFixWaitRestarted)

        assertTrue(Effect.StopGps in tick(E0 + GIVE_UP_MS))
    }

    @Test fun `a restart leaves the first fix timed from the search's start`() {
        walk()
        core.onResumeSignal(ResumeSignal.WIFI_LOST, E0 + 50_000, settings)

        assertEquals(70_000L, fix(T0 + 70_000, 0.0).firstFixWaitedMs)
    }

    @Test fun `a fix leaves no first-fix wait for a lost network to restart`() {
        walk()
        fix(T0 + 10_000, 0.0)

        core.onResumeSignal(ResumeSignal.WIFI_LOST, E0 + 50_000, settings)

        assertFalse(core.firstFixWaitRestarted)
    }

    @Test fun `a lost network after a give-up resumes GPS rather than restarting a wait`() {
        walk()
        tick(E0 + FIRST_FIX_WAIT)
        assertTrue("fixture precondition", core.gpsSuspended)

        val out = core.onResumeSignal(ResumeSignal.WIFI_LOST, E0 + FIRST_FIX_WAIT + 1, settings)

        assertTrue(Effect.EnsureGps in out)
        assertFalse(core.firstFixWaitRestarted)
    }

    @Test fun `a walk continued onto a Moving track waits for a retry's first fix`() {
        walk()
        fix(T0 + 10_000, 0.0, continuedAs = ActivityType.UNKNOWN)
        tick(E0 + 10_000 + GIVE_UP_MS)
        assertTrue("fixture precondition", core.gpsSuspended)
        val retryAt = E0 + 500_000
        retry(retryAt)

        assertTrue(tick(retryAt + FIRST_FIX_WAIT - 1).isEmpty())
        assertTrue(Effect.StopGps in tick(retryAt + FIRST_FIX_WAIT))
    }

    private fun drive() {
        reading(ActivityType.DRIVING, T0)
        core.onSearchStarted(E0)
    }

    private fun walk() {
        reading(ActivityType.WALKING, T0)
        core.onSearchStarted(E0)
    }

    /** A satellite tick at [elapsedMs], with wall time moving in step with it from [T0]. */
    private fun tick(elapsedMs: Long, giveUpMs: Long = GIVE_UP_MS): List<Effect> =
        core.onGnssTick(T0 + (elapsedMs - E0), elapsedMs, giveUpMs, settings)

    /** A passive fix asks for GPS past any backoff, and the dispatcher starts the search at once. */
    private fun retry(atElapsedMs: Long) {
        assertTrue(Effect.EnsureGps in core.onResumeSignal(ResumeSignal.PASSIVE_FIX, atElapsedMs, settings))
        core.onSearchStarted(atElapsedMs)
    }

    private fun retryGated(): Long = (core.giveUp as ActivityIngest.GiveUp.KeptOpen).retryGatedMs

    private companion object {
        const val FIRST_FIX_WAIT = NoFixGuard.FIRST_FIX_WAIT_MS
    }
}
