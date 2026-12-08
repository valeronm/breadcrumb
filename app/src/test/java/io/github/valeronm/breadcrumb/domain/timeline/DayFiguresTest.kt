package io.github.valeronm.breadcrumb.domain.timeline

import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.MIN
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.trackSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayFiguresTest {

    private val now = 1_000 * MIN

    private var nextId = 0L

    private fun trip(activity: ActivityType, startedAt: Long, endedAt: Long) =
        TimelineItem.TrackItem(trackSummary(++nextId, activity.name, startedAt, endedAt, 1_000.0))

    private fun stay(category: PlaceCategory, start: Long, end: Long) = TimelineItem.StayItem(
        stay = StayDeriver.Stay(start = start, end = end, afterTrackId = ++nextId, clusterId = 0),
        place = PlaceResolver.ResolvedStay(
            place = Place(id = 1, label = "Somewhere", lat = 1.0, lon = -2.0, createdAt = 0L, radiusM = 150.0, category = category.code),
            visitCount = 1,
            centroid = Coordinate(1.0, -2.0),
            radiusM = 150.0,
        ),
    )

    private fun durations(vararg items: TimelineItem) = dayFigures(items.toList(), now).map { it.durationMs }

    @Test fun `trips and time at places share one order, longest first`() {
        val figures = dayFigures(
            listOf(
                trip(ActivityType.WALKING, 10 * MIN, 30 * MIN),
                stay(PlaceCategory.OUTDOORS, 30 * MIN, 120 * MIN),
                trip(ActivityType.DRIVING, 120 * MIN, 160 * MIN),
            ),
            now,
        )

        assertEquals(listOf(90 * MIN, 40 * MIN, 20 * MIN), figures.map { it.durationMs })
        assertTrue(figures[0] is DayFigure.Stayed)
        assertTrue(figures[1] is DayFigure.Moved)
    }

    @Test fun `a day of one trip has that trip's figure`() {
        assertEquals(listOf(48 * MIN), durations(trip(ActivityType.WALKING, 10 * MIN, 58 * MIN)))
    }

    @Test fun `two trips of one activity sum to a figure neither row shows`() {
        assertEquals(
            listOf(30 * MIN),
            durations(trip(ActivityType.WALKING, 10 * MIN, 20 * MIN), trip(ActivityType.WALKING, 40 * MIN, 60 * MIN)),
        )
    }

    @Test fun `one trip beside time at a place keeps its figure`() {
        assertEquals(
            listOf(60 * MIN, 20 * MIN),
            durations(trip(ActivityType.WALKING, 10 * MIN, 30 * MIN), stay(PlaceCategory.OUTDOORS, 30 * MIN, 90 * MIN)),
        )
    }
}
