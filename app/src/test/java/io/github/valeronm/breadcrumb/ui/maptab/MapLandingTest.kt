package io.github.valeronm.breadcrumb.ui.maptab

import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.ui.timeline.TimelineJump
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class MapLandingTest {

    @Test fun `a trip lands on the day holding its row, opened whole`() {
        assertEquals(
            MapLanding(LATER, Opened.Trip(TripSelection(trackId = 2, whole = true))),
            land(TimelineJump.TripRow(CHAIN)),
        )
    }

    @Test fun `a single-part trip lands on the day's page for it`() {
        assertEquals(
            MapLanding(EARLIER, Opened.Trip(TripSelection(1, whole = false))),
            land(TimelineJump.TripRow(Trip(listOf(track(1, EARLIER))))),
        )
    }

    @Test fun `a stay lands on its row's day, opened`() {
        assertEquals(MapLanding(EARLIER, Opened.Stay(afterTrackId = 1)), land(TimelineJump.Visit(STAY.stay)))
    }

    @Test fun `a gap lands on the day holding the asked end, opened`() {
        assertEquals(MapLanding(LATER, Opened.Gap(afterTrackId = 3)), land(TimelineJump.Gap(GAP.gap, atDeparture = true)))
    }

    @Test fun `a day lands on that day with nothing opened`() {
        assertEquals(MapLanding(EARLIER, null), land(TimelineJump.Day(EARLIER)))
    }

    @Test fun `a row the history no longer holds lands on its own day with nothing opened`() {
        val gone = StayDeriver.Stay(start = at(EARLIER) + 800_000, end = at(EARLIER) + 860_000, afterTrackId = 42, clusterId = 0)
        assertEquals(MapLanding(EARLIER, null), land(TimelineJump.Visit(gone)))
    }

    @Test fun `a gone row lands on the newest day whose first row started by its time`() {
        val beforeFirstRow = StayDeriver.Stay(start = at(LATER) + 60_000, end = at(LATER) + 120_000, afterTrackId = 42, clusterId = 0)
        assertEquals(MapLanding(EARLIER, null), land(TimelineJump.Visit(beforeFirstRow)))
    }

    @Test fun `a gone row older than the whole history lands nowhere`() {
        val older = StayDeriver.Stay(start = at(EARLIER) - 86_400_000, end = at(EARLIER) - 80_000_000, afterTrackId = 42, clusterId = 0)
        assertEquals(null, land(TimelineJump.Visit(older)))
    }

    private fun land(jump: TimelineJump) = mapLanding(jump, ITEMS, TODAY)

    private companion object {
        val TODAY: LocalDate = LocalDate.of(2000, 1, 10)
        val EARLIER: LocalDate = LocalDate.of(2000, 1, 2)
        val LATER: LocalDate = LocalDate.of(2000, 1, 3)

        fun at(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        fun track(id: Long, day: LocalDate) = TrackSummary(
            id = id, activityType = "walking", startedAt = at(day) + id * 600_000, endedAt = at(day) + id * 600_000 + 60_000,
            distanceMeters = 0.0, pointCount = 2, ignoredCount = 0, source = "recorded",
            startPlaceId = null, endPlaceId = null, hidesStayBefore = false, hidesStayAfter = false,
        )

        val CHAIN = Trip(listOf(track(2, LATER), track(3, LATER)))
        val STAY = TimelineItem.StayItem(StayDeriver.Stay(start = at(EARLIER) + 700_000, end = at(EARLIER) + 900_000, afterTrackId = 1, clusterId = 0))
        val GAP = TimelineItem.GapItem(
            StayDeriver.Gap(start = at(LATER) + 2_000_000, end = at(LATER) + 3_000_000, afterTrackId = 3),
            departureZone = ZoneOffset.UTC,
            arrivalZone = ZoneOffset.UTC,
        )
        val ITEMS = mapOf(
            LATER to listOf(GAP, TimelineItem.TrackItem(CHAIN)),
            EARLIER to listOf(STAY, TimelineItem.TrackItem(track(1, EARLIER))),
        )
    }
}
