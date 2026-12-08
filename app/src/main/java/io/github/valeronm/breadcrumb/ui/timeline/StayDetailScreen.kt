package io.github.valeronm.breadcrumb.ui.timeline

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.pin
import io.github.valeronm.breadcrumb.domain.places.EndpointFix
import io.github.valeronm.breadcrumb.domain.places.NearbyPlaces
import io.github.valeronm.breadcrumb.domain.places.PlaceClusterer
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.ui.MapFilterChip
import io.github.valeronm.breadcrumb.ui.MapSheetPage
import io.github.valeronm.breadcrumb.ui.PlaceChoice
import io.github.valeronm.breadcrumb.ui.PlaceChoiceRows
import io.github.valeronm.breadcrumb.ui.SheetSize
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.format.fineDistanceText
import io.github.valeronm.breadcrumb.ui.map.MapInsets
import io.github.valeronm.breadcrumb.ui.map.MapLibreStayMap
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.PlaceMarker
import io.github.valeronm.breadcrumb.ui.map.StayOverlay
import io.github.valeronm.breadcrumb.ui.map.StayTouching
import io.github.valeronm.breadcrumb.ui.map.UnnamedDot
import io.github.valeronm.breadcrumb.ui.map.stayFade
import io.github.valeronm.breadcrumb.ui.map.stayFramedPlaces
import io.github.valeronm.breadcrumb.ui.tracks.rememberTouchingTracks

@Composable
internal fun StayDetailScreen(
    afterTrackId: Long,
    viewModel: TrackListViewModel,
    writes: StayWrites,
    onBack: () -> Unit,
    onShowOnTimeline: (StayDeriver.Stay) -> Unit,
    onOpenPlace: (String) -> Unit,
) {
    val flow = remember(afterTrackId) { viewModel.stayDetail(afterTrackId) }
    val state by flow.collectAsStateWithLifecycle(initialValue = null)
    val back by rememberUpdatedState(onBack)
    LaunchedEffect(state == StayState.Gone) {
        if (state == StayState.Gone) back()
    }
    val d = state as? StayDetail
    val sheet = remember { StaySheetState() }

    MapSheetPage(
        topBar = {},
        subject = d,
        topInset = WindowInsets.statusBars,
        size = SheetSize.WrapsInSteps,
        hasMiddle = stayHasMiddle(d),
        map = { peekKey, _, obscured ->
            if (d != null) StayMap(d, viewModel, peekKey != 0, obscured)
        },
    ) { detail, slots ->
        StayPageRows(detail, slots, viewModel, writes, sheet, onOpenPlace, onBack, onShowOnTimeline)
    }

    StaySheetDialogs(d, sheet, writes)
}

@Composable
private fun StayMap(detail: StayDetail, viewModel: TrackListViewModel, frameKey: Any, obscured: () -> MapInsets) {
    val content = rememberStayMapContent(detail, viewModel)
    MapLibreStayMap(
        stay = content.overlay,
        places = content.field.places,
        frameKey = frameKey,
        obscured = obscured,
        modifier = Modifier.fillMaxSize(),
        topStart = content.chip,
    )
}

/** What a stay's map draws, on the stay's page and over the Map tab's day, and the chip that shows its endpoints. */
internal class StayMapContent(val field: StayMapPlaces, val overlay: StayOverlay, val chip: (@Composable ColumnScope.() -> Unit)?)

@Composable
internal fun rememberStayMapContent(detail: StayDetail, viewModel: TrackListViewModel): StayMapContent {
    val resolved = detail.resolved
    val touching by rememberTouchingTracks(viewModel, resolved.stay.afterTrackId, resolved.afterId)
    val field = remember(detail.nearby, resolved.place) { stayMapPlaces(detail) }
    val summaries by viewModel.places.collectAsStateWithLifecycle()
    val placeKey = resolved.place?.key
    // An unnamed spot starts with its endpoints shown, since the page offers to name or hide it.
    var showEndpoints by remember(resolved.stay.afterTrackId) { mutableStateOf(detail is StayDetail.Unnamed) }
    val placeId = resolved.place?.place?.id
    // Waited for, so a stated end is never drawn as a dot and then redrawn as a ring.
    val stated by produceState<PlaceClusterer.Stated?>(null, showEndpoints, placeId) {
        value = when {
            !showEndpoints -> null
            placeId == null -> PlaceClusterer.Stated.None
            else -> viewModel.statedEnds(placeId, elsewhere = emptyList())
        }
    }
    val (statedEndpoints, endpoints) = remember(stated, placeKey, summaries) {
        stated?.partitionHere(summaries?.firstOrNull { it.key == placeKey }?.endpoints.orEmpty())
            ?: (emptyList<EndpointFix>() to emptyList())
    }
    val overlay = remember(resolved.arrival, resolved.departure, field, touching, endpoints, statedEndpoints) {
        StayOverlay(
            arrival = resolved.arrival,
            departure = resolved.departure,
            highlighted = field.places.firstOrNull { it.key == field.highlightKey },
            touching = StayTouching(
                touching,
                stayFade(resolved.ends, resolved.middle, stayFramedPlaces(field.places, field.highlightKey)),
            ),
            endpoints = endpoints,
            statedEndpoints = statedEndpoints,
        )
    }
    val chip: (@Composable ColumnScope.() -> Unit)? = placeKey?.let {
        {
            MapFilterChip(selected = showEndpoints, label = stringResource(R.string.stay_filter_endpoints)) {
                showEndpoints = !showEndpoints
            }
        }
    }
    return StayMapContent(field, overlay, chip)
}

internal class StayMapPlaces(val places: List<OverviewPlace>, val highlightKey: String?)

internal fun stayMapPlaces(detail: StayDetail): StayMapPlaces {
    val rows = detail.nearby.map { (place) ->
        OverviewPlace(
            marker = PlaceMarker(place.pin, place),
            key = PlaceResolver.keyOf(place.id),
            visits = 0,
            dot = UnnamedDot.of(place, brief = false),
            radiusM = place.radiusM,
        )
    }
    val organic = detail.resolved.place?.takeIf { it.place == null }?.let { cluster ->
        OverviewPlace(
            marker = PlaceMarker(cluster.pin),
            key = cluster.key,
            visits = 0,
            radiusM = cluster.radiusM,
        )
    }
    val current = detail.nearby.firstOrNull { it.current }?.let { PlaceResolver.keyOf(it.place.id) }
    return StayMapPlaces(rows + listOfNotNull(organic), highlightKey = organic?.key ?: current)
}

@Composable
internal fun NearbyPlaceRows(nearby: List<NearbyPlaces.Nearby>, onPick: (Place) -> Unit) {
    val choices = nearby.map { (place, distanceM, current) ->
        PlaceChoice(place, AnnotatedString(fineDistanceText(distanceM)), current)
    }
    PlaceChoiceRows(choices, onPick)
}
