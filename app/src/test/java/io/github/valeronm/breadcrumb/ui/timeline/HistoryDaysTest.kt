package io.github.valeronm.breadcrumb.ui.timeline

import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class HistoryDaysTest {

    private val later = TimelineItem.StayItem(
        StayDeriver.Stay(start = at("2000-01-02T12:00:00Z"), end = at("2000-01-02T13:00:00Z"), afterTrackId = 1, clusterId = 0),
        zone = ZoneId.of("UTC"),
    )

    @Test fun `the history runs between the days its oldest and newest rows are filed under, each on its own clock`() {
        // Past midnight in UTC, still the evening before in New York.
        val head = TimelineItem.HeadItem(StayDeriver.Head(beforeTrackId = 1, end = at("2000-01-02T01:00:00Z"), clusterId = 0), zone = ZoneId.of("America/New_York"))

        assertEquals(LocalDate.of(2000, 1, 1)..LocalDate.of(2000, 1, 2), historyDays(listOf(later, head).groupBy { it.filedOn }))
    }

    @Test fun `no rows, no history`() {
        assertNull(historyDays(emptyMap<LocalDate, List<TimelineItem>>()))
    }

    @Test fun `the days offered run from the history's first to today`() {
        val history = LocalDate.of(2000, 1, 1)..LocalDate.of(2000, 1, 2)

        assertEquals(LocalDate.of(2000, 1, 1)..TODAY, selectableDays(history, TODAY))
    }

    @Test fun `a row on a day after today keeps that day offered`() {
        val history = LocalDate.of(2000, 1, 1)..TODAY.plusDays(1)

        assertEquals(LocalDate.of(2000, 1, 1)..TODAY.plusDays(1), selectableDays(history, TODAY))
    }

    @Test fun `with no history only today is offered`() {
        assertEquals(TODAY..TODAY, selectableDays(null, TODAY))
    }

    private fun at(instant: String) = Instant.parse(instant).toEpochMilli()

    private companion object {
        val TODAY: LocalDate = LocalDate.of(2000, 3, 1)
    }
}
