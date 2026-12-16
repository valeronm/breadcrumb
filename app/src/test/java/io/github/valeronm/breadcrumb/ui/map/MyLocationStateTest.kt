package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.flatDistance
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyLocationStateTest {

    private val here = Coordinate(1.0, -2.0)

    private var granted = false
    private var blocked = false
    private var asks = 0
    private var fetches = 0

    private val kept = object : FollowKeeper {
        override var following = false
        var refits = 0

        override fun refit() {
            refits++
        }
    }

    private val state = newState()

    private fun newState(
        fetch: suspend () -> Coordinate? = {
            fetches++
            here
        },
    ) = MyLocationState(
        granted = { granted },
        blocked = { blocked },
        fetch = fetch,
        launch = { block -> runBlocking { block() } },
        onUnavailable = {},
        keeper = kept,
    ).apply { ask = { asks++ } }

    @Test fun `with location granted a tap goes to the phone's position`() {
        granted = true
        state.goThere()
        assertEquals(here, state.goTo?.at)
        assertEquals(0, asks)
    }

    @Test fun `without it a tap asks Android and fetches nothing`() {
        state.goThere()
        assertEquals(1, asks)
        assertEquals(0, fetches)
        assertNull(state.goTo)
    }

    @Test fun `a grant carries the tap through to the map`() {
        state.goThere()
        granted = true
        state.onAnswered()
        assertEquals(here, state.goTo?.at)
        assertEquals(1, asks)
    }

    @Test fun `a refusal leaves the map where it is`() {
        state.goThere()
        state.onAnswered()
        assertNull(state.goTo)
        assertEquals(1, asks)
    }

    @Test fun `once Android stops asking a tap offers the app's settings instead`() {
        blocked = true
        state.goThere()
        assertTrue(state.showingSettingsDialog)
        assertEquals(0, asks)
    }

    @Test fun `a granted location is never sent to settings`() {
        granted = true
        blocked = true
        state.goThere()
        assertFalse(state.showingSettingsDialog)
        assertEquals(1, fetches)
    }

    private val start = LocationMark.Head(Coordinate(3.0, 4.0), heading = null)
    private val moved = LocationMark.Head(Coordinate(3.1, 4.1), heading = 90f)

    @Test fun `with a recording open a tap follows its newest fix without asking the platform`() {
        state.onLiveFix(start)
        state.goThere()
        assertTrue(state.following)
        assertEquals(start.at, state.goTo?.at)
        assertEquals(start.at, state.mark?.at)
        assertEquals(0, fetches)
    }

    @Test fun `while following each new fix moves the map and turns the pointer`() {
        state.onLiveFix(start)
        state.goThere()
        state.onLiveFix(moved)
        assertEquals(moved.at, state.goTo?.at)
        assertEquals(90f, (state.mark as? LocationMark.Head)?.heading)
    }

    @Test fun `following glides to the head, then turns to the course and glides to each fix`() {
        state.onLiveFix(start)
        state.goThere()
        assertTrue(state.goTo!!.glide)
        state.onLiveFix(moved)
        assertEquals(90f, state.goTo?.bearing)
        assertTrue(state.goTo!!.glide)
    }

    @Test fun `following zooms by the recording's speed, out as it speeds up`() {
        state.onLiveFix(LocationMark.Head(start.at, heading = null, speedMps = 1.4))
        state.goThere()
        assertEquals(17.0, state.goTo?.zoom)
        state.onLiveFix(LocationMark.Head(moved.at, heading = 90f, speedMps = 30.0))
        assertEquals(13.5, state.goTo?.zoom)
    }

    @Test fun `a one-shot position keeps the map's zoom rule`() {
        granted = true
        state.goThere()
        assertNull(state.goTo?.zoom)
    }

    @Test fun `opening the recording follows its newest fix`() {
        state.onLiveFix(start)
        state.followLive()
        assertTrue(state.following)
        assertEquals(start.at, state.goTo?.at)
    }

    @Test fun `opening the recording before its first fix follows from that fix`() {
        state.followLive()
        assertFalse(state.following)
        state.onLiveFix(start)
        assertTrue(state.following)
        assertEquals(start.at, state.goTo?.at)
    }

    @Test fun `the refit to the opened trip's frame does not stop following past the next fix`() {
        state.onLiveFix(start)
        state.followLive()
        state.onUserMove(byGesture = false)
        state.onLiveFix(moved)
        assertTrue(state.following)
        assertEquals(moved.at, state.goTo?.at)
    }

    @Test fun `the refit to the opened trip's frame is followed back to the newest fix at once`() {
        state.onLiveFix(moved)
        state.followLive()
        state.onUserMove(byGesture = false)
        assertTrue(state.following)
        assertEquals(moved.at, state.goTo?.at)
        assertEquals(90f, state.goTo?.bearing)
    }

    @Test fun `a fix landing before the opened trip's fit leaves the fit followed back`() {
        state.onLiveFix(start)
        state.followLive()
        state.onLiveFix(moved)
        state.onUserMove(byGesture = false)
        assertTrue(state.following)
        assertEquals(moved.at, state.goTo?.at)
    }

    @Test fun `the opened trip's fit before its first fix leaves that fix followed`() {
        state.followLive()
        state.onUserMove(byGesture = false)
        state.onLiveFix(start)
        assertTrue(state.following)
    }

    @Test fun `a drag right after opening the recording stops following for good`() {
        state.onLiveFix(start)
        state.followLive()
        state.onUserMove(byGesture = true)
        state.onLiveFix(moved)
        assertFalse(state.following)
    }

    @Test fun `once following has taken a fix a drag stops it`() {
        state.onLiveFix(start)
        state.followLive()
        state.onLiveFix(moved)
        state.onUserMove(byGesture = true)
        state.onLiveFix(start)
        assertFalse(state.following)
    }

    @Test fun `leaving the recording's trip stops following and waits for no fix`() {
        state.followLive()
        state.leaveLive()
        state.onLiveFix(start)
        assertFalse(state.following)
        state.followLive()
        state.leaveLive()
        assertFalse(state.following)
    }

    @Test fun `with no course yet following keeps the map's turn`() {
        state.onLiveFix(start)
        state.goThere()
        assertNull(state.goTo?.bearing)
    }

    @Test fun `a tap that stops following frames the map again rather than moving it to the fix`() {
        state.onLiveFix(start)
        state.goThere()
        state.onLiveFix(moved)
        val followed = state.goTo
        state.goThere()
        assertTrue(followed === state.goTo)
        assertEquals(1, kept.refits)
    }

    @Test fun `while a recording runs taps only start and stop following, the position staying shown`() {
        state.onLiveFix(start)
        repeat(2) {
            state.goThere()
            assertTrue(state.following)
            state.goThere()
            assertFalse(state.following)
            assertEquals(start.at, state.mark?.at)
        }
        state.onLiveFix(moved)
        assertEquals(moved.at, state.mark?.at)
        assertFalse(state.goTo?.at == moved.at)
    }

    @Test fun `a state built again over the kept flag goes on following the recording`() {
        state.onLiveFix(start)
        state.goThere()
        val returned = newState()
        returned.onLiveFix(moved)
        assertTrue(returned.following)
        assertEquals(moved.at, returned.goTo?.at)
    }

    @Test fun `a state built again over the kept flag stays still once following was stopped`() {
        state.onLiveFix(start)
        state.goThere()
        state.goThere()
        val returned = newState()
        returned.onLiveFix(moved)
        assertFalse(returned.following)
        assertNull(returned.goTo)
    }

    @Test fun `a kept flag with no recording to follow on return is let go, framing the map again`() {
        state.onLiveFix(start)
        state.goThere()
        val returned = newState()
        returned.onLiveFix(null)
        assertFalse(returned.following)
        assertEquals(1, kept.refits)
    }

    @Test fun `a recording's fix shows as its head, with no course until one is reported`() {
        state.onLiveFix(start)
        assertNull((state.mark as LocationMark.Head).heading)
    }

    @Test fun `a recording's fix shows as its head, turned to its course`() {
        state.onLiveFix(moved)
        assertEquals(90f, (state.mark as LocationMark.Head).heading)
    }

    @Test fun `a one-shot position shows as the phone's`() {
        granted = true
        state.goThere()
        assertTrue(state.mark is LocationMark.Phone)
    }

    @Test fun `a drag stops following and the pointer keeps moving`() {
        state.onLiveFix(start)
        state.goThere()
        state.onUserMove(byGesture = true)
        assertEquals(0, kept.refits)
        state.onLiveFix(moved)
        assertFalse(state.following)
        assertEquals(start.at, state.goTo?.at)
        assertEquals(moved.at, state.mark?.at)
        assertEquals(90f, (state.mark as? LocationMark.Head)?.heading)
    }

    @Test fun `a tap after a drag recenters and follows again`() {
        state.onLiveFix(start)
        state.goThere()
        state.onUserMove(byGesture = true)
        state.onLiveFix(moved)
        state.goThere()
        assertTrue(state.following)
        assertEquals(moved.at, state.goTo?.at)
    }

    @Test fun `a recording ending while followed hides the position and frames the map again`() {
        state.onLiveFix(moved)
        state.goThere()
        val last = state.goTo
        state.onLiveFix(null)
        assertFalse(state.following)
        assertTrue(last === state.goTo)
        assertNull(state.mark)
        assertEquals(1, kept.refits)
    }

    @Test fun `a recording ending unfollowed leaves the map to its own frame`() {
        state.onLiveFix(moved)
        state.onLiveFix(null)
        assertEquals(0, kept.refits)
    }

    @Test fun `a recording's fixes are shown before any tap, without moving the map`() {
        state.onLiveFix(start)
        state.onLiveFix(moved)
        assertNull(state.goTo)
        assertFalse(state.following)
        assertEquals(moved.at, state.mark?.at)
    }

    @Test fun `a recording starting after the position was hidden shows it again`() {
        granted = true
        state.goThere()
        state.goThere()
        state.onLiveFix(start)
        assertEquals(start.at, state.mark?.at)
    }

    @Test fun `with no recording a tap finds one fix and does not follow`() {
        granted = true
        state.goThere()
        assertFalse(state.following)
        assertEquals(here, state.mark?.at)
        assertEquals(1, fetches)
    }

    @Test fun `with no recording a second tap hides the dot`() {
        granted = true
        state.goThere()
        state.goThere()
        assertNull(state.mark)
        assertEquals(1, fetches)
    }

    @Test fun `a recording that starts after a one-shot tap moves the dot but not the map`() {
        granted = true
        state.goThere()
        state.onLiveFix(moved)
        assertFalse(state.following)
        assertEquals(here, state.goTo?.at)
        assertEquals(moved.at, state.mark?.at)
    }

    @Test fun `a recording ending after a one-shot tap shows no position, not the older one`() {
        granted = true
        state.goThere()
        state.onLiveFix(moved)
        state.onLiveFix(null)
        assertNull(state.mark)
    }

    @Test fun `a recording opening while a one-shot position is fetched keeps its head shown`() {
        granted = true
        lateinit var opening: MyLocationState
        opening = newState(
            fetch = {
                opening.onLiveFix(moved)
                here
            },
        )
        opening.goThere()
        assertEquals(moved, opening.mark)
    }

    @Test fun `a live fix heads the way its track went, not the course it reported`() {
        fun fix(lat: Double, bearing: Float?) = TrackPoint(
            trackId = 1, latitude = lat, longitude = 0.0, altitude = null, accuracy = null, speed = null,
            bearing = bearing, timestamp = 0,
        )
        val fix = liveFixOf(listOf(fix(1.0, 45f), fix(2.0, null)), flatDistance)
        assertEquals(Coordinate(2.0, 0.0), fix?.at)
        assertEquals(0f, fix!!.heading!!, 0.5f)
        assertNull(liveFixOf(emptyList(), flatDistance))
    }
}
