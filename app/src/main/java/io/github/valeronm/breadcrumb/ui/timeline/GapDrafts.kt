package io.github.valeronm.breadcrumb.ui.timeline

import io.github.valeronm.breadcrumb.data.OnlineRouting
import io.github.valeronm.breadcrumb.data.TrackRepository
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripChains
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.tracks.RoadDeparture
import io.github.valeronm.breadcrumb.ui.tracks.TripDraft
import io.github.valeronm.breadcrumb.ui.tracks.TripDraftEnd
import io.github.valeronm.breadcrumb.ui.tracks.storedLineM

internal object GapDrafts {

    /** [at] is the recording's own fix at this end rather than the place's pin, which can sit a street from where the phone demonstrably was. */
    private fun endOf(place: PlaceResolver.ResolvedStay?, at: Coordinate?, atMs: Long?) =
        TripDraftEnd(at = at, placeName = place?.label, timeMs = atMs)

    fun wholeGap(detail: GapDetail) =
        draft(detail, endOf(detail.fromPlace, detail.gap.from?.at, detail.gap.start))

    /**
     * The departure is left untimed: when the stay before it ended is set later, by a road's duration
     * or the user's pick. The leg is the start of the next trip, so it is that trip's type.
     */
    fun missedStart(detail: GapDetail) = draft(
        detail,
        endOf(detail.fromPlace, detail.gap.from?.at, atMs = null),
        activity = ActivityType.ofName(detail.after.activityType),
    )

    /**
     * [missedStart] whole: departing exactly [route]'s duration before its recorded arrival, which
     * no picker typed to the minute. Null where that departure falls before [notBeforeMs], the end
     * of the track before the gap, which the trip would overlap, or the road takes no time.
     */
    fun withRoad(draft: TripDraft, route: OnlineRouting.Route, notBeforeMs: Long): RoadProposal? {
        val activity = draft.activity ?: return null
        val origin = draft.origin ?: return null
        val destination = draft.destination ?: return null
        val from = origin.at ?: return null
        val to = destination.at ?: return null
        val arriveMs = destination.timeMs ?: return null
        val departMs = ManualPath.coupledEnd(arriveMs, route.durationMs, forward = false, roundToMinute = false)
        if (departMs < notBeforeMs || departMs >= arriveMs) return null
        val form = TripDraft(
            day = draft.day,
            origin = origin,
            destination = destination,
            tracksAround = draft.tracksAround,
            activity = activity,
            roadDeparture = RoadDeparture(route, departMs),
        )
        val trip = TrackListViewModel.ManualTrip(
            activity,
            TrackListViewModel.ManualTripEnd(TrackRepository.ManualEnd(from, departMs), origin.placeName),
            TrackListViewModel.ManualTripEnd(TrackRepository.ManualEnd(to, arriveMs), destination.placeName),
            route.shape,
        )
        return RoadProposal(form, trip)
    }

    private fun draft(detail: GapDetail, origin: TripDraftEnd, activity: ActivityType? = null) = TripDraft(
        day = detail.gap.start.toLocalDate(detail.departureZone),
        origin = origin,
        destination = endOf(detail.toPlace, detail.gap.to?.at, detail.gap.end),
        tracksAround = detail.gap.afterTrackId to detail.after.id,
        activity = activity,
    )
}

/** A missed start made whole by a road: [trip] as it is saved, [draft] the same trip as the add-trip form holds it. */
internal class RoadProposal(
    val draft: TripDraft,
    val trip: TrackListViewModel.ManualTrip,
) {
    val lengthM: Double by lazy { storedLineM(trip.origin.end.at, trip.destination.end.at, trip.path) }

    /** [trip] as the timeline will read it once saved; no row holds its id until then. */
    val track: TrackSummary by lazy {
        TrackSummary(
            id = UNSAVED_ID,
            activityType = trip.activityType.name,
            startedAt = trip.origin.end.timestampMs,
            endedAt = trip.destination.end.timestampMs,
            distanceMeters = lengthM,
            pointCount = 2,
            ignoredCount = 0,
            source = TrackOrigin.MANUAL.code,
            startPlaceId = null,
            endPlaceId = null,
            hidesStayBefore = false,
            hidesStayAfter = false,
        )
    }

    /** The trip the timeline will show once [track] is saved between [detail]'s tracks, joined to either as it joins any. */
    fun shownTrip(detail: GapDetail): Trip {
        val newestFirst = detail.trips.after.parts.asReversed() + track + detail.trips.before.parts.asReversed()
        return checkNotNull(TripChains.containing(newestFirst, UNSAVED_ID))
    }

    private companion object {
        const val UNSAVED_ID = -1L
    }
}
