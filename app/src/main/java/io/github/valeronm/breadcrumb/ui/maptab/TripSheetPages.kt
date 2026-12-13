package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.timeline.Clocks
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.ui.LoweredBarGap
import io.github.valeronm.breadcrumb.ui.SheetHeader
import io.github.valeronm.breadcrumb.ui.SheetSlots
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.format.activityLabel
import io.github.valeronm.breadcrumb.ui.tracks.TripDraft
import io.github.valeronm.breadcrumb.ui.tracks.TripSheet
import io.github.valeronm.breadcrumb.ui.tracks.TripSheetPeek
import io.github.valeronm.breadcrumb.ui.tracks.TripSheetRaised
import io.github.valeronm.breadcrumb.ui.tracks.TripSpanText
import io.github.valeronm.breadcrumb.ui.tracks.rememberTripSheet

/**
 * The sheets of the pages near [turn]'s shown one, so a page slides in with its graph and the one turned from is not read
 * again. [tracks] are the track summaries rather than the resolved timeline, which also re-emits for derivation changes that
 * leave track rows unchanged.
 */
@Composable
internal fun rememberTripSheets(
    turn: TripTurn?,
    tracks: List<TrackSummary>,
    viewModel: TrackListViewModel,
    canSplit: Boolean,
    joinsTrips: Boolean = true,
): Map<TripSelection, TripSheet> = turn?.near.orEmpty().associate { page ->
    page.selection to key(page.selection) {
        val id = page.selection.trackId
        val sheetTracks = if (joinsTrips) tracks else remember(tracks, id) { shownTracks(tracks, id, joinsTrips) }
        rememberTripSheet(sheetTracks, id, page.selection.whole, viewModel, canSplit)
    }
}

/** Only [trackId]'s track when tracks do not join as trips. */
internal fun shownTracks(tracks: List<TrackSummary>, trackId: Long, joinsTrips: Boolean): List<TrackSummary> =
    if (joinsTrips) tracks else tracks.filter { it.id == trackId }

/**
 * An open trip's sheet, one page per trip of [turn], turned by a swipe or the header's arrows: lowered, it shows the header;
 * at its middle stop, the trip's peek too. [sheets] are [rememberTripSheets]'s, and [onTurn] hears the page turned to.
 */
@Composable
internal fun TripSheetPages(
    turn: TripTurn,
    sheets: Map<TripSelection, TripSheet>,
    slots: SheetSlots,
    viewModel: TrackListViewModel,
    onTurn: (TripPage) -> Unit,
    /** A part or the whole trip picked on the sheet: a turn like [onTurn], but one whose peek differs. */
    onPick: (TripPage) -> Unit,
    onClose: () -> Unit,
    onEditTrip: ((TripDraft) -> Unit)?,
    onDelete: ((trackIds: List<Long>) -> Unit)?,
    onShowOnTimeline: ((Trip) -> Unit)?,
    /** Drawn under a page's header, at every rest of the sheet. */
    underHeader: (@Composable (trackId: Long) -> Unit)? = null,
) {
    TurnPager(turn.index, turn.pages.size, onTurn = { onTurn(turn.pages[it]) }, ahead = TripTurn.AHEAD, listKey = turn.listKey) { at ->
        val tripSheet = sheets[turn.pages[at].selection]
        val focus = tripSheet?.trip?.focus ?: return@TurnPager
        // Only the shown trip is measured, as the sheet's rests and as its height: a neighbor's would move the sheet
        // mid-swipe, and a taller one held ahead would leave empty sheet under this one's rows.
        val shown = at == turn.index
        val pageDay = turn.pages[at].day
        Column(Modifier.keepsSidewaysScroll().then(if (shown) Modifier else NoHeight)) {
            Column(if (shown) slots.middle else Modifier) {
                Column((if (shown) slots.peek else Modifier).padding(bottom = LoweredBarGap)) {
                    TripHeader(
                        focus,
                        tripSheet.trip.zones,
                        onPrevious = turn.pages.getOrNull(at - 1)?.let { { onTurn(it) } },
                        onNext = turn.pages.getOrNull(at + 1)?.let { { onTurn(it) } },
                        ofParts = turn.ofParts,
                        onClose = onClose,
                    )
                    underHeader?.invoke(turn.pages[at].selection.trackId)
                }
                TripSheetPeek(tripSheet, focus)
            }
            TripSheetRaised(
                tripSheet,
                focus,
                slots.endPadding,
                viewModel,
                onEditTrip = onEditTrip,
                onDelete = onDelete,
                onShowOnTimeline = onShowOnTimeline,
                onShowWhole = { onPick(TripPage(focus.trip.dayPage, pageDay)) },
                onShowPart = { id -> onPick(TripPage(TripSelection(id, whole = false), pageDay)) },
            )
        }
    }
}

private val NoHeight = Modifier.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, 0) { placeable.place(0, 0) }
}

/**
 * What a trip's page states of it, for a sheet on a page with no top bar, between arrows to the trips either side; an
 * arrow with no trip to turn to is given null.
 */
@Composable
internal fun TripHeader(focus: TripFocus, zones: Clocks, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, ofParts: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    SheetHeader(
        onClose,
        leading = {
            IconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(if (ofParts) R.string.timeline_map_prev_part else R.string.timeline_map_prev_trip))
            }
        },
        span = { TripSpanText(focus.shownTrip, zones) },
        trailing = {
            IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(if (ofParts) R.string.timeline_map_next_part else R.string.timeline_map_next_trip))
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (focus.trip.endedAt == null) RecordingDot()
            Text(activityLabel(context, focus.trip.main.activityType))
        }
    }
}

@Composable
private fun RecordingDot() {
    val pulse = rememberInfiniteTransition(label = "recording")
    val alpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900), RepeatMode.Reverse),
        label = "recording",
    )
    val description = stringResource(R.string.recorder_recording)
    val color = MaterialTheme.colorScheme.error
    Canvas(
        Modifier
            .padding(end = 8.dp)
            .size(10.dp)
            .semantics { contentDescription = description },
    ) { drawCircle(color, alpha = alpha) }
}
