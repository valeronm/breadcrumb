package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.data.db.DiscardedSummary
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.maptab.TripPage
import io.github.valeronm.breadcrumb.ui.maptab.TripSelection
import io.github.valeronm.breadcrumb.ui.maptab.TripTurn
import java.time.ZoneId

/** The rows [filter] lists, oldest first, each a page of its own and not joined to a deleted neighbor as a trip. */
internal fun deletedPages(rows: List<DiscardedSummary>, filter: DiscardFilter, zone: ZoneId): List<TripPage> =
    rows.filter(filter::holds).asReversed().map { TripPage(TripSelection(it.track.id, whole = false), it.track.startedAt.toLocalDate(zone)) }

/** The next page of [last] still in [pages], else the one before. */
internal fun turnedFromGone(last: TripTurn, pages: List<TripPage>): TripSelection? {
    val still = pages.mapTo(HashSet()) { it.selection }
    val after = last.pages.drop(last.index + 1)
    val before = last.pages.take(last.index).asReversed()
    return (after + before).firstOrNull { it.selection in still }?.selection
}
