package io.github.valeronm.breadcrumb.domain.timeline

import io.github.valeronm.breadcrumb.domain.DistanceFn
import io.github.valeronm.breadcrumb.domain.tracks.Speed
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge

object GapDiagnosis {

    enum class Fix {
        /** Trips entered by hand into gaps mostly start at the previous track's end fix and end where the next track starts. */
        MISSED_START,
        ADD_TRIP,
        STAYED_HERE,
        MERGE,
    }

    /** A gap's end as its place sees it: the place's [radiusM], and whether it is one that [holdsStays]. */
    data class EndSpot(val radiusM: Double, val holdsStays: Boolean)

    enum class End { DEPARTURE, ARRIVAL }

    enum class Reason { NO_POSITION, ENDS_CLOSE, PARKED_THEN_LEFT, NEXT_AT_NAMED_PLACE, DROPOUT, TRAVELLED }

    /** Why a fix is ruled out for this gap. */
    enum class Block {
        MERGE_ACTIVITIES_DIFFER,
        MERGE_WRITERS_DIFFER,
        STAY_NO_POINT_BEFORE,
        STAY_NO_POINT_AFTER,
        STAY_TOO_FAR,
        STAY_NO_NAMED_PLACE,
    }

    // A gap's ends never lie within one radius of a place, or the derivation would have joined them
    // into a stay; a stay is still the truth where the next track's first fix came a little late.
    private const val STAY_REACH_RADII = 3.0
    private val PARKED_BELOW_MPS = Speed.kmh(5.0).mps

    data class Verdict(
        val suggested: Fix,
        val reason: Reason,
        /** The fixes this gap rules out; [suggested] is never among them. */
        val blocked: Map<Fix, Block>,
        val merge: TrackMerge.Plan?,
        /** The ends a stay can be said to have been at. */
        val stayAt: Set<End>,
    ) {
        init {
            require((Fix.STAYED_HERE in blocked) == stayAt.isEmpty()) { "a stay is ruled out exactly when no end takes it" }
        }

        /** Every fix but [suggested], in [Fix] order. */
        val others: List<Fix> get() = Fix.entries.filter { it != suggested }
    }

    fun diagnose(
        gap: StayDeriver.Gap,
        neighbors: TrackMerge.Neighbors,
        from: EndSpot?,
        to: EndSpot?,
        distance: DistanceFn,
    ): Verdict {
        val apart = gap.apartMeters(distance)
        val seconds = (gap.end - gap.start) / 1000.0
        val speed = apart?.takeIf { seconds > 0 }?.let { it / seconds }
        val merge = TrackMerge.compatible(neighbors.before, neighbors.after)
        val parked = speed != null && speed <= PARKED_BELOW_MPS
        // Each end's own place says how far off the other end may lie and still be there.
        val reaching = mapOf(End.DEPARTURE to from, End.ARRIVAL to to).filterValues { spot ->
            spot != null && apart != null && apart <= STAY_REACH_RADII * spot.radiusM
        }
        val stayAt = reaching.filterValues { it?.holdsStays == true }.keys

        val blocked = buildMap {
            when (TrackMerge.mismatch(neighbors.before, neighbors.after)) {
                TrackMerge.Mismatch.WRITER -> put(Fix.MERGE, Block.MERGE_WRITERS_DIFFER)
                TrackMerge.Mismatch.ACTIVITY -> put(Fix.MERGE, Block.MERGE_ACTIVITIES_DIFFER)
                null -> Unit
            }
            // A named place is the user's word that this is somewhere people stop, and the only kind a
            // stay is linked to. Naming one cannot lift the other blocks, so they are stated first.
            when {
                gap.from == null -> Block.STAY_NO_POINT_BEFORE
                gap.to == null -> Block.STAY_NO_POINT_AFTER
                reaching.isEmpty() -> Block.STAY_TOO_FAR
                stayAt.isEmpty() -> Block.STAY_NO_NAMED_PLACE
                else -> null
            }?.let { put(Fix.STAYED_HERE, it) }
        }
        val (suggested, reason) = when {
            apart == null -> (if (merge != null) Fix.MERGE else Fix.ADD_TRIP) to Reason.NO_POSITION

            stayAt.isNotEmpty() -> Fix.STAYED_HERE to Reason.ENDS_CLOSE

            // Trips entered by hand into such gaps mostly ran the whole way to the named place and
            // stayed there, where the next track starting somewhere unnamed is nearly always a missed start.
            parked && to?.holdsStays == true -> Fix.ADD_TRIP to Reason.NEXT_AT_NAMED_PLACE

            parked -> Fix.MISSED_START to Reason.PARKED_THEN_LEFT

            merge != null -> Fix.MERGE to Reason.DROPOUT

            else -> Fix.ADD_TRIP to Reason.TRAVELLED
        }
        return Verdict(
            suggested = suggested,
            reason = reason,
            blocked = blocked,
            merge = merge,
            stayAt = stayAt,
        )
    }
}
