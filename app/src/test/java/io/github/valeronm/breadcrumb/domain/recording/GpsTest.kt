package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.domain.ActivityType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsTest {

    @Test fun `a standstill gives up as before`() {
        val g = Gps.Requested.searchStarted(0)
        assertTrue(g.shouldGiveUp(240_000, 240_000, Motion.Stopped))
        assertTrue(g.shouldGiveUp(240_000, 240_000, Motion.Unknown))
    }

    @Test fun `only a foot track waits for a first fix`() {
        val wait = NoFixGuard.FIRST_FIX_WAIT_MS
        assertEquals(wait, NoFixGuard.firstFixWaitFor(ActivityType.WALKING))
        assertEquals(wait, NoFixGuard.firstFixWaitFor(ActivityType.RUNNING))
        for (activity in listOf(ActivityType.DRIVING, ActivityType.CYCLING, ActivityType.UNKNOWN, null)) {
            assertEquals("$activity", 0L, NoFixGuard.firstFixWaitFor(activity))
        }
    }
}
