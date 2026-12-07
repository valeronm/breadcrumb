package io.github.valeronm.breadcrumb.ui.timeline

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.HiddenStay
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.StaySwipe
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge
import io.github.valeronm.breadcrumb.ui.DebugTools
import io.github.valeronm.breadcrumb.ui.ListRowCard
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.UndoSnackbar
import io.github.valeronm.breadcrumb.ui.deleteTracks
import io.github.valeronm.breadcrumb.ui.discIcon
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.hideStays
import io.github.valeronm.breadcrumb.ui.icon
import io.github.valeronm.breadcrumb.ui.mark
import io.github.valeronm.breadcrumb.ui.mergeTracks
import io.github.valeronm.breadcrumb.ui.placeDiscStyle
import io.github.valeronm.breadcrumb.ui.showStays
import io.github.valeronm.breadcrumb.ui.statedTitleColor
import java.time.ZoneId

internal data class TimelineRowActions(
    val onOpen: (trackId: Long) -> Unit,
    val onOpenTrip: (mainId: Long) -> Unit,
    val onDelete: (Trip) -> Unit,
    val onReplay: ((TrackSummary) -> Unit)?,
    val onShowStay: (HiddenStay) -> Unit,
    val onOpenRecording: () -> Unit,
    val onMerge: (TrackMerge.Plan) -> Unit,
    val onHide: (HiddenStay) -> Unit,
    val onOpenStay: (afterTrackId: Long) -> Unit,
    val onOpenGap: (afterTrackId: Long) -> Unit,
)

@Composable
internal fun timelineRowActions(
    viewModel: TrackListViewModel,
    undo: UndoSnackbar,
    onOpen: (trackId: Long) -> Unit,
    onOpenTrip: (mainId: Long) -> Unit,
    onReplay: (TrackSummary) -> Unit,
    onOpenRecording: () -> Unit,
    onOpenStay: (afterTrackId: Long) -> Unit,
    onOpenGap: (afterTrackId: Long) -> Unit,
): TimelineRowActions {
    // The undo messages are resolved here: the callbacks below run outside the composition.
    val mergedMessage = stringResource(R.string.timeline_undo_merged)
    val deletedMessage = stringResource(R.string.timeline_undo_deleted)
    val hiddenMessage = stringResource(R.string.timeline_undo_hidden)
    val shownMessage = stringResource(R.string.timeline_undo_shown)
    return TimelineRowActions(
        onOpen = onOpen,
        onOpenTrip = onOpenTrip,
        onDelete = { trip -> undo.deleteTracks(viewModel, trip.parts.map { it.id }, deletedMessage) },
        onReplay = if (DebugTools.enabled) onReplay else null,
        onShowStay = { undo.showStays(viewModel, listOf(it), shownMessage) },
        onOpenRecording = onOpenRecording,
        onMerge = { undo.mergeTracks(viewModel, it, mergedMessage) },
        onHide = { stay -> undo.hideStays(viewModel, listOf(stay)) { hiddenMessage } },
        onOpenStay = onOpenStay,
        onOpenGap = onOpenGap,
    )
}

@Composable
internal fun StayCard(
    item: TimelineItem.StayItem,
    shape: RoundedCornerShape,
    zone: ZoneId,
    onClick: () -> Unit,
) {
    val stay = item.stay
    val visits = notableVisits(item.place)
    // Worded here: the annotated-string builder below is not a composable scope, and every one of
    // these brackets a clock time it draws rather than interpolates.
    val visitsText = visits?.let { visitCountLabel(it) }
    val stated = stayBounds(stay.start, stay.end, item.holdsStart, item.holdsEnd)
    val reportableText = if (stated.withDuration) reportableDurationText(stay) else null
    val reader = timelineZone()
    val shiftColor = zoneShiftColor
    val readerClock = LocalReaderClock.current
    fun marked(atMs: Long) = markedTime(atMs, zone, reader, shiftColor, readerClock)
    // Whichever bounds the row states, marked, spliced into a whole sentence — so the wording around
    // a time is the language's to arrange, not this `when`'s. Each bound is formatted inside the
    // branch that states it: most branches state one, and a row that names no clock time formats none.
    val bounds = when (stated) {
        StayBounds.AllDay -> AnnotatedString(stringResource(R.string.timeline_all_day))

        is StayBounds.Since ->
            annotatedStringResource(R.string.timeline_stay_since, marked(stated.start))

        is StayBounds.Until ->
            annotatedStringResource(R.string.timeline_stay_until, marked(stated.end))

        is StayBounds.From ->
            annotatedStringResource(R.string.timeline_stay_from, marked(stated.start))

        is StayBounds.At -> marked(stated.moment)

        is StayBounds.Between -> annotatedStringResource(
            R.string.timeline_stay_between,
            marked(stated.start),
            marked(stated.end),
        )
    }
    StayRowCard(
        item.place,
        shape,
        mergeable = item.swipe is StaySwipe.Merge,
        onClick = onClick,
        subtitle = buildAnnotatedString {
            append(bounds)
            if (reportableText != null) {
                append(" · ")
                append(reportableText)
            }
            if (visitsText != null) {
                append(" · $visitsText")
            }
        },
    )
}

@Composable
internal fun StayRowCard(
    place: PlaceResolver.ResolvedStay?,
    shape: RoundedCornerShape,
    mergeable: Boolean,
    onClick: (() -> Unit)?,
    subtitle: AnnotatedString?,
    trailing: (@Composable () -> Unit)? = null,
) {
    // A categorized place says what the stop was for in the icon column alone — its glyph and its
    // group's tint — where an untagged one shows the generic pin. Deliberately not repeated as text
    // in the subtitle: the row would then name in words what it has just drawn.
    val category = place?.category
    // Accent means categorized here as it does on the Places list (placeDiscStyle).
    val disc = placeDiscStyle(category)
    ListRowCard(
        shape = shape,
        onClick = onClick,
        icon = category.discIcon,
        disc = disc,
        iconDescription = stayDiscDescription(category),
        // A badge rather than the glyph: being mergeable is a fact about the stay, while the glyph
        // answers where the user was.
        badge = if (mergeable) Icons.Filled.Pause else null,
        badgeDescription = if (mergeable) stringResource(R.string.timeline_short_stop_mergeable) else null,
        marks = listOfNotNull(place?.place?.mark),
        // The atlas's city stands in where the user has said nothing, dimmed so it never reads as a
        // name they chose.
        title = stayTitle(place, mergeable),
        titleColor = statedTitleColor(place?.isNamed == true),
        subtitle = subtitle,
        trailing = trailing,
    )
}

/**
 * Null for a stay spanning less than StayDeriver.REPORTABLE_DURATION_MS, the stop having been longer
 * than its bounds say.
 */
@Composable
internal fun reportableDurationText(stay: StayDeriver.Stay): String? =
    stay.reportableDurationMs(System.currentTimeMillis())?.let { durationText(it) }

@Composable
internal fun gapConnectorColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)

@Composable
@ReadOnlyComposable
internal fun visitCountLabel(n: Int): String = pluralStringResource(R.plurals.timeline_visits, n, n)

internal fun notableVisits(place: PlaceResolver.ResolvedStay?): Int? =
    place?.takeUnless { it.isNamed }?.visitCount?.takeIf { it >= PlaceResolver.NOTABLE_VISIT_MIN }

@Composable
@ReadOnlyComposable
internal fun stayDiscDescription(category: PlaceCategory?): String =
    category?.let { stringResource(it.labelRes) } ?: stringResource(R.string.place_stay)

@Composable
@ReadOnlyComposable
internal fun stayTitle(place: PlaceResolver.ResolvedStay?, mergeable: Boolean): String =
    place?.name ?: stringResource(if (mergeable) R.string.timeline_short_stop else R.string.timeline_stayed)
