package io.github.valeronm.breadcrumb.ui.tracks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.TrackPoints
import io.github.valeronm.breadcrumb.data.TrackQuality
import io.github.valeronm.breadcrumb.data.TrackRepository
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.RoutePlaces
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
import io.github.valeronm.breadcrumb.domain.recording.recorderText
import io.github.valeronm.breadcrumb.domain.timeline.Clocks
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripChains
import io.github.valeronm.breadcrumb.domain.timeline.TripClocks
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.domain.tracks.KeepRule
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.domain.tracks.PathSmoother
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.domain.tracks.TrackSettle
import io.github.valeronm.breadcrumb.domain.tracks.TrackSplit
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.ActivityTypeSheet
import io.github.valeronm.breadcrumb.ui.DebugTools
import io.github.valeronm.breadcrumb.ui.MapFilterChip
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.UndoSnackbar
import io.github.valeronm.breadcrumb.ui.deleteTracks
import io.github.valeronm.breadcrumb.ui.format.LocalMeasures
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.fineDistanceText
import io.github.valeronm.breadcrumb.ui.format.recorderWords
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.groupedRowShape
import io.github.valeronm.breadcrumb.ui.map.ColorMode
import io.github.valeronm.breadcrumb.ui.map.ColorModeSelector
import io.github.valeronm.breadcrumb.ui.map.DebugStop
import io.github.valeronm.breadcrumb.ui.map.LocalSmoothTracks
import io.github.valeronm.breadcrumb.ui.map.PlottedPoints
import io.github.valeronm.breadcrumb.ui.map.SubjectTrack
import io.github.valeronm.breadcrumb.ui.map.TrackColoring
import io.github.valeronm.breadcrumb.ui.map.TrackPath
import io.github.valeronm.breadcrumb.ui.map.availableColorModes
import io.github.valeronm.breadcrumb.ui.map.isMapDark
import io.github.valeronm.breadcrumb.ui.map.mapActivityArgb
import io.github.valeronm.breadcrumb.ui.map.plottedSeries
import io.github.valeronm.breadcrumb.ui.map.rememberDebugStops
import io.github.valeronm.breadcrumb.ui.map.solidColoring
import io.github.valeronm.breadcrumb.ui.map.trackColoring
import io.github.valeronm.breadcrumb.ui.theme.LocalDarkTheme
import io.github.valeronm.breadcrumb.ui.timeline.annotatedStringResource
import io.github.valeronm.breadcrumb.ui.timeline.appendTime
import io.github.valeronm.breadcrumb.ui.timeline.markedTime
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.zoneShiftColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * A trip's sheet as its host draws it: what [rememberTripSheet] resolved for the track it was opened
 * on, and the choices made on the sheet since. A host places [TripSheetPeek], [TripSheetRaised] and
 * [TripSheetDialogs], and draws the map itself.
 */
internal class TripSheet(
    val trip: SheetTrip,
    val graph: SheetGraph,
    val cut: SheetCut,
    /** Recording that ran on past the stop at either edge of the shown part. */
    val overruns: List<TrackSettle.Overrun>,
    val chips: TripMapChips,
    private val typeChoice: MutableState<Boolean>,
) {
    val summary: TrackSummary? get() = (trip.focus as? TripFocus.Part)?.part
    val trackPoints: TrackPoints? get() = summary?.let { trip.loads?.get(it.id) }
    val points: List<TrackPoint>? get() = trackPoints?.good
    val activity: ActivityType? get() = trip.focus?.trip?.let { ActivityType.ofName(it.main.activityType) }
    var choosingType: Boolean by typeChoice
}

/** The trip a sheet is about, and which of it is shown. */
internal class SheetTrip(
    /** Held from before a part deleted on the sheet left, so the sheet still draws while it closes. */
    val focus: TripFocus?,
    /** Whether [focus] is still among the tracks. */
    val present: Boolean,
    /** Every part's fixes, null until they are read. */
    val loads: Map<Long, TrackPoints>?,
    val chain: Pair<Trip, TripClocks>?,
    /** The clocks the shown ends ran on. */
    val zones: Clocks,
    private val shown: MutableState<ShownPart>,
) {
    /** A change lowers the host's sheet: another part, or the whole trip, has a peek of its own. */
    val lowerKey: Any get() = shown.value

    fun showWhole() {
        shown.value = shown.value.copy(whole = true)
    }

    fun showPart(id: Long) {
        shown.value = ShownPart(id, whole = false)
    }
}

/** The track a sheet is on, and whether it shows the whole trip that track is part of. */
internal data class ShownPart(val trackId: Long, val whole: Boolean) {
    companion object {
        val Saver = listSaver<ShownPart, Any>(save = { listOf(it.trackId, it.whole) }, restore = { ShownPart(it[0] as Long, it[1] as Boolean) })
    }
}

/** The shown part's metric graph, and the line its map is drawn in. */
internal class SheetGraph(
    /** Empty where the part carries no metric: no graph, and a line in the activity's color. */
    val colorModes: List<ColorMode>,
    val lineColoring: TrackColoring,
    val scrubbed: ScrubberData?,
    val debugStops: List<DebugStop>,
    private val modeChoice: MutableState<ColorMode>,
    private val selection: MutableState<Int?>,
) {
    val colorMode: ColorMode get() = shownMode(modeChoice.value, colorModes)
    var selectedMode: ColorMode by modeChoice

    /** Point picked on the graph, an index into the shown part's good fixes. */
    var selectedIndex: Int? by selection
}

/**
 * The fixes arrive after the first composition, so a mode can be chosen and then turn out to have
 * nothing behind it — on a track opened from a metric the last one had.
 */
private fun shownMode(chosen: ColorMode, available: List<ColorMode>): ColorMode =
    if (chosen in available) chosen else available.firstOrNull() ?: ColorMode.SPEED

/** The cut offered on the graph. */
internal class SheetCut(
    val state: CutState?,
    /** Whether the shown track can be cut at all. */
    val splittable: Boolean,
    private val offer: MutableState<Int?>,
    private val dialog: MutableState<Boolean>,
) {
    var offeredIndex: Int? by offer
    var confirming: Boolean by dialog
}

/**
 * The sheet of the trip [openedId] is part of, switching in place between its parts and the whole;
 * [openWhole] opens on the whole. [tracks] are newest first, as the timeline holds them, and the
 * sheet follows a part retyped out of its trip. [canSplit] is whether the host handles a cut.
 */
@Composable
internal fun rememberTripSheet(
    tracks: List<TrackSummary>,
    openedId: Long,
    openWhole: Boolean,
    viewModel: TrackListViewModel,
    canSplit: Boolean,
): TripSheet {
    val shown = rememberSaveable(openedId, openWhole, stateSaver = ShownPart.Saver) { mutableStateOf(ShownPart(openedId, openWhole)) }
    val liveTracks = viewModel.liveTrack.collectAsStateWithLifecycle()
    // Derived, so a sheet on a finished trip is not composed again on every tick of the recorder.
    val live by remember(liveTracks) { derivedStateOf { liveTracks.value?.takeIf { it.summary.id == shown.value.trackId } } }
    val resolved = live?.let { TripFocus.Part(Trip(it.summary), it.summary) }
        ?: remember(tracks, shown.value) { TripChains.focus(tracks, shown.value.trackId, shown.value.whole) }
    val stopped = remember { StoppedRecording() }
    val present = stopped.present(resolved != null, live != null, tracks)
    // A part deleted from the sheet still draws while its host closes.
    var lastFocus by remember(openedId, openWhole) { mutableStateOf<TripFocus?>(null) }
    SideEffect { if (resolved != null) lastFocus = resolved }
    val focus = resolved ?: lastFocus
    val trip = focus?.trip
    val summary = (focus as? TripFocus.Part)?.part
    // A recording's fixes and clocks are the recorder's, not stored ones.
    val stored = trip.takeIf { live == null }
    // Nothing observes `track_points` (such a query would re-run on every GPS fix), so the parts'
    // rows are the key that tells this sheet a retype re-derived a part's points
    // (`TrackRepository.setActivityType`).
    val storedLoads by produceState<Map<Long, TrackPoints>?>(null, stored?.parts) {
        val parts = stored?.parts ?: return@produceState
        value = withContext(Dispatchers.IO) {
            parts.map { part -> async { part.id to viewModel.getTrackPoints(part.id) } }.awaitAll().toMap()
        }
    }
    val loads = live?.let { mapOf(it.summary.id to it.points) } ?: storedLoads
    val trackPoints = summary?.let { loads?.get(it.id) }
    val altitudes = trackPoints?.shownAltitudes.orEmpty()
    // Clocks kept from an earlier, shorter trip would miss the new parts. A recording runs on the device's clock, and asking
    // the derivation on every tick of it would be a query per fix.
    val chain by produceState<Pair<Trip, TripClocks>?>(null, stored) {
        value = stored?.let { it to viewModel.clocksOfTrip(it) }
    }
    // The clocks the shown ends ran on, so opening a row does not change the times it showed.
    // Seeded with the reader's until the derivation answers — a track that never left home is
    // already right, and one that did corrects itself in the time the query takes.
    val reader = timelineZone()
    val zones = chain?.let { (shownTrip, clocks) ->
        if (summary == null) clocks.ends else clocks.parts.getOrNull(shownTrip.parts.indexOfFirst { it.id == summary.id })
    } ?: Clocks.both(reader)
    val points = trackPoints?.good
    val stayPoints = trackPoints?.edgeStay.orEmpty()
    val debugStops by rememberDebugStops(summary?.id, trackPoints, viewModel::getTrackStops)
    // Recording that ran on past the stop at either edge: the stored fixes grouped back into one
    // run per edge, each hanging off the good fix that ends the track.
    val overruns = remember(points, stayPoints) {
        TrackSettle.overruns(points.orEmpty(), stayPoints)
    }
    // The one seam walk this sheet's derived series come from, keyed on the points alone — it is
    // the same distances whatever metric is displayed, and the graph and the map's colors are both
    // built from it. Switching the metric then re-runs only the ramp, not an ellipsoidal distance
    // per point.
    val seams = remember(points) { TrackQuality.seams(points.orEmpty()) }
    val activity = remember(trip) { trip?.let { ActivityType.ofName(it.main.activityType) } }
    val source = TrackOrigin.fromCode(summary?.source)
    val colorModes = remember(points, altitudes, source) { availableColorModes(points.orEmpty(), altitudes, source) }
    val modeChoice = remember { mutableStateOf(ColorMode.SPEED) }
    val colorMode = shownMode(modeChoice.value, colorModes)
    val chips = tripMapChips(
        visit = summary?.id,
        // A track with no drawable line shows its excluded points by default: they are all there is to see.
        excludedByDefault = points?.let { it.size < KeepRule.MIN_LINE_POINTS } == true,
        hasExcluded = trackPoints?.noisy?.isNotEmpty() == true || overruns.isNotEmpty(),
        smoothable = focus?.shownTrip?.parts.orEmpty().any { PathSmoother.moves(TrackOrigin.impliesMotion(it.source)) },
    )
    val smoothed = chips.smoothed
    // An index into the list above, so it is keyed on that list: one kept across a reload names a
    // different fix than the user tapped.
    val selection = remember(points) { mutableStateOf<Int?>(null) }
    val typeChoice = remember(summary?.id) { mutableStateOf(false) }
    val splitDialog = remember(summary?.id) { mutableStateOf(false) }
    // The fix a gesture last ended on, and what a cut there does, worked out off the main thread —
    // a newer gesture's key cancels the older's work. Indices into the same list as the selection,
    // so keyed alike.
    val cutOffer = remember(points) { mutableStateOf<Int?>(null) }
    val cutState by produceState<CutState?>(null, cutOffer.value, trackPoints) {
        value = null
        val index = cutOffer.value ?: return@produceState
        val part = summary ?: return@produceState
        val all = trackPoints?.all ?: return@produceState
        val cutTs = points?.getOrNull(index)?.timestamp ?: return@produceState
        value = CutState(index, viewModel.previewSplit(part.id, cutTs, all))
    }
    // Whether this track can be cut at all — a host that handles the split, a track that has
    // finished, since a still-recording one's last edge is still moving, and a cuttable writer.
    val splittable = canSplit && summary?.endedAt != null && TrackSplit.cuttable(summary.source)
    val darkTheme = LocalDarkTheme.current
    // No modes means no graph, no chips and a line in the activity's color — a manual track's typed
    // fixes carry no metric at all, and which writers can say that is availableColorModes's call.
    val measures = LocalMeasures.current
    val metric = remember(seams, altitudes, colorMode, activity, darkTheme, measures, colorModes, smoothed) {
        if (colorModes.isEmpty()) {
            null
        } else {
            trackColoring(plottedSeries(PlottedPoints(seams, altitudes), colorMode, measures, TrackOrigin.impliesMotion(summary?.source), smoothed), activity, darkTheme)
        }
    }
    val graph = remember(seams, metric) { metric?.let { metricGraphData(seams, it) } }
    val lineArgb = mapActivityArgb(activity, isMapDark())
    val scrubbed = remember(graph, points, source, lineArgb) { scrubberDataOf(graph, points.orEmpty(), source, lineArgb) }
    val lineColoring = remember(metric, points, lineArgb) { metric ?: solidColoring(points.orEmpty().size, lineArgb) }
    return TripSheet(
        trip = SheetTrip(focus, present, loads, chain, zones, shown),
        graph = SheetGraph(colorModes, lineColoring, scrubbed, debugStops, modeChoice, selection),
        cut = SheetCut(cutState, splittable, cutOffer, splitDialog),
        overruns = overruns,
        chips = chips,
        typeChoice = typeChoice,
    )
}

/** The cut and delete a trip's sheet asks for, each closing its host first and offering its undo. */
internal class TripWrites(val onSplit: (trackId: Long, atTs: Long) -> Unit, val onDelete: (trackIds: List<Long>) -> Unit)

/** [closes] ends the host's showing of the trip and reports whether it did: a host already closing writes nothing. */
@Composable
internal fun rememberTripWrites(viewModel: TrackListViewModel, undo: UndoSnackbar, closes: () -> Boolean): TripWrites {
    // Resolved here rather than in the callbacks below, which are not a composable scope.
    val splitUndoMessage = stringResource(R.string.undo_track_split)
    val trimUndoMessage = stringResource(R.string.undo_track_trimmed)
    val deletedUndoMessage = stringResource(R.string.timeline_undo_deleted)
    return TripWrites(
        onSplit = { trackId, atTs ->
            if (closes()) {
                viewModel.splitTrack(trackId, atTs) { split ->
                    undo.show(if (split.trimmed) trimUndoMessage else splitUndoMessage) {
                        viewModel.unsplitTracks(trackId, split)
                    }
                }
            }
        },
        onDelete = { trackIds -> if (closes()) undo.deleteTracks(viewModel, trackIds, deletedUndoMessage) },
    )
}

/** What the trip map's debug chips decide for a visit, and the chips themselves, null where none shows. */
internal class TripMapChips(val showExcluded: Boolean, val smoothed: Boolean, val content: (@Composable ColumnScope.() -> Unit)?)

/**
 * The trip map's chips for excluded points and smoothing, which change what the map draws for one [visit]. They
 * are debug tools, so a choice in one counts only while they show; otherwise excluded points follow
 * [excludedByDefault] and smoothing follows the setting.
 */
@Composable
private fun tripMapChips(visit: Long?, excludedByDefault: Boolean, hasExcluded: Boolean, smoothable: Boolean): TripMapChips {
    val chips = DebugTools.enabled
    var showExcludedOverride by remember(visit) { mutableStateOf<Boolean?>(null) }
    var smoothedOverride by remember(visit) { mutableStateOf<Boolean?>(null) }
    val showExcluded = showExcludedOverride.takeIf { chips } ?: excludedByDefault
    val smoothed = smoothedOverride.takeIf { chips } ?: LocalSmoothTracks.current
    val smoothingChip = chips && smoothable
    val excludedChip = chips && hasExcluded
    val content: (@Composable ColumnScope.() -> Unit)? = if (!smoothingChip && !excludedChip) {
        null
    } else {
        {
            if (smoothingChip) {
                MapFilterChip(selected = smoothed, label = stringResource(R.string.track_filter_smoothed)) {
                    smoothedOverride = !smoothed
                }
            }
            if (excludedChip) {
                MapFilterChip(selected = showExcluded, label = stringResource(R.string.track_filter_excluded)) {
                    showExcludedOverride = !showExcluded
                }
            }
        }
    }
    return TripMapChips(showExcluded, smoothed, content)
}

@Composable
internal fun TripSheetPeek(sheet: TripSheet, shown: TripFocus) {
    val status = TrackingStatus.state.collectAsStateWithLifecycle()
    // Derived, so a finished trip's peek is not composed again on every tick of the recorder.
    val wait by remember(shown) { derivedStateOf { recordingWait(shown, status.value) } }
    PeekCard {
        val stats = @Composable { TrackStatsHeader(shown.shownTrip, statsEnd(shown.shownTrip, sheet.trip.loads)) }
        when (val waiting = wait) {
            null -> stats()
            else -> RecordingWaitHeader(waiting, stats)
        }
    }
    if (shown is TripFocus.Part) {
        val graph = sheet.graph
        if (graph.colorModes.size > 1) ColorModeSelector(graph.colorMode, graph.colorModes) { graph.selectedMode = it }
        val scrubbed = graph.scrubbed
        if (scrubbed != null) {
            PeekCard {
                TrackScrubber(
                    data = scrubbed,
                    zone = sheet.trip.zones.start,
                    selectedIndex = graph.selectedIndex,
                    // A recording is not scrubbed: its newest fix is where the phone is, drawn by its own mark.
                    onSelect = { index: Int? -> graph.selectedIndex = index }.takeIf { shown.shownTrip.endedAt != null },
                    // The cut is offered on the scrubber, beside the fix it would cut at; what
                    // it does is worked out with the track it is about, and the plot renders the
                    // offer it is handed.
                    cut = sheet.cut.state,
                    onCutOffered = { index: Int -> sheet.cut.offeredIndex = index }.takeIf { sheet.cut.splittable },
                    onCut = { sheet.cut.confirming = true },
                    stops = graph.debugStops,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** The stats are laid out unseen beneath the text so the peek keeps its height when the first fix brings them back. */
@Composable
private fun RecordingWaitHeader(wait: RecordCardState, stats: @Composable () -> Unit) {
    val context = LocalContext.current
    val words = remember(context) { recorderWords(context) }
    val text = words.recorderText(wait, activity = null, deaf = false, live = null).detailLine()
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.alpha(0f).clearAndSetSemantics {}) { stats() }
        Text(
            text,
            modifier = Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The rows under a trip's peek. [onEditTrip] opens the trip form on a track, null where the host has
 * nowhere to open it; [onDelete] deletes one part or the whole trip, null where the host deletes
 * nothing; [onShowOnTimeline] is null for a trip not on the timeline.
 */
@Composable
internal fun TripSheetRaised(
    sheet: TripSheet,
    shown: TripFocus,
    endPadding: Dp,
    viewModel: TrackListViewModel,
    onEditTrip: ((TripDraft) -> Unit)?,
    onDelete: ((trackIds: List<Long>) -> Unit)?,
    onShowOnTimeline: ((Trip) -> Unit)?,
) {
    val context = LocalContext.current
    val storedPlaces by viewModel.storedPlaces.collectAsStateWithLifecycle()
    val actions = remember(shown, onEditTrip != null, onDelete != null) {
        pageActions(shown, canOpenForm = onEditTrip != null, canDelete = onDelete != null)
    }
    TrackSheetRows(
        focus = shown,
        chain = sheet.trip.chain,
        actions = actions,
        onShowWhole = sheet.trip::showWhole,
        onShowPart = sheet.trip::showPart,
        // The timeline's row for a recording is not a trip's row to scroll to.
        onShowOnTimeline = onShowOnTimeline?.takeIf { shown.trip.endedAt != null }?.let { show -> { show(shown.trip) } },
    ) { action ->
        val part = (shown as? TripFocus.Part)?.part
        when (action) {
            TrackAction.CHANGE_TYPE -> sheet.choosingType = true

            TrackAction.EDIT_TRIP -> if (part != null) onEditTrip?.invoke(tripDraftOf(part, sheet.points, storedPlaces, sheet.trip.zones.start))

            TrackAction.SHARE -> if (part != null) {
                viewModel.importExport.shareTracks(listOf(part.id)) { intent ->
                    if (intent != null) context.startActivity(intent)
                }
            }

            TrackAction.DELETE, TrackAction.DELETE_PART -> onDelete?.invoke(shown.shownTrip.parts.map { it.id })
        }
    }
    Spacer(Modifier.height(endPadding))
}

/** The dialogs a trip's sheet raises: the type choice, and the confirmation of a cut. */
@Composable
internal fun TripSheetDialogs(
    sheet: TripSheet,
    viewModel: TrackListViewModel,
    /**
     * Cut a track at the given timestamp — a split, or a trim where one half is not kept; the host
     * performs it, offers the undo and stops showing the trip. Null where splitting doesn't apply.
     */
    onSplit: ((trackId: Long, atTs: Long) -> Unit)?,
    onDelete: ((trackIds: List<Long>) -> Unit)?,
) {
    val summary = sheet.summary
    if (sheet.choosingType && summary != null) {
        ActivityTypeSheet(
            options = ActivityType.entries.filter { it.recording && it != ActivityType.UNKNOWN },
            selected = sheet.activity,
            onDismiss = { sheet.choosingType = false },
        ) { option ->
            // Selecting applies immediately: the summary flow re-emits and the title, icon, colors
            // and speed scale all follow — and so does the drawn path, on a choice that re-derives
            // the overrun.
            viewModel.setTrackActivity(summary.id, option)
        }
    }

    CutConfirmation(
        // Read only while the dialog is up, so a gesture's result recomposes no more than the graph.
        preview = if (sheet.cut.confirming) sheet.cut.state?.preview else null,
        original = summary,
        zone = sheet.trip.zones.start,
        onSplit = summary?.let { part -> onSplit?.let { split -> { atTs: Long -> split(part.id, atTs) } } },
        onDelete = summary?.let { part -> onDelete?.let { delete -> { delete(listOf(part.id)) } } },
        onDismiss = { sheet.cut.confirming = false },
    )
}

/**
 * Confirm a cut as what it does, off the [preview] the scrubber's offer already worked out — the
 * function the split writes from, so what this shows is what lands. A cut keeping both halves is a
 * split; one keeping a single half is a trim of the [original] trip, stated as how much shorter it
 * gets at that end, the discarded half being only how a trim is stored; one keeping neither does
 * nothing deleting the trip doesn't, so that is what it offers.
 */
@Composable
private fun CutConfirmation(
    preview: TrackRepository.SplitPreview?,
    original: TrackSummary?,
    /** The clock the cut and the halves are stated on — the track's start, as the graph's axis
     *  is: a cut is a point on that axis, not an arrival. */
    zone: ZoneId,
    onSplit: ((Long) -> Unit)?,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    if (preview == null || original == null || onSplit == null) return
    val originalEnd = original.endedAt ?: return
    val reader = timelineZone()
    val shiftColor = zoneShiftColor
    // All of these resolve before the builders below, none of which is a composable scope.
    val readerClock = LocalReaderClock.current

    @Composable
    fun Span(half: TrackRepository.SplitHalf) {
        val distance = fineDistanceText(half.distanceMeters)
        Text(
            buildAnnotatedString {
                appendTime(half.startedAt, zone, reader, shiftColor, readerClock)
                append(" – ")
                appendTime(half.endedAt, zone, reader, shiftColor, readerClock)
                append(" · $distance")
            },
        )
    }

    @Composable
    fun Note(text: String) = Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val trimmedStart = preview.trims && !preview.first.kept
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.ContentCut, contentDescription = null) },
        title = {
            Text(
                when {
                    preview.dropsBoth -> AnnotatedString(stringResource(R.string.track_split_drops_both_title))

                    preview.trims -> AnnotatedString(
                        stringResource(if (trimmedStart) R.string.track_trim_start_title else R.string.track_trim_end_title),
                    )

                    else -> annotatedStringResource(
                        R.string.track_split_at,
                        markedTime(preview.plan.cutTs, zone, reader, shiftColor, readerClock),
                    )
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    preview.dropsBoth -> {
                        Span(preview.first)
                        Span(preview.second)
                        Note(stringResource(R.string.track_split_drops_both_explainer))
                    }

                    preview.trims -> {
                        val trip = if (trimmedStart) preview.second else preview.first
                        Span(trip)
                        val shorter = fineDistanceText((original.distanceMeters - trip.distanceMeters).coerceAtLeast(0.0))
                        val moved = if (trimmedStart) trip.startedAt - original.startedAt else originalEnd - trip.endedAt
                        // Under a minute the duration would print as "0m", so only the distance is said.
                        val change = StayDeriver.reportable(moved)?.let { movedMs ->
                            stringResource(
                                if (trimmedStart) R.string.track_trim_starts_later else R.string.track_trim_ends_earlier,
                                durationText(movedMs),
                                shorter,
                            )
                        } ?: stringResource(
                            if (trimmedStart) R.string.track_trim_shorter_start else R.string.track_trim_shorter_end,
                            shorter,
                        )
                        Text(change)
                        Note(stringResource(R.string.track_trim_explainer))
                    }

                    else -> {
                        Span(preview.first)
                        // The time the two trips leave between them, stated only where the
                        // timeline's stay row would print a duration.
                        StayDeriver.reportable(preview.second.startedAt - preview.first.endedAt)?.let {
                            Note(stringResource(R.string.track_split_gap, durationText(it)))
                        }
                        Span(preview.second)
                        Note(stringResource(R.string.track_split_explainer))
                    }
                }
            }
        },
        confirmButton = {
            when {
                !preview.dropsBoth -> TextButton(onClick = {
                    onDismiss()
                    onSplit(preview.plan.cutTs)
                }) {
                    Text(stringResource(if (preview.trims) R.string.track_trim_confirm else R.string.track_split_confirm))
                }

                onDelete != null -> TextButton(onClick = {
                    onDismiss()
                    onDelete()
                }) { Text(stringResource(R.string.common_delete)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/**
 * This manual track as the trip form's input: its first and last fixes and the bounds they were
 * stamped at, under whatever the user calls those spots, the road shape between them, and its type.
 *
 * The times come from the *row*, not from the points, though a manual track has them equal by
 * construction — the row's bounds are the declaration, the points a restatement of it. A track still
 * recording has no arrival to state and hands over none; the form asks for one.
 */
private fun tripDraftOf(
    summary: TrackSummary,
    points: List<TrackPoint>?,
    places: List<Place>,
    zone: ZoneId,
): TripDraft {
    fun endAt(point: TrackPoint?, atMs: Long, statedPlaceId: Long?) = TripDraftEnd(
        at = point?.let { Coordinate(it.latitude, it.longitude) },
        // The user's own name for the spot where a place holds this end — so the card reads as the
        // timeline does, and committing creates nothing: the place that would claim the pin is the
        // one the name came from.
        placeName = point?.let { RoutePlaces.holding(it, places, AndroidDistance, statedPlaceId)?.label },
        timeMs = atMs,
    )
    return TripDraft(
        day = summary.startedAt.toLocalDate(zone),
        origin = endAt(points?.firstOrNull(), summary.startedAt, summary.startPlaceId),
        destination = summary.endedAt?.let { endAt(points?.lastOrNull(), it, summary.endPlaceId) },
        editing = EditedTrip(
            summary.id,
            path = ManualPath.shapeOf(points.orEmpty().map { Coordinate(it.latitude, it.longitude) }),
        ),
        activity = ActivityType.ofName(summary.activityType),
    )
}

@Composable
private fun PeekCard(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = groupedRowShape(0, 1), content = content)
}

/** The part [sheet] shows, as a map draws it: null for a whole trip, and until the part's fixes load. */
@Composable
internal fun rememberSubjectTrack(sheet: TripSheet?): SubjectTrack? {
    val points = sheet?.points ?: return null
    val coloring = sheet.graph.lineColoring
    val stops = sheet.graph.debugStops
    val activity = sheet.activity
    val dashed = TrackOrigin.impliesMotion(sheet.summary?.source)
    val smoothed = sheet.chips.smoothed
    val path = remember(points, activity, dashed, smoothed) { TrackPath(points, activity, dashed, smoothed) }
    // The picked fix is state keyed on the fixes, as this is, so the sheet remembered here reads the live one.
    return remember(points, coloring, stops, path) { SubjectTrack(points, coloring, path, stops) { sheet.graph.selectedIndex } }
}
