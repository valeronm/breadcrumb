package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.domain.ActivityType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The no-fix guard: when to abandon a fixless GPS search, and which signals restart one. */
class GpsTest {

    private val GIVE_UP_MS = 240_000L // the default 4-minute window

    private val wait = NoFixGuard.FIRST_FIX_WAIT_MS

    // --- Backoff progression ------------------------------------------------

    @Test fun `consecutive failed searches back off 2-4-8 minutes, capped`() {
        val first = searching().gaveUp(0)
        assertEquals(120_000, first.retryFromMs)
        val second = first.searchStarted(1_000_000).gaveUp(1_240_000)
        assertEquals(240_000, second.retryFromMs - 1_240_000)
        val third = second.searchStarted(2_000_000).gaveUp(2_240_000)
        assertEquals(480_000, third.retryFromMs - 2_240_000)
        val fourth = third.searchStarted(3_000_000).gaveUp(3_240_000)
        assertEquals(480_000, fourth.retryFromMs - 3_240_000) // capped
    }

    @Test fun `an accepted fix resets the backoff progression`() {
        val second = searching().gaveUp(0).searchStarted(1_000_000).gaveUp(1_240_000) // 2nd failure → 240s
        val afterFix = running(second.searchStarted(2_000_000).accepted(2_010_000)).gaveUp(3_000_000)
        // Back to the base gate: the receiver had converged in between.
        assertEquals(120_000, afterFix.searchStarted(3_000_010).gaveUp(3_240_010).retryFromMs - 3_240_010)
    }

    @Test fun `a loss after an accepted fix holds no motion retry`() {
        val g = running(searching().accepted(10_000)).gaveUp(10_000 + GIVE_UP_MS)
        assertEquals(10_000 + GIVE_UP_MS, g.retryFromMs)
        assertTrue(g.maySearch(10_000 + GIVE_UP_MS, respectBackoff = true))
    }

    // --- The measured-ground verdict -----------------------------------------

    @Test fun `a standstill gives up as before`() {
        val g = searching()
        assertTrue(g.shouldGiveUp(240_000, 240_000, Motion.Stopped))
        assertTrue(g.shouldGiveUp(240_000, 240_000, Motion.Unknown))
    }

    // --- The first-fix wait ---------------------------------------------------

    @Test fun `a restarted first-fix wait runs from the restart`() {
        val g = running(searching().restartedWait(50_000, wait))
        assertFalse(g.shouldGiveUp(50_000 + wait - 1, GIVE_UP_MS, firstFixWaitMs = wait))
        assertTrue(g.shouldGiveUp(50_000 + wait, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `a restarted first-fix wait never outlasts the window`() {
        val g = running(searching().restartedWait(GIVE_UP_MS - 1, wait))
        assertTrue(g.shouldGiveUp(GIVE_UP_MS, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `a restart leaves the first fix timed from the search's start`() {
        assertEquals(70_000L, searching().restartedWait(50_000, wait)?.firstFixWaited(70_000))
    }

    @Test fun `a search with no first-fix wait has none to restart`() {
        assertNull(searching().restartedWait(50_000, 0))
    }

    @Test fun `a fix leaves no first-fix wait to restart`() {
        assertNull(searching().received().restartedWait(50_000, wait))
    }

    @Test fun `a suspended search has no first-fix wait to restart`() {
        assertNull(searching().gaveUp(wait).restartedWait(wait + 1, wait))
    }

    @Test fun `a new search's first-fix wait runs from its own start`() {
        val g = running(searching().restartedWait(50_000, wait)).gaveUp(50_000 + wait).searchStarted(500_000)
        assertFalse(g.shouldGiveUp(500_000 + wait - 1, GIVE_UP_MS, firstFixWaitMs = wait))
        assertTrue(g.shouldGiveUp(500_000 + wait, GIVE_UP_MS, firstFixWaitMs = wait))
    }

    @Test fun `only a foot track waits for a first fix`() {
        assertEquals(wait, NoFixGuard.firstFixWaitFor(ActivityType.WALKING))
        assertEquals(wait, NoFixGuard.firstFixWaitFor(ActivityType.RUNNING))
        for (activity in listOf(ActivityType.DRIVING, ActivityType.CYCLING, ActivityType.UNKNOWN, null)) {
            assertEquals("$activity", 0L, NoFixGuard.firstFixWaitFor(activity))
        }
    }

    /** A search running since t=0. */
    private fun searching(): Gps.Searching = Gps.Requested.searchStarted(0)

    private fun running(gps: Gps?): Gps.Running = gps as Gps.Running
}
