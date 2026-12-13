package io.github.valeronm.breadcrumb.ui.maptab

import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.ui.timeline.TimelineJump
import java.time.LocalDate

/** Where the Map tab lands for a jump meant for the Timeline: a day, and what is opened on it. */
internal data class MapLanding(val day: LocalDate, val opened: Opened?)

/**
 * A row lands on the day filing it, opened in the sheet as a tap on it would open it. One the history no longer holds
 * lands, with nothing opened, on the newest day whose first row started by its time — the Timeline's rule, which
 * finds a day filed in another time zone — and nowhere when it is older than every day.
 */
internal fun mapLanding(jump: TimelineJump, itemsByDay: Map<LocalDate, List<TimelineItem>>, today: LocalDate): MapLanding? =
    when (jump) {
        is TimelineJump.Row -> itemsByDay.firstNotNullOfOrNull { (day, items) ->
            items.firstOrNull(jump::matches)?.let { MapLanding(day, it.opened) }
        } ?: itemsByDay.entries
            .sortedByDescending { it.key }
            .firstOrNull { (_, items) -> items.minOf { it.startedAt } <= jump.anchorMs }
            ?.let { MapLanding(it.key, null) }

        is TimelineJump.Day -> MapLanding(jump.date, null)

        TimelineJump.Home -> MapLanding(today, null)
    }

private val TimelineItem.opened: Opened?
    get() = when (this) {
        is TimelineItem.TrackItem -> Opened.Trip(trip.dayPage)
        is TimelineItem.StayItem -> Opened.Stay(stay.afterTrackId)
        is TimelineItem.GapItem -> Opened.Gap(gap.afterTrackId)
        else -> null
    }
