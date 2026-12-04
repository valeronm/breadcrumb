package io.github.valeronm.breadcrumb.ui.tracks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditLocationAlt
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.OnlinePlaceSearch
import io.github.valeronm.breadcrumb.data.TrackRepository
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.atlas.CityAtlas
import io.github.valeronm.breadcrumb.domain.atlas.SpotCity
import io.github.valeronm.breadcrumb.domain.isNamed
import io.github.valeronm.breadcrumb.domain.pin
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.places.PlaceSearch
import io.github.valeronm.breadcrumb.domain.places.TripPlaces
import io.github.valeronm.breadcrumb.domain.places.placeCategory
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.tracks.EndTime
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.ui.ActivityTypeSheet
import io.github.valeronm.breadcrumb.ui.BackNavIcon
import io.github.valeronm.breadcrumb.ui.DiscStyle
import io.github.valeronm.breadcrumb.ui.IconDisc
import io.github.valeronm.breadcrumb.ui.LocalDateDialog
import io.github.valeronm.breadcrumb.ui.MapFilterChip
import io.github.valeronm.breadcrumb.ui.MapStackLegend
import io.github.valeronm.breadcrumb.ui.OnlineLookup
import io.github.valeronm.breadcrumb.ui.OsmCredit
import io.github.valeronm.breadcrumb.ui.SaveAction
import io.github.valeronm.breadcrumb.ui.SearchDropdown
import io.github.valeronm.breadcrumb.ui.SearchField
import io.github.valeronm.breadcrumb.ui.SearchNoteRow
import io.github.valeronm.breadcrumb.ui.SearchResultRow
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.TripRowCard
import io.github.valeronm.breadcrumb.ui.canvasTopBarColors
import io.github.valeronm.breadcrumb.ui.discIcon
import io.github.valeronm.breadcrumb.ui.format.LocalReaderClock
import io.github.valeronm.breadcrumb.ui.format.compactDayYearFormat
import io.github.valeronm.breadcrumb.ui.format.countryDisplayName
import io.github.valeronm.breadcrumb.ui.format.distanceText
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.format.listedCityName
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.groupedRowShape
import io.github.valeronm.breadcrumb.ui.icon
import io.github.valeronm.breadcrumb.ui.map.LocalSmoothTracks
import io.github.valeronm.breadcrumb.ui.map.MapCover
import io.github.valeronm.breadcrumb.ui.map.MapInset
import io.github.valeronm.breadcrumb.ui.map.MapLibreTripMap
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.PlaceMarker
import io.github.valeronm.breadcrumb.ui.map.centerOn
import io.github.valeronm.breadcrumb.ui.mapStackArrangement
import io.github.valeronm.breadcrumb.ui.mark
import io.github.valeronm.breadcrumb.ui.placeDiscStyle
import io.github.valeronm.breadcrumb.ui.places.PlaceEditScreen
import io.github.valeronm.breadcrumb.ui.rememberOnlineLookup
import io.github.valeronm.breadcrumb.ui.rowCardBorder
import io.github.valeronm.breadcrumb.ui.rowCardColors
import io.github.valeronm.breadcrumb.ui.searchNotes
import io.github.valeronm.breadcrumb.ui.statedTitleColor
import io.github.valeronm.breadcrumb.ui.timeline.annotatedStringResource
import io.github.valeronm.breadcrumb.ui.timeline.markedTime
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.zoneShiftColor
import io.github.valeronm.breadcrumb.ui.timeline.zoneShiftLabel
import io.github.valeronm.breadcrumb.ui.touchHalo
import io.github.valeronm.breadcrumb.ui.trackRowSpan
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import io.github.valeronm.breadcrumb.data.Settings as AppSettings

/** Material's icon size, which its library keeps internal. */
private val GlyphSize = 24.dp

@Composable
internal fun rememberTouchingTracks(viewModel: TrackListViewModel, beforeId: Long, afterId: Long?): State<List<TouchingTrack>> {
    val smoothed = LocalSmoothTracks.current
    return produceState(emptyList(), beforeId, afterId, smoothed) {
        value = viewModel.touchingTracks(beforeId, afterId, smoothed).toList().filterNotNull()
    }
}

/**
 * Enter a trip nothing recorded — a flight, a leg with the phone dead — as two pins and two times,
 * inserted as a manual track, with a router's road shape between them where one was asked for. Each
 * end's typed time is read in the IANA zone of the city the atlas resolves its pin to (shown on the
 * end's card, never silently applied), so a past flight's times can be entered as the boarding pass
 * states them.
 * Everything is local until the check mark commits, so backing out discards by construction — the
 * [PlaceEditScreen] pattern.  What the form opens holding is [draft]'s — the ends a gap's page
 * could already fill in, or nothing but the day the Timeline was showing. **It is also how a manual trip
 * is edited** ([TripDraft.editing]): the same two pins, two times and road shape, rewritten onto the
 * row they came from, since what a hand-entered trip *is* and what the form asks for are the same
 * thing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddTripScreen(
    viewModel: TrackListViewModel,
    draft: TripDraft,
    leaving: Boolean,
    onClose: () -> Unit,
) {
    // A second gap's form can open while the first is still animating out.
    val state = remember(draft) { AddTripState(draft) }
    val origin = state.origin
    val destination = state.destination
    val saving by viewModel.savingManualTrack.collectAsStateWithLifecycle()
    // The tracks the form was opened between, whatever is typed after: a gap's draft names them, and
    // a trip being edited sits between its neighbors on the timeline.
    val smoothed = LocalSmoothTracks.current
    val touching by produceState<Pair<TouchingTrack?, TouchingTrack?>>(null to null, draft, smoothed) {
        val (before, after) = draft.editing?.let { viewModel.tracksAround(it.trackId) }
            ?: draft.tracksAround
        value = viewModel.touchingTracks(before, after, smoothed)
    }
    val touchingBefore = touching.first?.takeIf { draft.editing != null || draft.origin != null }
    val touchingAfter = touching.second?.takeIf { draft.editing != null || draft.destination != null }
    val drawnTouching = listOfNotNull(touchingBefore, touchingAfter)
    val leg = state.leg
    val context = LocalContext.current
    val routingOn = remember { AppSettings.isOnlineRouting(context) }
    val scope = rememberCoroutineScope()

    val originCity by produceState<SpotCity?>(null, origin.pin) {
        value = origin.pin?.let { viewModel.cityAt(it) }
    }
    val destinationCity by produceState<SpotCity?>(null, destination.pin) {
        value = destination.pin?.let { viewModel.cityAt(it) }
    }
    val originZone = originCity?.zone ?: timelineZone()
    val destinationZone = destinationCity?.zone ?: timelineZone()

    val originDays = ManualPath.openDays(touching.first?.boundMs, touching.second?.boundMs, originZone)
    val destinationDays = ManualPath.openDays(touching.first?.boundMs, touching.second?.boundMs, destinationZone)
    val departMs = origin.epochIn(originZone)
    val arriveMs = destination.epochIn(destinationZone)
    val continuing = ManualPath.continuing(
        departMs,
        arriveMs,
        previousEndMs = touching.first?.boundMs,
        nextStartMs = touching.second?.boundMs,
    )
    val canEstimate = state.canEstimate(originZone, destinationZone)

    // Resolved here: the result lands outside the composition.
    val noRoadsMessage = stringResource(R.string.addtrip_no_roads)

    fun followRoads() {
        val by = state.profile ?: return
        val from = origin.pin ?: return
        val to = destination.pin ?: return
        state.fetchingRoute = true
        scope.launch {
            val found = viewModel.routeOnline(by, from, to)
            state.fetchingRoute = false
            if (found == null) {
                viewModel.say(noRoadsMessage)
            } else {
                state.applyRoute(RoutedLeg(by, from, to, found.shape, found.durationMs), originZone, destinationZone)
            }
        }
    }

    val error = when {
        departMs != null && arriveMs != null && arriveMs <= departMs ->
            stringResource(R.string.addtrip_error_order)

        departMs != null && departMs > System.currentTimeMillis() ->
            stringResource(R.string.addtrip_error_future)

        else -> null
    }
    // Resolved here: the save callback below runs outside the composition.
    val overlapsMessage = stringResource(R.string.addtrip_overlaps)
    val goneMessage = stringResource(R.string.addtrip_gone)
    // A drafted end can carry a time without a pin (an unfixed gap side).
    val ready = state.activity != null &&
        origin.pin != null &&
        destination.pin != null &&
        departMs != null &&
        arriveMs != null &&
        error == null

    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded),
    )

    fun finishPinPlacement() {
        // Closing the results list otherwise leaves the keyboard covering the end cards.
        focusManager.clearFocus()
        keyboard?.hide()
        if (state.picking == null) {
            // Refit after sheetState.expand() finishes so the fit uses the expanded sheet's insets.
            state.sheetLowered = false
            if (sheetState.currentValue == SheetValue.Expanded) {
                state.frameKey++
            } else {
                scope.launch {
                    sheetState.expand()
                    state.frameKey++
                }
            }
        }
    }

    fun placePin(at: Coordinate, placeName: String? = null) {
        if (state.placePin(at, placeName)) finishPinPlacement()
    }

    fun stopPicking() {
        state.picking = null
        if (state.sheetLowered) {
            state.sheetLowered = false
            scope.launch { sheetState.expand() }
        }
    }

    fun takeTouching(track: TouchingTrack) {
        if (state.takeTouching(track, touching)) finishPinPlacement()
    }

    BackHandler(enabled = state.canStopPicking, onBack = ::stopPicking)

    val storedPlaces by viewModel.storedPlaces.collectAsStateWithLifecycle()
    val tripPlaces = remember(
        storedPlaces, origin.pin, origin.placeName, destination.pin, destination.placeName,
    ) {
        previewTripPlaces(
            listOf(TripPlaces.End(origin.pin, origin.placeName), TripPlaces.End(destination.pin, destination.placeName)),
            storedPlaces,
        )
    }
    val (originPlace, destinationPlace) = tripPlaces.outcomes
    val agreement = remember(tripPlaces) {
        StayDeriver.Agreement(StayDeriver.Params(), AndroidDistance, tripPlaces.seeds)
    }
    fun stay(left: ManualPath.StaySide?, right: ManualPath.StaySide?) =
        if (left != null && right != null) ManualPath.stayMs(left, right, agreement) else null
    val stayBeforeMs = stay(touchingBefore?.side, origin.side(departMs))
    val stayAfterMs = stay(destination.side(arriveMs), touchingAfter?.side)
    val cover = remember { MapCover() }
    val peekHeight = BottomSheetDefaults.SheetPeekHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val peekPx = with(LocalDensity.current) { peekHeight.roundToPx() }
    SideEffect(peekPx) { cover.loweredPx = peekPx }
    fun pick(end: ManualPath.End) {
        state.picking = end
        if (sheetState.currentValue == SheetValue.Expanded) {
            state.sheetLowered = true
            scope.launch { sheetState.partialExpand() }
        }
    }
    BottomSheetScaffold(
        scaffoldState = rememberBottomSheetScaffoldState(
            sheetState,
        ),
        containerColor = MaterialTheme.colorScheme.background,
        sheetPeekHeight = peekHeight,
        sheetDragHandle = {
            BottomSheetDefaults.DragHandle(
                Modifier.onGloballyPositioned { cover.sheetTop = it.boundsInWindow().top },
            )
        },
        sheetContent = {
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TripEndCard(
                        shape = groupedRowShape(0, 3),
                        mark = endMark(originPlace, ManualPath.End.ORIGIN in continuing),
                        label = stayBeforeMs?.let { stringResource(R.string.addtrip_departure_stayed, durationText(it)) }
                            ?: stringResource(R.string.addtrip_departure),
                        end = origin,
                        city = originCity,
                        zone = originZone,
                        active = state.picking == ManualPath.End.ORIGIN,
                        onCenter = { state.centerOn(origin) },
                        onPick = { pick(ManualPath.End.ORIGIN) },
                        onEditDate = { state.editOrigin(date = true, originZone, originDays) },
                        days = originDays,
                        onEditTime = { state.editOrigin(date = false, originZone, originDays) },
                        canEstimate = canEstimate,
                        onEstimate = { state.estimate(ManualPath.End.ORIGIN, originZone, destinationZone) },
                        onRestore = state::restoreTimes,
                    )
                    TripLegRow(
                        shape = groupedRowShape(1, 3),
                        activity = state.activity,
                        onShow = { state.frameKey++ },
                        onChangeType = { state.choosingType = true },
                        lengthM = leg?.lengthM ?: origin.pin?.let { from ->
                            destination.pin?.let { to -> ManualPath.lengthM(listOf(from, to), AndroidDistance) }
                        },
                        departMs = departMs,
                        departZone = originZone,
                        arriveMs = arriveMs,
                        arriveZone = destinationZone,
                    )
                    TripEndCard(
                        shape = groupedRowShape(2, 3),
                        mark = endMark(destinationPlace, ManualPath.End.DESTINATION in continuing),
                        label = stayAfterMs?.let { stringResource(R.string.addtrip_arrival_stayed, durationText(it)) }
                            ?: stringResource(R.string.addtrip_arrival),
                        end = destination,
                        city = destinationCity,
                        zone = destinationZone,
                        active = state.picking == ManualPath.End.DESTINATION,
                        onCenter = { state.centerOn(destination) },
                        onPick = { pick(ManualPath.End.DESTINATION) },
                        onEditDate = { state.editDestination(date = true, destinationZone, departMs, destinationDays) },
                        days = destinationDays,
                        onEditTime = { state.editDestination(date = false, destinationZone, departMs, destinationDays) },
                        canEstimate = canEstimate,
                        onEstimate = { state.estimate(ManualPath.End.DESTINATION, originZone, destinationZone) },
                        onRestore = state::restoreTimes,
                    )
                }
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                colors = canvasTopBarColors(),
                title = {
                    Text(
                        stringResource(
                            if (draft.editing != null) {
                                R.string.addtrip_title_edit
                            } else {
                                R.string.addtrip_title_add
                            },
                        ),
                    )
                },
                navigationIcon = { BackNavIcon(onClose) },
                actions = {
                    // A saved trip closes the form, and `savingManualTrack` clears before the close ends.
                    SaveAction(enabled = ready && !saving && !leaving) {
                        val type = state.activity ?: return@SaveAction
                        val from = origin.pin ?: return@SaveAction
                        val to = destination.pin ?: return@SaveAction
                        if (departMs == null || arriveMs == null) return@SaveAction
                        viewModel.saveManualTrack(
                            draft.editing?.trackId,
                            TrackListViewModel.ManualTrip(
                                type,
                                TrackListViewModel.ManualTripEnd(
                                    TrackRepository.ManualEnd(from, departMs),
                                    origin.placeName,
                                ),
                                TrackListViewModel.ManualTripEnd(
                                    TrackRepository.ManualEnd(to, arriveMs),
                                    destination.placeName,
                                ),
                                leg?.shape.orEmpty(),
                            ),
                        ) { result ->
                            val refusal = when (result) {
                                is TrackRepository.ManualTrackResult.Saved -> null
                                TrackRepository.ManualTrackResult.Overlapping -> overlapsMessage
                                TrackRepository.ManualTrackResult.NotEditable -> goneMessage
                            }
                            if (refusal == null) {
                                onClose()
                            } else {
                                viewModel.say(refusal)
                            }
                        }
                    }
                },
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            val queryState = remember { TextFieldState() }
            // A query is for the end being picked, and is not carried to the next one.
            LaunchedEffect(state.picking) { queryState.clearText() }
            val query by remember(queryState) { derivedStateOf { queryState.text.toString() } }
            // An unnamed row reads as the unnamed cluster it seeds, which this form neither draws
            // nor offers.
            val savedPlaces = remember(storedPlaces) { storedPlaces.filter { it.isNamed } }
            val summaries by viewModel.places.collectAsStateWithLifecycle()
            val visits = remember(summaries) {
                summaries.orEmpty().mapNotNull { s -> s.place?.let { it.id to s.visitCount } }.toMap()
            }
            // Keyed on the counts' contents: most summaries emissions leave them as they were, and a
            // new field rebuilds the map's whole pin source.
            val placeField = remember(savedPlaces, visits) {
                savedPlaces.map { place ->
                    OverviewPlace(
                        marker = PlaceMarker(place.pin, place),
                        key = PlaceResolver.keyOf(place.id),
                        visits = visits[place.id] ?: 0,
                    )
                }
            }
            // Pre-folded once per list — PlaceSearch's contract for filtering per keystroke.
            val foldedLabels = remember(savedPlaces) { savedPlaces.map { PlaceSearch.fold(it.label.orEmpty()) } }
            // Nearest what the map is looking at first: a name is rarely unique across a history —
            // "Home", "Hotel", the same shop in three cities — and the ground on screen is the only
            // thing said about which one is meant. Falls back to the table's order until the map has
            // settled once, which is the order this list had before there was anything to sort by.
            // Derived rather than keyed on the map's center, which moves on every camera settle: it
            // is read only while there is a query to sort.
            val placeMatches by remember(savedPlaces, foldedLabels) {
                derivedStateOf {
                    val needle = PlaceSearch.fold(query)
                    if (needle.isEmpty()) {
                        emptyList()
                    } else {
                        val matches = savedPlaces.filterIndexed { i, _ -> foldedLabels[i].contains(needle) }
                        val from = state.mapCenter
                        if (from == null) {
                            matches
                        } else {
                            // Measured once per place and sorted on the answer: a comparator that
                            // measured would run an ellipsoidal solve on both sides of every
                            // comparison, and a one-letter query can match hundreds of places.
                            matches.map { it to AndroidDistance.meters(from.lat, from.lon, it.lat, it.lon) }
                                .sortedBy { (_, meters) -> meters }
                                .map { (place, _) -> place }
                        }
                    }
                }
            }
            // Where each matched place sits, so a saved pin says as much about itself as a city or
            // an online hit does — two spots the user called "Mum's" are told apart by nothing else.
            // Filled in as rows appear and kept for the form's life: typing a name walks the same
            // handful of places on every keystroke, and a stored null is an answer (nothing in the
            // atlas reaches there), not a miss to retry.
            val placeCities = remember { mutableStateMapOf<Long, SpotCity?>() }
            LaunchedEffect(placeMatches) {
                for (place in placeMatches) {
                    if (place.id in placeCities) continue
                    placeCities[place.id] = viewModel.cityAt(place.pin)
                }
            }
            val cityHits by produceState(emptyList<CityAtlas.Hit>(), query) {
                value = if (query.isBlank()) {
                    emptyList()
                } else {
                    // Let typing settle before a scan of 160k names; the field filter above is
                    // cheap enough to run unthrottled.
                    delay(150)
                    viewModel.searchCities(query, limit = 6)
                }
            }
            fun pickResult(at: Coordinate, placeName: String? = null) {
                placePin(at, placeName)
                queryState.clearText()
            }
            val lookup by rememberOnlineLookup(query, near = origin.pin ?: destination.pin, viewModel)
            Box(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onGloballyPositioned {
                        val bounds = it.boundsInWindow()
                        cover.mapTop = bounds.top
                        cover.mapBottom = bounds.bottom
                    },
            ) {
                MapLibreTripMap(
                    origin = origin.pin,
                    destination = destination.pin,
                    places = placeField,
                    showPlaces = state.picking != null,
                    shape = leg?.shape.orEmpty(),
                    activity = state.activity,
                    touching = drawnTouching,
                    onTouchingTap = ::takeTouching,
                    originPlace = originPlace,
                    destinationPlace = destinationPlace,
                    continuing = continuing,
                    onLongPress = ::placePin,
                    onPlaceTap = ::placePin,
                    center = state.centerRequest,
                    frameKey = state.frameKey,
                    onCenterSettled = { state.mapCenter = it },
                    obscured = cover::insets,
                    modifier = Modifier.fillMaxSize(),
                )
                val halo = touchHalo(FilterChipDefaults.Height)
                Column(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(top = MapInset)
                        .onGloballyPositioned { cover.headerBottom = it.boundsInWindow().bottom },
                    verticalArrangement = mapStackArrangement(),
                ) {
                    if (state.picking != null) {
                        SearchDropdown(
                            query = query,
                            open = query.isNotBlank(),
                            field = { anchor ->
                                SearchField(
                                    state = queryState,
                                    placeholder = stringResource(R.string.addtrip_search_placeholder),
                                    busyLabel = if (lookup is OnlineLookup.Searching) {
                                        stringResource(R.string.common_online_searching)
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = MapInset)
                                        .padding(bottom = halo)
                                        .shadow(3.dp, CircleShape)
                                        .then(anchor),
                                )
                            },
                        ) {
                            for (place in placeMatches) {
                                val label = place.label ?: continue
                                SearchResultRow(
                                    icon = Icons.Filled.Place,
                                    label = label,
                                    detail = placeCities[place.id]?.let { localityLabel(it) },
                                ) {
                                    pickResult(place.pin, label)
                                }
                            }
                            for (hit in cityHits) {
                                SearchResultRow(
                                    icon = Icons.Filled.LocationCity,
                                    label = hit.name,
                                    detail = countryDisplayName(hit.country),
                                ) {
                                    pickResult(Coordinate(hit.lat, hit.lon))
                                }
                            }
                            // Below the local sections, minus what they already show — the
                            // geocoder returns big cities too, and "Lisbon" twice reads as a
                            // glitch, not as two sources.
                            val onlineHits = lookup.hits
                            val online = remember(cityHits, onlineHits) {
                                val cities = cityHits.map { PlaceSearch.fold(it.name) }.toSet()
                                OnlinePlaceSearch.distinctRows(
                                    onlineHits.filter { PlaceSearch.fold(it.name) !in cities },
                                )
                            }
                            for (hit in online) {
                                SearchResultRow(
                                    icon = Icons.Filled.TravelExplore,
                                    label = hit.name,
                                    detail = hit.locality,
                                ) {
                                    // The one pick that knows its own name — carried so the
                                    // commit can create the place this end will have stayed at.
                                    pickResult(Coordinate(hit.lat, hit.lon), hit.name)
                                }
                            }
                            if (online.isNotEmpty()) OsmCredit()
                            val anyRows = placeMatches.isNotEmpty() || cityHits.isNotEmpty() || online.isNotEmpty()
                            for (note in searchNotes(lookup, anyRows)) SearchNoteRow(note)
                        }
                    }
                    Column(
                        Modifier.padding(horizontal = MapInset),
                        verticalArrangement = mapStackArrangement(),
                    ) {
                        val roadTrip = state.profile != null && origin.pin != null && destination.pin != null
                        if (routingOn && roadTrip) {
                            MapFilterChip(
                                selected = leg != null,
                                enabled = !state.fetchingRoute,
                                label = if (leg == null) {
                                    stringResource(R.string.addtrip_follow_roads)
                                } else {
                                    stringResource(
                                        R.string.addtrip_along_roads,
                                        distanceText(leg.lengthM),
                                        durationText(leg.durationMs),
                                    )
                                },
                            ) {
                                if (leg == null) {
                                    followRoads()
                                } else {
                                    state.clearRoute()
                                }
                            }
                        }
                        state.picking?.let { which ->
                            MapStackLegend {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(
                                            if (which == ManualPath.End.DESTINATION) {
                                                R.string.addtrip_tap_destination
                                            } else {
                                                R.string.addtrip_tap_origin
                                            },
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    if (state.canStopPicking) {
                                        IconButton(onClick = ::stopPicking, modifier = Modifier.size(28.dp)) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.common_cancel),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.choosingType) {
        ActivityTypeSheet(
            options = MANUAL_TRIP_TYPES,
            selected = state.activity,
            onDismiss = { state.choosingType = false },
        ) {
            state.activity = it
        }
    }

    state.editing?.let { edit ->
        val end = state.endOf(edit.which)
        val closeDialogs = { state.editing = null }
        // A pick of one half keeps the other as the end shows it, an estimate included.
        val shownMs = end.epochIn(edit.zone)
        fun commit(time: EndTime) = state.commitTime(edit, time, originZone, destinationZone)
        // The picker states share one call site, so without key() the arrival picker would keep
        // the departure picker's state.
        key(end, edit.date) {
            if (edit.date) {
                LocalDateDialog(
                    initial = edit.start.toLocalDate(),
                    confirmLabel = stringResource(R.string.common_ok),
                    onConfirm = { commit(EndTime.withDate(shownMs, it, edit.zone)) },
                    onDismiss = closeDialogs,
                    days = edit.days,
                )
            } else {
                val initial = edit.start.toLocalTime()
                val timeState = rememberTimePickerState(
                    initialHour = initial.hour,
                    initialMinute = initial.minute,
                )
                TimePickerDialog(
                    onDismissRequest = closeDialogs,
                    title = {
                        Column(Modifier.padding(bottom = 16.dp)) {
                            Text(
                                // Whole, rather than a noun the dialog appends "time" to.
                                stringResource(
                                    when (edit.which) {
                                        ManualPath.End.ORIGIN -> R.string.addtrip_departure_time_title
                                        ManualPath.End.DESTINATION -> R.string.addtrip_arrival_time_title
                                    },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // The hour typed here is read on the end's clock, not the reader's.
                            zoneShiftLabel(edit.start.toInstant().toEpochMilli(), edit.zone, timelineZone())?.let {
                                Text(
                                    stringResource(R.string.addtrip_local_clock_note, it),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                // The picker opened on the day the end shows, or holds alone.
                                commit(
                                    EndTime.Typed(
                                        edit.start.toLocalDate(),
                                        LocalTime.of(timeState.hour, timeState.minute),
                                    ),
                                )
                            },
                        ) { Text(stringResource(R.string.common_ok)) }
                    },
                    dismissButton = {
                        TextButton(onClick = closeDialogs) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    },
                ) { TimePicker(timeState) }
            }
        }
    }
}

/**
 * How an end's row is marked, as the timeline will mark the stay there: the place it will show, if
 * any ([TripPlaces.plan]) — or a point where it carries straight on from a recorded track and no
 * stay will stand.
 */
private class EndMark(val icon: ImageVector, val disc: DiscStyle, val name: String?)

@Composable
private fun endMark(place: TripPlaces.Outcome, continues: Boolean): EndMark {
    val neutral = placeDiscStyle(null)
    val name = place.name
    val marker = TripPlaces.markerOf(place, continues)
    return when {
        marker == TripPlaces.Marker.POINT -> EndMark(Icons.Filled.FiberManualRecord, neutral, name)

        place is TripPlaces.Outcome.Held ->
            EndMark(place.place.placeCategory.discIcon, placeDiscStyle(place.place.placeCategory), name)

        marker == TripPlaces.Marker.SPOT -> EndMark(Icons.Outlined.Place, neutral, null)

        else -> EndMark(Icons.Filled.Place, neutral, name)
    }
}

/** Where a spot is: the atlas's city, its region where the atlas holds a namesake, and its country
 *  spelled out — one wording across this form, so a place cannot read as two different answers. */
@Composable
private fun localityLabel(spot: SpotCity): String =
    stringResource(R.string.addtrip_locality, listedCityName(spot), countryDisplayName(spot.city.country))

/**
 * One end of the trip as the timeline row of the stay it will leave or arrive at. Its date and time
 * wait for the pin, because until one is placed there is no zone to read them in.
 */
@Composable
private fun TripEndCard(
    shape: RoundedCornerShape,
    mark: EndMark,
    /** Which end this is, with the stay the timeline will show beside it. */
    label: String,
    end: TripEnd,
    city: SpotCity?,
    zone: ZoneId,
    active: Boolean,
    onCenter: () -> Unit,
    /** Makes this end the one search, the saved places and a long-press place. */
    onPick: () -> Unit,
    onEditDate: () -> Unit,
    /** The days this end's date picker offers, a single one leaving nothing to pick. */
    days: ClosedRange<LocalDate>?,
    onEditTime: () -> Unit,
    canEstimate: Boolean,
    onEstimate: () -> Unit,
    onRestore: () -> Unit,
) {
    val pin = end.pin
    val dayFixed = days != null && days.start == days.endInclusive
    // The time an estimate along the road stands in for until restored.
    val ownMs = end.own.epochIn(zone)
    val title = when {
        mark.name != null -> mark.name
        city != null -> localityLabel(city)
        pin != null -> stringResource(R.string.addtrip_pin_placed)
        else -> stringResource(R.string.addtrip_no_pin)
    }
    val unset = pin == null
    Card(
        onClick = onCenter,
        shape = shape,
        colors = rowCardColors(outlined = unset),
        border = if (active) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else rowCardBorder(outlined = unset),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            IconDisc(mark.icon, mark.disc, contentDescription = null)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            color = statedTitleColor(mark.name != null),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!active) {
                        IconButton(onClick = onPick) {
                            Icon(
                                Icons.Outlined.EditLocationAlt,
                                contentDescription = stringResource(R.string.addtrip_change_place),
                            )
                        }
                    }
                }
                // Rendered off the same instant the row will store, in the app's own formats — the
                // year included, because a hand-entered trip is usually months old — and the time
                // marked with its shift from the reader's clock, exactly as the timeline will mark
                // the committed trip's.
                val at = end.epochIn(zone)
                val reader = timelineZone()
                val shiftColor = zoneShiftColor
                val estimated = end.coupledMs != null
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val date = end.dateIn(zone)
                    AssistChip(
                        onClick = onEditDate,
                        enabled = pin != null && !dayFixed,
                        label = {
                            Text(date?.format(compactDayYearFormat) ?: stringResource(R.string.addtrip_pick_date))
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    AssistChip(
                        onClick = onEditTime,
                        enabled = pin != null,
                        label = {
                            Text(
                                at?.let { markedTime(it, zone, reader, shiftColor, LocalReaderClock.current) }
                                    ?: AnnotatedString(stringResource(R.string.addtrip_pick_time)),
                            )
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    // An estimate over no time of the end's own has nothing to restore.
                    if (if (estimated) ownMs != null else canEstimate) {
                        TextButton(
                            onClick = if (estimated) onRestore else onEstimate,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                stringResource(
                                    if (estimated) R.string.addtrip_restore_time else R.string.addtrip_estimate,
                                ),
                            )
                        }
                    }
                }
                // Shown with the time it replaced, which is what Restore gives back.
                if (estimated) {
                    Text(
                        ownMs?.let {
                            annotatedStringResource(
                                R.string.addtrip_estimated_was,
                                markedTime(it, zone, reader, shiftColor, LocalReaderClock.current),
                            )
                        } ?: AnnotatedString(stringResource(R.string.addtrip_estimated)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }
        }
    }
}

/** The trip as its timeline track row will read once saved. */
@Composable
private fun TripLegRow(
    shape: RoundedCornerShape,
    activity: ActivityType?,
    /** Frames the whole trip, as tapping an end's card centers on that end. */
    onShow: () -> Unit,
    onChangeType: () -> Unit,
    lengthM: Double?,
    departMs: Long?,
    departZone: ZoneId,
    arriveMs: Long?,
    arriveZone: ZoneId,
) {
    // A track always has both ends.
    val span = if (departMs != null && arriveMs != null) {
        val length = if (arriveMs > departMs) durationText(departMs, arriveMs) else null
        trackRowSpan(departMs, departZone, arriveMs, arriveZone, length)
    } else {
        null
    }
    TripRowCard(
        shape = shape,
        activity = activity,
        name = activity?.let { stringResource(it.labelRes) } ?: stringResource(R.string.addtrip_no_type),
        typed = activity != null,
        lengthM = lengthM,
        span = span,
        onClick = onShow,
        outlined = activity == null,
        trailing = {
            // Into the row's end padding by its touch halo, so the glyph keeps the row's 16 dp inset.
            IconButton(onClick = onChangeType, modifier = Modifier.offset(x = touchHalo(GlyphSize))) {
                Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.addtrip_change_type))
            }
        },
    )
}
