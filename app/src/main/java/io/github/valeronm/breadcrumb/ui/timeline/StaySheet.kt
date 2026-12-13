package io.github.valeronm.breadcrumb.ui.timeline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.HiddenStay
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge
import io.github.valeronm.breadcrumb.ui.BusyLabel
import io.github.valeronm.breadcrumb.ui.ConfirmDialog
import io.github.valeronm.breadcrumb.ui.LoweredBarGap
import io.github.valeronm.breadcrumb.ui.PickerSheet
import io.github.valeronm.breadcrumb.ui.SheetHeader
import io.github.valeronm.breadcrumb.ui.SheetHeading
import io.github.valeronm.breadcrumb.ui.SheetSlots
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.format.fineDistanceText
import io.github.valeronm.breadcrumb.ui.groupedRowShape
import io.github.valeronm.breadcrumb.ui.places.namingActionRes
import io.github.valeronm.breadcrumb.ui.settings.ActionRow
import io.github.valeronm.breadcrumb.ui.settings.GroupedRowScope
import io.github.valeronm.breadcrumb.ui.settings.GroupedRows
import kotlinx.coroutines.launch

/** The writes a stay's sheet asks for; each one's caller offers the undo or opens the page it leads to. */
internal class StayWrites(
    val onStayAt: (StayClaim, Place) -> Unit,
    val onNewPlace: (StayClaim, middle: Coordinate) -> Unit,
    val onNameSpot: (PlaceResolver.PlaceSummary) -> Unit,
    val onMerge: (TrackMerge.Plan) -> Unit,
    val onHide: (HiddenStay) -> Unit,
    val onHideAll: (List<HiddenStay>) -> Unit,
)

/** What a stay's sheet has open over it, kept apart from its rows so its dialogs draw outside the sheet. */
internal class StaySheetState {
    var settingPlace by mutableStateOf(false)
    var confirmingHideAll by mutableStateOf(false)
}

/**
 * Lowered, the sheet shows the header and the stay's place; its middle stop adds an unnamed spot's naming, and raising
 * it adds [StaySheetRaised].
 */
@Composable
internal fun StayPageRows(
    detail: StayDetail,
    slots: SheetSlots,
    viewModel: TrackListViewModel,
    writes: StayWrites,
    state: StaySheetState,
    onOpenPlace: (String) -> Unit,
    onClose: () -> Unit,
    /** Null where the page is the Map tab's own sheet, already the timeline the link would land on. */
    onShowOnTimeline: ((StayDeriver.Stay) -> Unit)?,
) {
    Column(slots.middle) {
        Column(slots.peek.padding(bottom = LoweredBarGap)) {
            StayHeader(detail, onClose)
            StaySheetLead(detail, onOpenPlace)
        }
        stayMiddle(detail)?.let { StaySheetMiddle(it, viewModel, writes) }
    }
    StaySheetRaised(detail, state, writes, slots.endPadding, onShowOnTimeline)
}

@Composable
private fun StaySheetLead(detail: StayDetail, onOpenPlace: (String) -> Unit) {
    val duration = reportableDurationText(detail.resolved.stay)
    val where = when (detail) {
        // An unnamed spot is no place yet to be measured from, so its visits stand in.
        is StayDetail.Unnamed -> visitCountLabel(detail.spot.visitCount)

        is StayDetail.Placed -> detail.placeDistanceM?.let { stringResource(R.string.stay_place_distance, fineDistanceText(it)) }
    }
    val subtitle = listOfNotNull(duration, where).joinToString(" · ").takeIf { it.isNotEmpty() }?.let(::AnnotatedString)
    val place = detail.resolved.place
    Box(Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)) {
        StayRowCard(
            place,
            groupedRowShape(0, 1),
            mergeable = false,
            onClick = place?.let { { onOpenPlace(it.key) } },
            subtitle = subtitle,
            trailing = place?.let {
                {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}

/** A placed stay has no middle stop. */
internal fun stayMiddle(detail: StayDetail): StayDetail.Unnamed? = detail as? StayDetail.Unnamed

/** A sheet with no stay read yet is taken to have a middle stop. */
internal fun stayHasMiddle(detail: StayDetail?): Boolean = detail == null || stayMiddle(detail) != null

@Composable
private fun StaySheetMiddle(unnamed: StayDetail.Unnamed, viewModel: TrackListViewModel, writes: StayWrites) {
    var findingSpot by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Button(
        onClick = {
            if (!findingSpot) {
                findingSpot = true
                scope.launch {
                    try {
                        viewModel.placeSummary(unnamed.spot)?.let(writes.onNameSpot)
                    } finally {
                        findingSpot = false
                    }
                }
            }
        },
        enabled = !findingSpot,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) { BusyLabel(stringResource(namingActionRes(unnamed.spot.place)), findingSpot) }
    // At the middle stop, so the sheet opened there still shows that more options follow.
    if (unnamed.showsOtherOptions) SheetHeading(R.string.stay_other_options)
}

@Composable
private fun StaySheetRaised(
    detail: StayDetail,
    state: StaySheetState,
    writes: StayWrites,
    endPadding: Dp,
    onShowOnTimeline: ((StayDeriver.Stay) -> Unit)?,
) {
    val onAction = { action: StayAction ->
        when (action) {
            is StayAction.Merge -> writes.onMerge(action.plan)
            StayAction.ChangePlace, StayAction.SetPlace -> state.settingPlace = true
            is StayAction.Hide -> writes.onHide(action.stay)
            is StayAction.HideAll -> state.confirmingHideAll = true
        }
    }
    val showOnTimeline = onShowOnTimeline?.let { show -> { show(detail.resolved.stay) } }
    if (detail is StayDetail.Unnamed) {
        detail.actions.forEach { action -> StayActionButton(action.label()) { onAction(action) } }
        showOnTimeline?.let { StayActionButton(stringResource(R.string.common_show_on_timeline), it) }
    } else {
        val rows = detail.actions.map<StayAction, @Composable GroupedRowScope.() -> Unit> { action ->
            { ActionRow(action.label(), action.icon()) { onAction(action) } }
        } + listOfNotNull<@Composable GroupedRowScope.() -> Unit>(
            showOnTimeline?.let { { ActionRow(stringResource(R.string.common_show_on_timeline), Icons.Filled.Route, it) } },
        )
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            GroupedRows(*rows.toTypedArray())
        }
    }
    Spacer(Modifier.height(endPadding))
}

/** The dialogs [StaySheetRaised]'s actions open, drawn beside the sheet's page. */
@Composable
internal fun StaySheetDialogs(detail: StayDetail?, state: StaySheetState, writes: StayWrites) {
    if (detail != null && state.settingPlace) {
        SetPlaceSheet(
            detail = detail,
            onPick = { place -> writes.onStayAt(detail.claim, place) },
            onNewPlace = { middle -> writes.onNewPlace(detail.claim, middle) },
            onDismiss = { state.settingPlace = false },
        )
    }

    val hideAll = (detail as? StayDetail.Unnamed)?.hideAll.orEmpty()
    if (state.confirmingHideAll && hideAll.isNotEmpty()) {
        ConfirmDialog(
            icon = Icons.Filled.VisibilityOff,
            title = pluralStringResource(R.plurals.stay_hide_all_confirm_title, hideAll.size, hideAll.size),
            text = stringResource(R.string.stay_hide_all_confirm_body),
            confirmLabel = stringResource(R.string.stay_hide_confirm),
            onConfirm = {
                state.confirmingHideAll = false
                writes.onHideAll(hideAll)
            },
            onDismiss = { state.confirmingHideAll = false },
        )
    }
}

/** What a stay's sheet states of it, for a page with no top bar. */
@Composable
internal fun StayHeader(detail: StayDetail, onClose: () -> Unit) {
    val r = detail.resolved
    SheetHeader(
        onClose,
        span = { Text(spanText(r.stay.start, r.stay.end, r.clocks), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) { Text(stringResource(R.string.stay_title)) }
}

@Composable
private fun StayActionButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) { Text(label) }
}

@Composable
private fun StayAction.label(): String = when (this) {
    is StayAction.Merge -> stringResource(R.string.gap_fix_merge)
    StayAction.ChangePlace -> stringResource(R.string.stay_change_place)
    StayAction.SetPlace -> stringResource(R.string.stay_set_place)
    is StayAction.Hide -> stringResource(R.string.timeline_hide_stay)
    is StayAction.HideAll -> pluralStringResource(R.plurals.stay_hide_all, stays.size, stays.size)
}

private fun StayAction.icon(): ImageVector = when (this) {
    is StayAction.Merge -> Icons.AutoMirrored.Filled.CallMerge
    StayAction.ChangePlace, StayAction.SetPlace -> Icons.Filled.EditLocationAlt
    is StayAction.Hide, is StayAction.HideAll -> Icons.Filled.VisibilityOff
}

@Composable
private fun SetPlaceSheet(
    detail: StayDetail,
    onPick: (Place) -> Unit,
    onNewPlace: (middle: Coordinate) -> Unit,
    onDismiss: () -> Unit,
) {
    PickerSheet(stringResource(R.string.stay_set_place), onDismiss) { pick ->
        NearbyPlaceRows(detail.choices) { place -> pick { onPick(place) } }
        if (detail is StayDetail.Placed) {
            val middle = detail.resolved.middle
            Button(
                onClick = { middle?.let { pick { onNewPlace(it) } } },
                enabled = middle != null,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
                Text(stringResource(R.string.places_new_here))
            }
        }
    }
}
