package io.github.valeronm.breadcrumb.ui.timeline

import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.GapDiagnosis
import io.github.valeronm.breadcrumb.domain.timeline.GapTrips
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import java.time.ZoneId

sealed interface GapState {
    /** No gap follows the track. */
    data object Gone : GapState
}

data class GapDetail(
    val gap: StayDeriver.Gap,
    val trips: GapTrips,
    val fromPlace: PlaceResolver.ResolvedStay?,
    val toPlace: PlaceResolver.ResolvedStay?,
    val departureZone: ZoneId,
    val arrivalZone: ZoneId,
    val verdict: GapDiagnosis.Verdict,
) : GapState {
    /** The track that ends where the gap starts. */
    val before: TrackSummary get() = trips.neighbors.before

    /** The track that starts where the gap ends. */
    val after: TrackSummary get() = trips.neighbors.after
}
