package io.github.valeronm.breadcrumb.ui.maptab

import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.places.TripPlaces
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.ui.map.GapLine
import io.github.valeronm.breadcrumb.ui.map.GapOverlay
import io.github.valeronm.breadcrumb.ui.map.MapInsets
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.PlaceMarker
import io.github.valeronm.breadcrumb.ui.map.StayOverlay
import io.github.valeronm.breadcrumb.ui.map.StayTouching
import io.github.valeronm.breadcrumb.ui.map.stayFrame
import io.github.valeronm.breadcrumb.ui.tracks.TouchingTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MapTabContentTest {

    @Test fun `the frame is the day's lines and places, not every place`() {
        val frame = mapTabFrame(listOf(A), listOf(B), allPlaces = listOf(C), opening = true)
        assertEquals(listOf(A, B), frame)
    }

    @Test fun `a page opening on an empty day frames every place`() {
        assertEquals(listOf(C), mapTabFrame(emptyList(), emptyList(), listOf(C), opening = true))
    }

    @Test fun `an empty day reached later frames nothing`() {
        assertEquals(emptyList<Coordinate>(), mapTabFrame(emptyList(), emptyList(), listOf(C), opening = false))
    }

    @Test fun `the first day framed is still the opening`() {
        assertEquals(MapFraming(DAY, pastOpening = false), MapFraming().framed(DAY, 0))
    }

    @Test fun `framing the same day again changes nothing`() {
        val framing = MapFraming().framed(DAY, 0)
        assertEquals(framing, framing.framed(DAY, 0))
    }

    @Test fun `a home request frames the shown day again`() {
        val framing = MapFraming().framed(DAY, 0)
        val home = framing.framed(DAY, home = 1)
        assertEquals(MapFraming(DAY, pastOpening = false, home = 1), home)
    }

    @Test fun `a home request already framed changes nothing`() {
        val home = MapFraming().framed(DAY, 0).framed(DAY, home = 1)
        assertEquals(home, home.framed(DAY, home = 1))
    }

    @Test fun `framing another day ends the opening, even back on the first`() {
        val moved = MapFraming().framed(DAY, 0).framed(DAY.minusDays(1), 0)
        assertEquals(MapFraming(DAY.minusDays(1), pastOpening = true), moved)
        assertEquals(MapFraming(DAY, pastOpening = true), moved.framed(DAY, 0))
    }

    @Test fun `a trip opened whole emphasizes every part and the places at both its ends`() {
        val emphasis = tripEmphasis(TripFocus.Whole(CHAIN), DAY_ROWS)
        assertEquals(DayEmphasis(setOf(2L, 3L), setOf(MIDDAY.key, EVENING.key)), emphasis)
    }

    @Test fun `a trip's first part keeps the place it left and not the one the trip reaches`() {
        val emphasis = tripEmphasis(TripFocus.Part(CHAIN, CHAIN.parts.first()), DAY_ROWS)
        assertEquals(DayEmphasis(setOf(2L), setOf(MIDDAY.key)), emphasis)
    }

    @Test fun `a trip's last part keeps the place the trip reaches`() {
        val emphasis = tripEmphasis(TripFocus.Part(CHAIN, CHAIN.parts.last()), DAY_ROWS)
        assertEquals(DayEmphasis(setOf(3L), setOf(EVENING.key)), emphasis)
    }

    @Test fun `a trip with a stay at one end alone emphasizes that place alone`() {
        val lone = Trip(track(1))
        val emphasis = tripEmphasis(TripFocus.Part(lone, lone.main), DAY_ROWS)
        assertEquals(DayEmphasis(setOf(1L), setOf(MIDDAY.key)), emphasis)
    }

    @Test fun `opening a trip frames it, and closing it frames the day again`() {
        val day = MapFraming().framed(DAY, 0)
        val trip = DayEmphasis(setOf(2L), emptySet())
        val opened = day.framed(DAY, 0, emphasized = trip)
        assertEquals(MapFraming(DAY, pastOpening = false, emphasized = trip), opened)
        assertEquals(day, opened.framed(DAY, 0))
    }

    @Test fun `a stay opened with no track beside it on the day frames its place`() {
        val day = MapFraming().framed(DAY, 0)

        assertNotEquals(day, day.framed(DAY, 0, emphasized = DayEmphasis(emptySet(), setOf(EVENING.key))))
    }

    @Test fun `a stay keeps its map's places and mutes every track of the day`() {
        val places = listOf(overview("p:1", visits = 0), overview("p:2", visits = 0))

        val emphasis = stayEmphasis(stayOverlay(highlighted = null), places)

        assertEquals(emptySet<Long>(), emphasis.trackIds)
        assertEquals(setOf("p:1", "p:2"), emphasis.placeKeys)
    }

    @Test fun `a stay is framed alone, as its page frames it`() {
        val place = OverviewPlace(PlaceMarker(Coordinate(1.0, -2.0)), "p:1", visits = 0, radiusM = 80.0)
        val other = OverviewPlace(PlaceMarker(Coordinate(1.1, -2.0)), "p:2", visits = 0, radiusM = 80.0)
        val overlay = stayOverlay(highlighted = place, ends = listOf(A))

        assertEquals(stayFrame(listOf(A), listOf(place)), stayEmphasis(overlay, listOf(place, other)).framed)
    }

    @Test fun `a gap keeps both its places, frames them with its ends, and mutes every track of the day`() {
        val from = OverviewPlace(PlaceMarker(Coordinate(1.0, -2.0)), "p:1", visits = 0, radiusM = 80.0)
        val to = OverviewPlace(PlaceMarker(Coordinate(1.1, -2.0)), "p:2", visits = 0, radiusM = 80.0)
        val overlay = GapOverlay(A, B, listOf(from, to), StayTouching(emptyList(), arrivedAt = null, arrivedPlace = null, leftFrom = null, leftPlace = null), line = null)

        val emphasis = gapEmphasis(overlay)

        assertEquals(emptySet<Long>(), emphasis.trackIds)
        assertEquals(setOf("p:1", "p:2"), emphasis.placeKeys)
        assertEquals(stayFrame(listOf(A, B), listOf(from, to)), emphasis.framed)
    }

    @Test fun `a gap frames the line drawn across it, which a road bows outside its ends`() {
        val bow = Coordinate(1.05, -1.9)
        val line = GapLine(listOf(A, bow, B), ActivityType.DRIVING, TripPlaces.Outcome.None, TripPlaces.Outcome.None, continuing = emptySet())
        val overlay = GapOverlay(A, B, emptyList(), StayTouching(emptyList(), arrivedAt = null, arrivedPlace = null, leftFrom = null, leftPlace = null), line)

        assertTrue(bow in gapEmphasis(overlay).framed.orEmpty())
    }

    @Test fun `an open stay's places stand in for the day's copies of them, beside the day's others`() {
        val day = listOf(overview("p:1", visits = 4), overview("p:2", visits = 2))
        val stay = listOf(overview("p:2", visits = 0), overview("p:3", visits = 0))

        assertEquals(listOf(day[0]) + stay, stayDayPlaces(day, stay))
    }

    @Test fun `a stay's touching trips stay among the day's muted lines, for their fade to end on`() {
        val touching = TouchingTrack(listOf(line(2)), activityType = "walking", touching = A, boundMs = 0, placeId = null, precedes = true)

        assertEquals(listOf(1L, 2L), mutedUnderStay(LINES, emptyList(), listOf(touching)).map { it.trackId })
    }

    @Test fun `a touching trip's parts on another day are muted with the day's lines`() {
        val touching = TouchingTrack(listOf(line(2), line(5)), activityType = "walking", touching = A, boundMs = 0, placeId = null, precedes = false)

        assertEquals(listOf(1L, 2L, 5L), mutedUnderStay(LINES, emptyList(), listOf(touching)).map { it.trackId })
    }

    @Test fun `a touching trip being recorded is left to the live lines`() {
        val touching = TouchingTrack(listOf(line(9)), activityType = "walking", touching = A, boundMs = 0, placeId = null, precedes = false)

        assertEquals(listOf(1L, 2L), mutedUnderStay(LINES, listOf(line(9)), listOf(touching)).map { it.trackId })
    }

    @Test fun `the credit keeps the day sheet's lowered edge under a trip's taller peek`() {
        val line = CreditLine()
        val day = MapInsets(top = 48, bottom = 100, lowered = 100)
        assertEquals(day, line.insets(day, opened = false))

        val trip = MapInsets(top = 48, bottom = 600, lowered = 600)
        assertEquals(MapInsets(top = 48, bottom = 600, lowered = 100), line.insets(trip, opened = true))
    }

    @Test fun `a day with nothing opened shows and frames every line`() {
        val split = dayLineSplit(LINES, emphasis = null, drawnFromFixes = false)
        assertEquals(listOf(LINES, emptyList(), LINES), listOf(split.shown, split.muted, split.framed))
    }

    @Test fun `a trip opened over the day mutes the other lines and frames its own`() {
        val split = dayLineSplit(LINES, DayEmphasis(setOf(2L), emptySet()), drawnFromFixes = false)
        assertEquals(listOf(listOf(LINES[1]), listOf(LINES[0]), listOf(LINES[1])), listOf(split.shown, split.muted, split.framed))
    }

    @Test fun `a trip drawn from its fixes leaves its day line framed and not drawn`() {
        val split = dayLineSplit(LINES, DayEmphasis(setOf(2L), emptySet()), drawnFromFixes = true)
        assertEquals(listOf(emptyList(), listOf(LINES[0]), listOf(LINES[1])), listOf(split.shown, split.muted, split.framed))
    }

    @Test fun `the trips page from the oldest, each on the day its row is filed on`() {
        val later = TimelineItem.TrackItem(Trip(track(7)))

        val pages = tripPages(mapOf(DAY.plusDays(2) to listOf(later), DAY to DAY_ROWS))

        assertEquals(listOf(1L to DAY, 2L to DAY, 7L to DAY.plusDays(2)), pages.map { it.selection.trackId to it.day })
    }

    @Test fun `a chained trip is one page, opened whole`() {
        val pages = tripPages(mapOf(DAY to DAY_ROWS))

        assertEquals(listOf(TripSelection(1, whole = false), TripSelection(2, whole = true)), pages.map { it.selection })
    }

    @Test fun `a trip's sheet has a lower key once it is known`() {
        val keys = LowerKeys()

        assertNull(keys.keyFor(known = false))
        assertNotNull(keys.keyFor(known = true))
    }

    @Test fun `a part picked on the sheet gives a new lower key`() {
        val keys = LowerKeys()
        val opened = keys.keyFor(known = true)

        keys.picked()

        assertNotEquals(opened, keys.keyFor(known = true))
    }

    @Test fun `a turn keeps the lower key`() {
        val keys = LowerKeys()
        val opened = keys.keyFor(known = true)

        assertEquals(opened, keys.keyFor(known = true))
    }

    @Test fun `an open trip turns among every trip's page, its neighbors near`() {
        val pages = tripPages(mapOf(DAY to DAY_ROWS, DAY.plusDays(1) to listOf(TimelineItem.TrackItem(Trip(track(7))))))

        val turn = tripTurn(pages, TripSelection(2, whole = true), DAY, JOINED)

        assertEquals(pages[1], turn.pages[turn.index])
        assertEquals(pages, turn.near)
        assertEquals(pages.take(2), tripTurn(pages, TripSelection(1, whole = false), DAY, JOINED).near)
    }

    @Test fun `a part of a combined trip turns among its trip's parts alone`() {
        val pages = tripPages(mapOf(DAY to DAY_ROWS, DAY.plusDays(1) to listOf(TimelineItem.TrackItem(Trip(track(7))))))

        val turn = tripTurn(pages, TripSelection(3, whole = false), DAY, JOINED)

        assertEquals(listOf(TripSelection(2, whole = false), TripSelection(3, whole = false)), turn.pages.map { it.selection })
        assertEquals(1, turn.index)
        assertEquals(listOf(DAY, DAY), turn.pages.map { it.day })
    }

    @Test fun `the trip being recorded is the newest page of its day`() {
        val pages = tripPages(mapOf(DAY to listOf(RECORDING) + DAY_ROWS))

        assertEquals(TripPage(TripSelection(9, whole = false), DAY), pages.last())
    }

    @Test fun `the trip being recorded emphasizes itself and the place it left`() {
        val live = track(9).copy(endedAt = null)

        val emphasis = tripEmphasis(TripFocus.Part(Trip(live), live), listOf(RECORDING, stay(afterTrackId = 3, EVENING)) + DAY_ROWS.drop(1))

        assertEquals(DayEmphasis(setOf(9L), setOf(EVENING.key)), emphasis)
    }

    @Test fun `the trip being recorded left the place of the stay its row follows`() {
        assertEquals(EVENING, placeLeftBy(9, listOf(RECORDING, stay(afterTrackId = 3, EVENING)) + DAY_ROWS.drop(1)))
    }

    @Test fun `a trip with no stay before its row left no known place`() {
        assertNull(placeLeftBy(1, DAY_ROWS))
    }

    @Test fun `the history's first trip left the place before it`() {
        val head = TimelineItem.HeadItem(StayDeriver.Head(beforeTrackId = 1, end = 600_000, clusterId = 0), EVENING)
        val rows = DAY_ROWS + head

        assertEquals(EVENING, placeLeftBy(1, rows))
        assertEquals(setOf(MIDDAY.key, EVENING.key), tripEmphasis(TripFocus.Part(Trip(track(1)), track(1)), rows).placeKeys)
    }

    @Test fun `a trip no row opens is the one page of its sheet`() {
        val pages = tripPages(mapOf(DAY to DAY_ROWS))

        val turn = tripTurn(pages, TripSelection(5, whole = false), DAY, JOINED)

        assertEquals(listOf(TripPage(TripSelection(5, whole = false), DAY)), turn.pages)
        assertEquals(turn.pages, turn.near)
    }

    private companion object {
        fun line(trackId: Long) = JourneyLine(
            trackId,
            activityType = "walking",
            greatCircle = false,
            segments = listOf(doubleArrayOf(-2.0, 1.0, -2.0, 1.1)),
            unmeasured = false,
            startedAt = trackId,
        )

        val LINES = listOf(line(1), line(2))

        fun stayOverlay(highlighted: OverviewPlace?, ends: List<Coordinate> = emptyList()) =
            StayOverlay(ends.getOrNull(0), ends.getOrNull(1), highlighted, StayTouching(emptyList(), arrivedAt = null, arrivedPlace = null, leftFrom = null, leftPlace = null), endpoints = emptyList(), statedEndpoints = emptyList())

        fun overview(key: String, visits: Int) = OverviewPlace(PlaceMarker(Coordinate(1.0, -2.0)), key, visits)

        fun track(id: Long) = TrackSummary(
            id = id, activityType = "walking", startedAt = id * 600_000, endedAt = id * 600_000 + 60_000,
            distanceMeters = 0.0, pointCount = 2, ignoredCount = 0, source = "recorded",
            startPlaceId = null, endPlaceId = null, hidesStayBefore = false, hidesStayAfter = false,
        )

        fun resolved(id: Long) = PlaceResolver.ResolvedStay(
            place = Place(id = id, label = "Place $id", lat = 1.0 + id, lon = -2.0, createdAt = 0L, radiusM = 150.0),
            visitCount = 1,
            centroid = Coordinate(1.0 + id, -2.0),
            radiusM = 150.0,
        )

        fun stay(afterTrackId: Long, place: PlaceResolver.ResolvedStay) = TimelineItem.StayItem(
            StayDeriver.Stay(start = afterTrackId * 600_000 + 60_000, end = (afterTrackId + 1) * 600_000, afterTrackId = afterTrackId, clusterId = 0),
            place,
        )

        val MIDDAY = resolved(1)
        val EVENING = resolved(2)
        val CHAIN = Trip(listOf(track(2), track(3)))

        /** Newest first, as the history holds them. */
        val JOINED = listOf(track(3).copy(startedAt = track(2).endedAt!!), track(2), track(1))

        /** Newest first: a stay, a two-part trip, a stay, a lone trip. */
        val DAY_ROWS: List<TimelineItem> = listOf(
            stay(afterTrackId = 3, EVENING),
            TimelineItem.TrackItem(CHAIN),
            stay(afterTrackId = 1, MIDDAY),
            TimelineItem.TrackItem(Trip(track(1))),
        )

        val RECORDING = TimelineItem.RecordingItem(trackId = 9, label = ActivityType.WALKING, startedAt = 9 * 600_000)

        val DAY: LocalDate = LocalDate.of(2000, 1, 2)
        val A = Coordinate(1.0, -2.0)
        val B = Coordinate(1.1, -2.0)
        val C = Coordinate(1.2, -2.0)
    }
}
