package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.tracks.Speed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The no-fix give-up guard: when to abandon a fixless GPS probe, and which signals restart one. */
class NoFixGuardTest {

    private val GIVE_UP_MS = 240_000L // the default 4-minute window

    // --- Giving up ---------------------------------------------------------

    @Test fun `does not give up before the window`() {
        val g = probing()
        assertFalse(g.shouldGiveUp(GIVE_UP_MS - 1, GIVE_UP_MS))
    }

    @Test fun `gives up once the window passes with nothing accepted`() {
        val g = probing()
        assertTrue(g.shouldGiveUp(GIVE_UP_MS, GIVE_UP_MS))
    }

    @Test fun `a give-up window of zero disables the guard`() {
        val g = probing()
        assertFalse(g.shouldGiveUp(10_000_000, 0))
    }

    @Test fun `an accepted fix restarts the window`() {
        val g = probing()
        g.onFixAccepted(200_000)
        assertFalse(g.shouldGiveUp(200_000 + GIVE_UP_MS - 1, GIVE_UP_MS))
        assertTrue(g.shouldGiveUp(200_000 + GIVE_UP_MS, GIVE_UP_MS))
    }

    @Test fun `never gives up while already suspended`() {
        val g = probing()
        g.onGaveUp(GIVE_UP_MS)
        assertFalse(g.shouldGiveUp(GIVE_UP_MS * 10, GIVE_UP_MS))
    }

    @Test fun `a new probe restarts the window`() {
        val g = probing()
        g.onGaveUp(GIVE_UP_MS)
        g.onProbeStarted(500_000)
        assertFalse(g.shouldGiveUp(500_000 + GIVE_UP_MS - 1, GIVE_UP_MS))
        assertTrue(g.shouldGiveUp(500_000 + GIVE_UP_MS, GIVE_UP_MS))
    }

    // --- Suspension and resume signals --------------------------------------

    @Test fun `giving up suspends and a new probe clears it`() {
        val g = probing()
        assertFalse(g.suspended)
        g.onGaveUp(GIVE_UP_MS)
        assertTrue(g.suspended)
        g.onProbeStarted(GIVE_UP_MS + 1_000)
        assertFalse(g.suspended)
    }

    @Test fun `no signal probes while not suspended`() {
        val g = probing()
        assertFalse(g.shouldProbe(1_000_000, respectBackoff = true))
        assertFalse(g.shouldProbe(1_000_000, respectBackoff = false))
    }

    @Test fun `motion respects the backoff gate`() {
        val g = probing()
        g.onGaveUp(0) // gate = 120s
        assertFalse(g.shouldProbe(119_999, respectBackoff = true))
        assertTrue(g.shouldProbe(120_000, respectBackoff = true))
    }

    @Test fun `a transition or passive fix bypasses the gate`() {
        val g = probing()
        g.onGaveUp(0)
        assertTrue(g.shouldProbe(1, respectBackoff = false))
    }

    @Test fun `pausing or closing clears the suspension`() {
        val g = probing()
        g.onGaveUp(0)
        g.onStopped()
        assertFalse(g.suspended)
        assertFalse(g.shouldProbe(1_000_000, respectBackoff = false))
    }

    // --- Backoff progression ------------------------------------------------

    @Test fun `consecutive failed probes back off 2-4-8 minutes, capped`() {
        val g = probing()
        assertEquals(120_000, g.onGaveUp(0))
        g.onProbeStarted(1_000_000)
        assertEquals(240_000, g.onGaveUp(1_240_000))
        g.onProbeStarted(2_000_000)
        assertEquals(480_000, g.onGaveUp(2_240_000))
        g.onProbeStarted(3_000_000)
        assertEquals(480_000, g.onGaveUp(3_240_000)) // capped
    }

    @Test fun `an accepted fix resets the backoff progression`() {
        val g = probing()
        g.onGaveUp(0)
        g.onProbeStarted(1_000_000)
        g.onGaveUp(1_240_000) // 2nd failure → 240s
        g.onProbeStarted(2_000_000)
        g.onFixAccepted(2_010_000)
        g.onGaveUp(3_000_000)
        g.onProbeStarted(3_000_010)
        // Back to the base gate: the receiver had converged in between.
        assertEquals(120_000, g.onGaveUp(3_240_010))
    }

    @Test fun `a loss after an accepted fix holds no motion retry`() {
        val g = probing()
        g.onFixAccepted(10_000)
        assertEquals(0, g.onGaveUp(10_000 + GIVE_UP_MS))
        assertTrue(g.shouldProbe(10_000 + GIVE_UP_MS, respectBackoff = true))
    }

    @Test fun `a new track resets the backoff progression`() {
        val g = probing()
        g.onGaveUp(0)
        g.onProbeStarted(1_000_000)
        g.onGaveUp(1_240_000) // 2nd failure → 240s
        g.onStopped()
        g.onTrackOpened()
        g.onProbeStarted(2_000_000)
        assertEquals(120_000, g.onGaveUp(2_240_000)) // fresh track → base gate again
    }

    @Test fun `custom base and cap are honored`() {
        val g = NoFixGuard(retryBaseMs = 1_000, retryCapMs = 3_000)
        g.onProbeStarted(0)
        assertEquals(1_000, g.onGaveUp(0))
        g.onProbeStarted(1)
        assertEquals(2_000, g.onGaveUp(1))
        g.onProbeStarted(2)
        assertEquals(3_000, g.onGaveUp(2)) // 4_000 capped to 3_000
    }

    // --- The measured-ground veto -------------------------------------------
    // Everything above is the guard as it was before the recorder had a second witness, and stays
    // unedited: an untouched green test pins the behavior `Motion.Unknown` has to reproduce.

    @Test fun `moving ground vetoes the give-up`() {
        // The starved-guard case: a carried journey whose fixes are all rejected against a
        // pedestrian ceiling never calls onFixAccepted, so the guard times out under perfect
        // reception. Turning GPS off there loses the journey the cross-check exists to keep.
        val g = probing()
        assertTrue(g.shouldGiveUp(240_000, 240_000))
        assertFalse(g.shouldGiveUp(240_000, 240_000, Motion.Moving(Speed.mps(6.0))))
    }

    @Test fun `a standstill gives up as before`() {
        val g = probing()
        assertTrue(g.shouldGiveUp(240_000, 240_000, Motion.Stopped))
        assertTrue(g.shouldGiveUp(240_000, 240_000, Motion.Unknown))
    }

    @Test fun `the veto lapses with the verdict, it does not suspend the guard`() {
        // Nothing is remembered: once the ground stops being provably in motion the same timed-out
        // probe gives up, rather than the veto having consumed it.
        val g = probing()
        assertFalse(g.shouldGiveUp(300_000, 240_000, Motion.Moving(Speed.mps(6.0))))
        assertTrue(g.shouldGiveUp(300_000, 240_000, Motion.Unknown))
    }

    // --- The first-fix wait ---------------------------------------------------

    private val wait = NoFixGuard.FIRST_FIX_WAIT_MS

    @Test fun `with no fix at all the probe gives up at the first-fix wait`() {
        val g = probing()
        assertFalse(g.shouldGiveUp(wait - 1, GIVE_UP_MS, firstFixWaitMs = wait))
        assertTrue(g.shouldGiveUp(wait, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `a rejected fix ends the first-fix wait`() {
        val g = probing()
        assertEquals(10_000L, g.onFixReceived(10_000))
        assertNull("only the first fix is timed", g.onFixReceived(11_000))
        assertFalse(g.shouldGiveUp(wait, GIVE_UP_MS, firstFixWaitMs = wait))
        assertTrue(g.shouldGiveUp(GIVE_UP_MS, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `after an accepted fix a loss waits the whole window`() {
        val g = probing()
        g.onFixAccepted(10_000)
        assertFalse(g.shouldGiveUp(10_000 + GIVE_UP_MS - 1, GIVE_UP_MS, firstFixWaitMs = wait))
        assertTrue(g.shouldGiveUp(10_000 + GIVE_UP_MS, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `each probe waits for its own first fix`() {
        val g = probing()
        g.onFixReceived(10_000)
        g.onGaveUp(GIVE_UP_MS)
        g.onProbeStarted(500_000)
        assertTrue(g.shouldGiveUp(500_000 + wait, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `a window of zero disables the first-fix wait too`() {
        assertFalse(probing().shouldGiveUp(10_000_000, 0, firstFixWaitMs = wait))
    }

    @Test fun `the first-fix wait never outlasts a shorter window`() {
        assertTrue(probing().shouldGiveUp(30_000, 30_000, firstFixWaitMs = wait))
    }

    @Test fun `a restarted first-fix wait runs from the restart`() {
        val g = probing()
        assertTrue(g.restartFirstFixWait(50_000, wait))
        assertFalse(g.shouldGiveUp(50_000 + wait - 1, GIVE_UP_MS, firstFixWaitMs = wait))
        assertTrue(g.shouldGiveUp(50_000 + wait, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `a restarted first-fix wait never outlasts the window`() {
        val g = probing()
        g.restartFirstFixWait(GIVE_UP_MS - 1, wait)
        assertTrue(g.shouldGiveUp(GIVE_UP_MS, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `a restart leaves the first fix timed from the probe's start`() {
        val g = probing()
        g.restartFirstFixWait(50_000, wait)
        assertEquals(70_000L, g.onFixReceived(70_000))
    }

    @Test fun `a probe with no first-fix wait has none to restart`() {
        assertFalse(probing().restartFirstFixWait(50_000, 0))
    }

    @Test fun `a fix leaves no first-fix wait to restart`() {
        val g = probing()
        g.onFixReceived(10_000)
        assertFalse(g.restartFirstFixWait(50_000, wait))
    }

    @Test fun `a suspended probe has no first-fix wait to restart`() {
        val g = probing()
        g.onGaveUp(wait)
        assertFalse(g.restartFirstFixWait(wait + 1, wait))
    }

    @Test fun `a new probe's first-fix wait runs from its own start`() {
        val g = probing()
        g.restartFirstFixWait(50_000, wait)
        g.onGaveUp(50_000 + wait)
        g.onProbeStarted(500_000)
        assertFalse(g.shouldGiveUp(500_000 + wait - 1, GIVE_UP_MS, firstFixWaitMs = wait))
        assertTrue(g.shouldGiveUp(500_000 + wait, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `moving ground vetoes the first-fix wait`() {
        assertFalse(probing().shouldGiveUp(wait, GIVE_UP_MS, Motion.Moving(Speed.mps(6.0)), wait))
    }

    @Test fun `only a foot track waits for a first fix`() {
        assertEquals(wait, NoFixGuard.firstFixWaitFor(ActivityType.WALKING))
        assertEquals(wait, NoFixGuard.firstFixWaitFor(ActivityType.RUNNING))
        for (activity in listOf(ActivityType.DRIVING, ActivityType.CYCLING, ActivityType.UNKNOWN, null)) {
            assertEquals("$activity", 0L, NoFixGuard.firstFixWaitFor(activity))
        }
    }

    /** A guard with a probe running since t=0. */
    private fun probing(): NoFixGuard = NoFixGuard().apply { onProbeStarted(0) }
}
