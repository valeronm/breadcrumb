package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.Coordinate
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

    private val state = MyLocationState(
        granted = { granted },
        blocked = { blocked },
        fetch = {
            fetches++
            here
        },
        launch = { block -> runBlocking { block() } },
        onUnavailable = {},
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

    private val start = LocationMark(Coordinate(3.0, 4.0), heading = null)
    private val moved = LocationMark(Coordinate(3.1, 4.1), heading = 90f)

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
        assertEquals(90f, state.mark?.heading)
    }

    @Test fun `while following the map turns to the course and glides to each fix`() {
        state.onLiveFix(start)
        state.goThere()
        assertFalse(state.goTo!!.glide)
        state.onLiveFix(moved)
        assertEquals(90f, state.goTo?.bearing)
        assertTrue(state.goTo!!.glide)
    }

    @Test fun `with no course yet following keeps the map's turn`() {
        state.onLiveFix(start)
        state.goThere()
        assertNull(state.goTo?.bearing)
    }

    @Test fun `a tap that stops following turns the map back to north where it stands`() {
        state.onLiveFix(start)
        state.goThere()
        state.onLiveFix(moved)
        state.goThere()
        assertEquals(moved.at, state.goTo?.at)
        assertEquals(0f, state.goTo?.bearing)
    }

    @Test fun `a fix with no course yet is drawn as the dot`() {
        state.onLiveFix(start)
        state.goThere()
        assertNull(state.mark?.heading)
    }

    @Test fun `a tap while following hides the position`() {
        state.onLiveFix(start)
        state.goThere()
        state.goThere()
        state.onLiveFix(moved)
        assertFalse(state.following)
        assertNull(state.mark)
        assertFalse(state.goTo?.at == moved.at)
    }

    @Test fun `a drag stops following and the pointer keeps moving`() {
        state.onLiveFix(start)
        state.goThere()
        state.onUserMove()
        state.onLiveFix(moved)
        assertFalse(state.following)
        assertEquals(start.at, state.goTo?.at)
        assertEquals(moved.at, state.mark?.at)
        assertEquals(90f, state.mark?.heading)
    }

    @Test fun `a tap after a drag recenters and follows again`() {
        state.onLiveFix(start)
        state.goThere()
        state.onUserMove()
        state.onLiveFix(moved)
        state.goThere()
        assertTrue(state.following)
        assertEquals(moved.at, state.goTo?.at)
    }

    @Test fun `a recording ending while followed leaves its last position as the dot`() {
        state.onLiveFix(moved)
        state.goThere()
        val last = state.goTo
        state.onLiveFix(null)
        assertFalse(state.following)
        assertTrue(last === state.goTo)
        assertEquals(moved.at, state.mark?.at)
        assertNull(state.mark?.heading)
    }

    @Test fun `fixes arriving before a tap show nothing`() {
        state.onLiveFix(start)
        state.onLiveFix(moved)
        assertNull(state.goTo)
        assertNull(state.mark)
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

    @Test fun `a live fix keeps the last course its track reported`() {
        fun fix(lat: Double, bearing: Float?) = TrackPoint(
            trackId = 1, latitude = lat, longitude = 0.0, altitude = null, accuracy = null, speed = null,
            bearing = bearing, timestamp = 0,
        )
        val fix = liveFixOf(listOf(fix(1.0, 45f), fix(2.0, null)))
        assertEquals(Coordinate(2.0, 0.0), fix?.at)
        assertEquals(45f, fix?.heading)
        assertNull(liveFixOf(emptyList()))
    }
}
