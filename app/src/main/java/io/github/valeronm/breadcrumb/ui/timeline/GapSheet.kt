package io.github.valeronm.breadcrumb.ui.timeline

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.OnlineRouting
import io.github.valeronm.breadcrumb.data.TrackRepository
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.GapDiagnosis
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge
import io.github.valeronm.breadcrumb.ui.BusyLabel
import io.github.valeronm.breadcrumb.ui.LoweredBarGap
import io.github.valeronm.breadcrumb.ui.SheetHeader
import io.github.valeronm.breadcrumb.ui.SheetHeading
import io.github.valeronm.breadcrumb.ui.SheetSlots
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.tracks.TripDraft
import kotlinx.coroutines.launch
import io.github.valeronm.breadcrumb.data.Settings as AppSettings

/** What a gap's sheet is given over to in place of its fixes: one decision on screen at a time. */
internal sealed interface GapDecision {
    data class Proposing(val proposal: RoadProposal) : GapDecision

    data object AskingWhere : GapDecision
}

/** What a gap's sheet has open. */
internal class GapSheetState {
    var decision by mutableStateOf<GapDecision?>(null)
        private set

    var fetching by mutableStateOf<GapDiagnosis.Fix?>(null)

    var asked by mutableIntStateOf(0)
        private set

    /** Changes with every decision asked; null before the first. */
    val lowerKey: Int? get() = asked.takeIf { it > 0 }

    val proposal: RoadProposal? get() = (decision as? GapDecision.Proposing)?.proposal

    fun ask(decision: GapDecision) {
        this.decision = decision
        asked++
    }

    fun dismiss() {
        decision = null
    }
}

/** The writes a gap's fixes end in. */
internal class GapWrites(
    val onAddTrip: (TripDraft) -> Unit,
    val onStayedHere: (StayClaim, placeId: Long) -> Unit,
    val onMerge: (TrackMerge.Plan) -> Unit,
)

internal class GapSheetActions(
    val onFix: (GapDiagnosis.Fix) -> Unit,
    val onSave: (RoadProposal) -> Unit,
    val onStayedHere: (Place) -> Unit,
    val onEdit: (TripDraft) -> Unit,
)

/** What the gap's [detail], as last read, does with the fixes its sheet offers. */
@Composable
internal fun rememberGapSheetActions(detail: GapDetail?, state: GapSheetState, viewModel: TrackListViewModel, writes: GapWrites): GapSheetActions {
    val context = LocalContext.current
    val routingOn = remember { AppSettings.isOnlineRouting(context) }
    val scope = rememberCoroutineScope()
    // Resolved here: the save callback runs outside the composition.
    val overlapsMessage = stringResource(R.string.addtrip_overlaps)
    val current by rememberUpdatedState(detail)

    fun propose(fix: GapDiagnosis.Fix, draft: TripDraft, notBeforeMs: Long) {
        val profile = draft.activity?.let(OnlineRouting.Profile::of)?.takeIf { routingOn } ?: return writes.onAddTrip(draft)
        val from = draft.origin?.at ?: return writes.onAddTrip(draft)
        val to = draft.destination?.at ?: return writes.onAddTrip(draft)
        state.fetching = fix
        scope.launch {
            val route = viewModel.routeOnline(profile, from, to)
            state.fetching = null
            val whole = route?.let { GapDrafts.withRoad(draft, it, notBeforeMs) }
            if (whole == null) writes.onAddTrip(draft) else state.ask(GapDecision.Proposing(whole))
        }
    }

    fun stayedHere(place: Place) {
        val d = current ?: return
        writes.onStayedHere(StayClaim(d.before.id, d.after.id), place.id)
    }

    return remember(state, viewModel, writes) {
        GapSheetActions(
            onFix = { chosen ->
                val d = current
                if (d != null && state.fetching == null) {
                    when (val action = gapAction(chosen, d)) {
                        is GapAction.AddTrip -> writes.onAddTrip(action.draft)
                        is GapAction.ProposeStart -> propose(chosen, action.draft, d.gap.start)
                        is GapAction.Merge -> writes.onMerge(action.plan)
                        is StayedHereChoice.Direct -> stayedHere(action.place)
                        is StayedHereChoice.Ask -> state.ask(GapDecision.AskingWhere)
                    }
                }
            },
            // Saved, the gap is gone and the sheet closes on its own.
            onSave = { proposed ->
                viewModel.saveManualTrack(null, proposed.trip) { result ->
                    if (result !is TrackRepository.ManualTrackResult.Saved) viewModel.say(overlapsMessage)
                }
            },
            onStayedHere = ::stayedHere,
            onEdit = writes.onAddTrip,
        )
    }
}

/**
 * Lowered, a gap's sheet shows its header and the timeline's rows around it; its middle stop adds the suggested fix, or the decision one asked,
 * and raising it adds the other fixes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GapPageRows(
    detail: GapDetail,
    slots: SheetSlots,
    state: GapSheetState,
    actions: GapSheetActions,
    saving: Boolean,
    onOpenPlace: (String) -> Unit,
    onClose: () -> Unit,
    /** Null where the page is the Map tab's own sheet, already the timeline the link would land on. */
    onShowOnTimeline: ((StayDeriver.Gap) -> Unit)?,
) {
    // Asked of the gap as it stands, so the places and the stay ids come from one reading.
    val choice = detail.takeIf { state.decision == GapDecision.AskingWhere && GapDiagnosis.Fix.STAYED_HERE !in it.verdict.blocked }
        ?.let { gapAction(GapDiagnosis.Fix.STAYED_HERE, it) as? StayedHereChoice.Ask }
    LaunchedEffect(choice == null) {
        if (choice == null && state.decision == GapDecision.AskingWhere) state.dismiss()
    }
    val proposal = state.proposal
    Column(slots.middle) {
        Column(slots.peek.padding(bottom = LoweredBarGap)) {
            GapHeader(detail, onClose)
            GapSpine(detail, gapSheetRows(detail, proposal), onOpenPlace)
        }
        when {
            choice != null -> StayedHereQuestion(detail, choice, onPick = actions.onStayedHere, onCancel = state::dismiss)

            proposal != null -> ProposalButtons(
                enabled = !saving,
                onCancel = state::dismiss,
                onEdit = { actions.onEdit(proposal.draft) },
                onSave = { actions.onSave(proposal) },
            )

            else -> {
                GapSuggestion(detail.verdict, busy = state.fetching == detail.verdict.suggested, actions.onFix)
                // At the middle stop, so the sheet opened there still shows that more fixes follow.
                if (detail.verdict.availableOthers.isNotEmpty()) SheetHeading(R.string.gap_other_fixes)
            }
        }
    }
    if (state.decision == null) GapSheetRaised(detail, state.fetching, actions.onFix, onShowOnTimeline?.let { show -> { show(detail.gap) } })
    Spacer(Modifier.height(slots.endPadding))
}

@Composable
private fun GapSheetRaised(detail: GapDetail, fetching: GapDiagnosis.Fix?, onFix: (GapDiagnosis.Fix) -> Unit, onShowOnTimeline: (() -> Unit)?) {
    val verdict = detail.verdict
    val available = verdict.availableOthers
    val unavailable = verdict.others - available.toSet()
    available.forEach { other ->
        OutlinedButton(
            onClick = { onFix(other) },
            enabled = fetching != other,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            BusyLabel(stringResource(other.labelRes()), busy = fetching == other)
        }
    }
    if (unavailable.isNotEmpty()) {
        SheetHeading(R.string.gap_unavailable_fixes)
        unavailable.forEach { other ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(other.labelRes()))
                }
                Text(
                    stringResource(verdict.blocked.getValue(other).labelRes()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                )
            }
        }
    }
    if (onShowOnTimeline != null) {
        OutlinedButton(
            onClick = onShowOnTimeline,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) { Text(stringResource(R.string.common_show_on_timeline)) }
    }
}

@Composable
private fun GapHeader(detail: GapDetail, onClose: () -> Unit) {
    SheetHeader(
        onClose,
        span = { Text(gapDays(detail), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) { Text(stringResource(R.string.gap_title)) }
}

internal val GapDiagnosis.Verdict.availableOthers: List<GapDiagnosis.Fix> get() = others.filter { it !in blocked }

/**
 * The gap with the trips either side of it, as the timeline shows them, oldest first. With [proposal], the rows the
 * timeline will show once it is saved: the stay it leaves, and the trip it joins as the timeline joins any.
 */
internal fun gapSheetRows(detail: GapDetail, proposal: RoadProposal?): List<TimelineItem> {
    val gap = detail.gap
    val before = TimelineItem.TrackItem(detail.trips.before)
    val after = TimelineItem.TrackItem(detail.trips.after)
    if (proposal == null) {
        val item = TimelineItem.GapItem(gap, detail.fromPlace, detail.toPlace, departureZone = detail.departureZone, arrivalZone = detail.arrivalZone)
        return listOf(before, item, after)
    }
    val track = proposal.track
    val shown = proposal.shownTrip(detail)
    val departs = track.startedAt
    val arrives = checkNotNull(track.endedAt)
    // No cluster holds a stay the timeline has not derived yet.
    return buildList {
        if (shown.parts.first() == track) {
            add(before)
            add(TimelineItem.StayItem(StayDeriver.Stay(gap.start, departs, gap.afterTrackId, clusterId = -1), detail.fromPlace, zone = detail.departureZone))
        }
        add(TimelineItem.TrackItem(shown))
        if (shown.parts.last() == track) {
            add(TimelineItem.StayItem(StayDeriver.Stay(arrives, gap.end, track.id, clusterId = -1), detail.toPlace, zone = detail.arrivalZone))
            add(after)
        }
    }
}

/** [rows] drawn by the timeline's spine. A stay opens its place; nothing else opens from a sheet about one gap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GapSpine(detail: GapDetail, rows: List<TimelineItem>, onOpenPlace: (String) -> Unit) {
    val actions = remember(detail, onOpenPlace) {
        fun open(place: PlaceResolver.ResolvedStay?) = place?.takeIf { it.place != null }?.let { onOpenPlace(it.key) }
        TimelineRowActions(
            onOpen = {},
            onOpenTrip = {},
            onDelete = {},
            onReplay = null,
            onShowStay = {},
            onMerge = {},
            onHide = {},
            onOpenStay = { afterTrackId -> open(if (afterTrackId == detail.gap.afterTrackId) detail.fromPlace else detail.toPlace) },
            onOpenGap = {},
        )
    }
    val look = SpineLook(BottomSheetDefaults.ContainerColor, unfolds = false)
    // The sheet shows a stretch of the timeline, so the trips at its edges run on past it.
    Column {
        rows.forEachIndexed { at, row ->
            val runsOn = when (at) {
                0 -> RunsOn.EARLIER
                rows.lastIndex -> RunsOn.LATER
                else -> null
            }
            SpineEntry(row, look, actions, runsOn = runsOn)
        }
    }
}
