package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.data.OnlineRouting
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.tracks.EndTime
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class AddTripStateTest {

    private val utc = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 5, 10)
    private val a = Coordinate(40.0, -8.0)
    private val b = Coordinate(41.0, -8.0)
    private val t0 = 1_778_400_000_000L
    private val hourMs = 3_600_000L

    @Test
    fun `placePin advances from origin to destination then clears picking`() {
        val state = AddTripState(TripDraft(day = day))
        assertEquals(ManualPath.End.ORIGIN, state.picking)
        assertFalse(state.canStopPicking)

        assertTrue(state.placePin(a, "Start"))
        assertEquals(a, state.origin.pin)
        assertEquals("Start", state.origin.placeName)
        assertEquals(ManualPath.End.DESTINATION, state.picking)

        assertTrue(state.placePin(b))
        assertEquals(b, state.destination.pin)
        assertNull(state.destination.placeName)
        assertNull(state.picking)
    }

    @Test
    fun `applyRoute couples the untimed end and bumps frameKey`() {
        val state = AddTripState(
            TripDraft(
                day = day,
                origin = TripDraftEnd(a, "Home", t0),
                destination = TripDraftEnd(b, null, null),
                activity = ActivityType.DRIVING,
            ),
        )
        assertNull(state.picking)
        assertEquals(0, state.frameKey)

        val leg = RoutedLeg(OnlineRouting.Profile.CAR, a, b, listOf(a, b), hourMs)
        state.applyRoute(leg, utc, utc)

        assertEquals(1, state.frameKey)
        assertEquals(leg, state.leg)
        assertEquals(ManualPath.End.ORIGIN, state.keptEnd())
        assertEquals(t0, state.origin.epochIn(utc))
        assertEquals(t0 + hourMs, state.destination.epochIn(utc))
        assertEquals(t0 + hourMs, state.destination.coupledMs)
    }

    @Test
    fun `estimate and restoreTimes toggle coupling when both ends hold own times`() {
        val state = AddTripState(
            TripDraft(
                day = day,
                origin = TripDraftEnd(a, null, t0),
                destination = TripDraftEnd(b, null, t0 + 2 * hourMs),
                activity = ActivityType.DRIVING,
            ),
        )
        val leg = RoutedLeg(OnlineRouting.Profile.CAR, a, b, listOf(a, b), hourMs)
        state.applyRoute(leg, utc, utc)
        assertTrue(state.canEstimate(utc, utc))

        state.estimate(ManualPath.End.ORIGIN, utc, utc)
        assertEquals(ManualPath.End.DESTINATION, state.keptEnd())
        assertEquals(t0 + hourMs, state.origin.epochIn(utc))
        assertFalse(state.canEstimate(utc, utc))

        state.restoreTimes()
        assertNull(state.keptEnd())
        assertEquals(t0, state.origin.epochIn(utc))
        assertEquals(t0 + 2 * hourMs, state.destination.epochIn(utc))
        assertTrue(state.canEstimate(utc, utc))
    }

    @Test
    fun `takeTouching accepts only the track matching the end being picked`() {
        val before = TouchingTrack(emptyList(), ActivityType.WALKING.name, a, t0, placeId = null, precedes = true)
        val after = TouchingTrack(emptyList(), ActivityType.WALKING.name, b, t0 + hourMs, placeId = null, precedes = false)
        val touching = before to after

        val state = AddTripState(TripDraft(day = day))
        assertEquals(ManualPath.End.ORIGIN, state.picking)

        assertFalse(state.takeTouching(after, touching))
        assertNull(state.origin.pin)

        assertTrue(state.takeTouching(before, touching))
        assertEquals(a, state.origin.pin)
        assertEquals(t0, state.origin.epochIn(utc))
        assertEquals(ManualPath.End.DESTINATION, state.picking)

        assertTrue(state.takeTouching(after, touching))
        assertEquals(b, state.destination.pin)
        assertEquals(t0 + hourMs, state.destination.epochIn(utc))
        assertNull(state.picking)
    }

    @Test
    fun `commitTime recouples the opposite end when a road leg is active`() {
        val state = AddTripState(
            TripDraft(
                day = day,
                origin = TripDraftEnd(a, null, t0),
                destination = TripDraftEnd(b, null, null),
                activity = ActivityType.DRIVING,
            ),
        )
        val leg = RoutedLeg(OnlineRouting.Profile.CAR, a, b, listOf(a, b), hourMs)
        state.applyRoute(leg, utc, utc)

        state.editOrigin(date = false, zone = utc, days = null)
        val edit = state.editing!!
        val newOriginMs = t0 + 30 * 60_000L
        state.commitTime(edit, EndTime.Held(newOriginMs), utc, utc)

        assertNull(state.editing)
        assertEquals(newOriginMs, state.origin.epochIn(utc))
        assertEquals(newOriginMs + hourMs, state.destination.epochIn(utc))
    }
}
