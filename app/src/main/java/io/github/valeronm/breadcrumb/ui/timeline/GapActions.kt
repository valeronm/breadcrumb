package io.github.valeronm.breadcrumb.ui.timeline

import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.GapDiagnosis
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge
import io.github.valeronm.breadcrumb.ui.tracks.TripDraft

internal sealed interface StayedHereChoice : GapAction {
    data class Direct(val place: Place) : StayedHereChoice

    data class Ask(val from: Place, val to: Place) : StayedHereChoice
}

/** A named place with a saved row: one named moments ago has no id to link to until its insert answers. */
private val PlaceResolver.ResolvedStay.stayPlace: Place? get() = place?.takeIf { isNamed && it.id != 0L }

internal val PlaceResolver.ResolvedStay.holdsStays: Boolean get() = stayPlace != null

internal val PlaceResolver.ResolvedStay.spot: GapDiagnosis.EndSpot get() = GapDiagnosis.EndSpot(radiusM, holdsStays)

/** [sides] run departure first. */
internal fun stayedHereChoice(sides: List<PlaceResolver.ResolvedStay>): StayedHereChoice {
    val named = sides.distinctBy { it.key }.mapNotNull { it.stayPlace }
    require(named.isNotEmpty()) { "a stay offered without a named side" }
    return named.singleOrNull()?.let { StayedHereChoice.Direct(it) }
        ?: StayedHereChoice.Ask(named[0], named[1])
}

internal sealed interface GapAction {
    data class AddTrip(val draft: TripDraft) : GapAction

    /** Ask a road for the departure [draft] leaves untimed before offering it. */
    data class ProposeStart(val draft: TripDraft) : GapAction

    data class Merge(val plan: TrackMerge.Plan) : GapAction
}

internal fun gapAction(fix: GapDiagnosis.Fix, detail: GapDetail): GapAction = when (fix) {
    GapDiagnosis.Fix.MISSED_START -> GapAction.ProposeStart(GapDrafts.missedStart(detail))

    GapDiagnosis.Fix.ADD_TRIP -> GapAction.AddTrip(GapDrafts.wholeGap(detail))

    GapDiagnosis.Fix.MERGE ->
        GapAction.Merge(checkNotNull(detail.verdict.merge) { "merge offered without a plan" })

    GapDiagnosis.Fix.STAYED_HERE -> {
        val stayAt = detail.verdict.stayAt
        stayedHereChoice(
            listOfNotNull(
                detail.fromPlace?.takeIf { GapDiagnosis.End.DEPARTURE in stayAt },
                detail.toPlace?.takeIf { GapDiagnosis.End.ARRIVAL in stayAt },
            ),
        )
    }
}
