package io.github.valeronm.breadcrumb.ui.timeline

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.places.TripPlaces
import io.github.valeronm.breadcrumb.domain.timeline.GapDiagnosis
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.ui.BusyLabel
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.PickerTitle
import io.github.valeronm.breadcrumb.ui.PlaceChoice
import io.github.valeronm.breadcrumb.ui.PlaceChoiceRows
import io.github.valeronm.breadcrumb.ui.SheetSize
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.format.rememberDayLabel
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.map.GapLine
import io.github.valeronm.breadcrumb.ui.map.GapOverlay
import io.github.valeronm.breadcrumb.ui.map.MapInsets
import io.github.valeronm.breadcrumb.ui.map.MapLibreDayMap
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.PlaceMarker
import io.github.valeronm.breadcrumb.ui.map.StayTouching
import io.github.valeronm.breadcrumb.ui.map.UnnamedDot
import io.github.valeronm.breadcrumb.ui.map.gapFrame
import io.github.valeronm.breadcrumb.ui.tracks.previewTripPlaces
import io.github.valeronm.breadcrumb.ui.tracks.rememberTouchingTracks

@Composable
internal fun GapDetailScreen(
    afterTrackId: Long,
    viewModel: TrackListViewModel,
    writes: GapWrites,
    onBack: () -> Unit,
    onShowOnTimeline: (StayDeriver.Gap) -> Unit,
    onOpenPlace: (String) -> Unit,
) {
    val flow = remember(afterTrackId) { viewModel.gapDetail(afterTrackId) }
    val state by flow.collectAsStateWithLifecycle(initialValue = null)
    val back by rememberUpdatedState(onBack)
    LaunchedEffect(state == GapState.Gone) {
        if (state == GapState.Gone) back()
    }
    val d = state as? GapDetail
    val sheet = remember(afterTrackId) { GapSheetState() }
    val actions = rememberGapSheetActions(d, sheet, viewModel, writes)
    val saving by viewModel.savingManualTrack.collectAsStateWithLifecycle()
    var restingPx by remember { mutableIntStateOf(0) }

    MapSheetPage(
        topBar = {},
        subject = d,
        lowerKey = sheet.lowerKey,
        topInset = WindowInsets.statusBars,
        size = SheetSize.WrapsInSteps,
        onRestingHeight = { restingPx = it },
        map = { peekKey, _, obscured ->
            if (d != null) GapMap(d, sheet.proposal, viewModel, (peekKey != 0) to sheet.proposal, obscured, restingPx.takeIf { it > 0 }, onOpenPlace)
        },
    ) { detail, slots ->
        GapPageRows(detail, slots, sheet, actions, saving, onOpenPlace, onBack, onShowOnTimeline)
    }
}

@Composable
private fun GapMap(
    detail: GapDetail,
    proposal: RoadProposal?,
    viewModel: TrackListViewModel,
    frameKey: Any,
    obscured: () -> MapInsets,
    coveredPx: Int?,
    onOpenPlace: (String) -> Unit,
) {
    val overlay = rememberGapOverlay(detail, proposal, viewModel)
    MapLibreDayMap(
        lines = emptyList(),
        liveLines = emptyList(),
        places = overlay.places,
        frame = gapFrame(overlay),
        frameKey = frameKey,
        frameComplete = true,
        coveredPx = coveredPx,
        obscured = obscured,
        onOpenPlace = onOpenPlace,
        modifier = Modifier.fillMaxSize(),
        opened = overlay,
    )
}

/**
 * What a gap's maps draw: its trips fading from its ends, the places at both, and [proposal]'s road, whose pins stand
 * for the places at the ends it reaches without carrying on a track.
 */
@Composable
internal fun rememberGapOverlay(detail: GapDetail, proposal: RoadProposal?, viewModel: TrackListViewModel): GapOverlay {
    val touching by rememberTouchingTracks(viewModel, detail.before.id, detail.after.id)
    val storedPlaces by viewModel.storedPlaces.collectAsStateWithLifecycle()
    val from = detail.gap.from?.at
    val to = detail.gap.to?.at
    val fromName = detail.fromPlace?.label
    val toName = detail.toPlace?.label
    val outcomes = remember(proposal != null, storedPlaces, from, fromName, to, toName) {
        if (proposal == null) null else previewTripPlaces(listOf(TripPlaces.End(from, fromName), TripPlaces.End(to, toName)), storedPlaces).outcomes
    }
    return remember(detail, touching, proposal, outcomes) {
        val sides = listOfNotNull(detail.fromPlace, detail.toPlace)
        val road = gapLine(detail, proposal?.trip, outcomes)

        // With a trip proposed, its ends' pins stand for their places.
        val shownSides = if (proposal == null || road == null) {
            sides
        } else {
            fun spot(end: ManualPath.End, outcome: TripPlaces.Outcome) = TripPlaces.markerOf(outcome, end in road.continuing) == TripPlaces.Marker.SPOT
            listOfNotNull(
                detail.fromPlace?.takeIf { spot(ManualPath.End.ORIGIN, road.originPlace) },
                detail.toPlace?.takeIf { spot(ManualPath.End.DESTINATION, road.destinationPlace) },
            )
        }
        // The trip before the gap arrives at its departure end, and the trip after leaves its arrival end.
        val meeting = StayTouching(
            touching,
            arrivedAt = from,
            arrivedPlace = detail.fromPlace?.let(::overviewPlace),
            leftFrom = to,
            leftPlace = detail.toPlace?.let(::overviewPlace),
        )
        GapOverlay(from, to, sidePlaces(shownSides), meeting, road)
    }
}

private val BOTH_ENDS = setOf(ManualPath.End.ORIGIN, ManualPath.End.DESTINATION)

/** Straight between the gap's ends, each carrying on its track, until [trip] is proposed across it. */
internal fun gapLine(detail: GapDetail, trip: TrackListViewModel.ManualTrip?, outcomes: List<TripPlaces.Outcome>?): GapLine? {
    val from = detail.gap.from?.at ?: return null
    val to = detail.gap.to?.at ?: return null
    if (trip == null || outcomes == null) {
        return GapLine(listOf(from, to), activity = null, TripPlaces.Outcome.None, TripPlaces.Outcome.None, BOTH_ENDS)
    }
    val continuing = ManualPath.continuing(trip.origin.end.timestampMs, trip.destination.end.timestampMs, detail.gap.start, detail.gap.end)
    return GapLine(ManualPath.line(from, to, trip.path), trip.activityType, outcomes[0], outcomes[1], continuing)
}

private fun sidePlaces(sides: List<PlaceResolver.ResolvedStay>): List<OverviewPlace> = sides.distinctBy { it.key }.map(::overviewPlace)

private fun overviewPlace(side: PlaceResolver.ResolvedStay) = OverviewPlace(
    marker = PlaceMarker(side.pin, side.place),
    key = side.key,
    visits = side.visitCount,
    dot = UnnamedDot.of(side.place, brief = false),
    radiusM = side.radiusM,
)

@Composable
internal fun GapSuggestion(verdict: GapDiagnosis.Verdict, busy: Boolean = false, onFix: (GapDiagnosis.Fix) -> Unit) {
    Button(
        onClick = { onFix(verdict.suggested) },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        BusyLabel(stringResource(verdict.suggested.labelRes()), busy)
    }
}

@Composable
internal fun ProposalButtons(enabled: Boolean, onCancel: () -> Unit, onEdit: () -> Unit, onSave: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
        TextButton(onClick = onCancel, enabled = enabled) {
            Text(stringResource(R.string.common_cancel))
        }
        OutlinedButton(onClick = onEdit, enabled = enabled) {
            Text(stringResource(R.string.gap_proposal_edit))
        }
        Button(onClick = onSave, enabled = enabled) {
            Text(stringResource(R.string.common_save))
        }
    }
}

/** Only the first end tapped is taken: the question stays up until the stay's write closes the page. */
@Composable
internal fun StayedHereQuestion(
    detail: GapDetail,
    choice: StayedHereChoice.Ask,
    onPick: (Place) -> Unit,
    onCancel: () -> Unit,
) {
    val reader = timelineZone()
    val shiftColor = zoneShiftColor
    val readerClock = LocalReaderClock.current
    val arrived = markedTime(detail.gap.start, detail.departureZone, reader, shiftColor, readerClock)
    val left = markedTime(detail.gap.end, detail.arrivalZone, reader, shiftColor, readerClock)
    val choices = listOf(
        PlaceChoice(choice.from, annotatedStringResource(R.string.places_gap_arrived, arrived)),
        PlaceChoice(choice.to, annotatedStringResource(R.string.places_gap_left, left)),
    )
    var answered by remember(choice) { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        PickerTitle(stringResource(R.string.gap_stayed_where))
        PlaceChoiceRows(choices) { place ->
            if (!answered) {
                answered = true
                onPick(place)
            }
        }
        TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.End).padding(top = 8.dp)) {
            Text(stringResource(R.string.common_cancel))
        }
    }
}

/** The day the gap began on its departure's clock, and the day it ended where that differs. */
@Composable
internal fun gapDays(detail: GapDetail): String {
    val dayLabel = rememberDayLabel()
    val first = detail.gap.start.toLocalDate(detail.departureZone)
    val last = detail.gap.end.toLocalDate(detail.arrivalZone)
    return if (first == last) dayLabel(first) else stringResource(R.string.gap_days, dayLabel(first), dayLabel(last))
}

@StringRes
internal fun GapDiagnosis.Fix.labelRes(): Int = when (this) {
    GapDiagnosis.Fix.MISSED_START -> R.string.gap_fix_missed_start
    GapDiagnosis.Fix.ADD_TRIP -> R.string.gap_fix_add_trip
    GapDiagnosis.Fix.STAYED_HERE -> R.string.gap_fix_stayed_here
    GapDiagnosis.Fix.MERGE -> R.string.gap_fix_merge
}

@StringRes
internal fun GapDiagnosis.Block.labelRes(): Int = when (this) {
    GapDiagnosis.Block.MERGE_ACTIVITIES_DIFFER -> R.string.gap_blocked_merge_activities
    GapDiagnosis.Block.MERGE_WRITERS_DIFFER -> R.string.gap_blocked_merge_writers
    GapDiagnosis.Block.STAY_NO_POINT_BEFORE -> R.string.gap_blocked_stay_no_point_before
    GapDiagnosis.Block.STAY_NO_POINT_AFTER -> R.string.gap_blocked_stay_no_point_after
    GapDiagnosis.Block.STAY_TOO_FAR -> R.string.gap_blocked_stay_too_far
    GapDiagnosis.Block.STAY_NO_NAMED_PLACE -> R.string.gap_blocked_stay_no_named_place
}
