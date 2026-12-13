package io.github.valeronm.breadcrumb.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.atlas.ListedCity
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceOverlap
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.travel.TravelNaming
import io.github.valeronm.breadcrumb.ui.insights.JourneyDetailScreen
import io.github.valeronm.breadcrumb.ui.map.MapShade
import io.github.valeronm.breadcrumb.ui.map.PlaceMarker
import io.github.valeronm.breadcrumb.ui.map.rememberNeighborhood
import io.github.valeronm.breadcrumb.ui.maptab.placeLeftBy
import io.github.valeronm.breadcrumb.ui.maptab.tripPages
import io.github.valeronm.breadcrumb.ui.places.MergePlacesScreen
import io.github.valeronm.breadcrumb.ui.places.PlaceDetailScreen
import io.github.valeronm.breadcrumb.ui.places.PlaceEditScreen
import io.github.valeronm.breadcrumb.ui.settings.AboutSettingsScreen
import io.github.valeronm.breadcrumb.ui.settings.DataSettingsScreen
import io.github.valeronm.breadcrumb.ui.settings.DisplaySettingsScreen
import io.github.valeronm.breadcrumb.ui.settings.LogsScreen
import io.github.valeronm.breadcrumb.ui.settings.NotificationsSettingsScreen
import io.github.valeronm.breadcrumb.ui.settings.Privacy
import io.github.valeronm.breadcrumb.ui.settings.PrivacySettingsScreen
import io.github.valeronm.breadcrumb.ui.settings.RecordingSettingsScreen
import io.github.valeronm.breadcrumb.ui.settings.SettingsPage
import io.github.valeronm.breadcrumb.ui.settings.TripsSettingsScreen
import io.github.valeronm.breadcrumb.ui.timeline.StayClaim
import io.github.valeronm.breadcrumb.ui.timeline.TimelineJump
import io.github.valeronm.breadcrumb.ui.timeline.rememberItemsByDay
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.ui.timeline.withRecording
import io.github.valeronm.breadcrumb.ui.tracks.DeletedStrip
import io.github.valeronm.breadcrumb.ui.tracks.DiscardFilter
import io.github.valeronm.breadcrumb.ui.tracks.DiscardedTracksScreen
import io.github.valeronm.breadcrumb.ui.tracks.TrackDetailScreen
import io.github.valeronm.breadcrumb.ui.tracks.TripDraft
import io.github.valeronm.breadcrumb.ui.tracks.deletedPages
import io.github.valeronm.breadcrumb.ui.tracks.rememberTripWrites
import io.github.valeronm.breadcrumb.util.UnitChoice
import org.maplibre.android.camera.CameraPosition
import java.time.LocalDate

internal sealed interface Destination {
    data class TripPage(val id: Long, val wholeTrip: Boolean = false) : Destination
    data object SettingsHub : Destination
    data class SettingsSection(val page: SettingsPage) : Destination
    data class DeletedTrackPage(val trackId: Long, val filter: DiscardFilter) : Destination
    data object MissingRecordingsPage : Destination
    data class GapPage(val afterTrackId: Long, val atDeparture: Boolean = true) : Destination
    data class StayPage(val afterTrackId: Long) : Destination

    /** Derived journeys have no stable id other than their first night's sample instant. */
    data class JourneyPage(val firstNightAt: Long) : Destination
    data class CityPage(val city: ListedCity) : Destination

    /** [categoryHint] is what the online result the place was just named from suggests it is. */
    data class PlacePage(
        override val key: String,
        val seed: PlaceResolver.PlaceSummary? = null,
        val categoryHint: PlaceCategory? = null,
    ) : PlaceShown

    /** [placeEntry] is the [PlacePage] entry to re-key on create, or null when naming a spot without one beneath. */
    data class PlaceEditor(
        override val key: String,
        val seed: PlaceResolver.PlaceSummary,
        val placeEntry: Long?,
        val stayClaim: StayClaim? = null,
    ) : PlaceShown
    data class PlaceMerge(override val key: String, val seed: PlaceResolver.PlaceSummary, val placeEntry: Long) : PlaceShown

    data class NewPlaceMap(val start: CameraPosition?, val stayClaim: StayClaim? = null) : Destination
    data class TripForm(val draft: TripDraft) : Destination
}

internal sealed interface PlaceShown : Destination {
    val key: String
}

private fun PlaceShown.withKey(key: String): PlaceShown = when (this) {
    is Destination.PlacePage -> copy(key = key)
    is Destination.PlaceEditor -> copy(key = key)
    is Destination.PlaceMerge -> copy(key = key)
}

internal fun Destination.rekeyed(key: String): Destination = (this as? PlaceShown)?.withKey(key) ?: this

@Composable
internal fun DeletedTrackDetailPage(
    page: Destination.DeletedTrackPage,
    viewModel: TrackListViewModel,
    onBack: () -> Unit,
) {
    // Keeps the discarded-tracks aggregate query active only while this page is open.
    val discardedTracks by viewModel.discardedTracks.collectAsStateWithLifecycle()
    val tracks = remember(discardedTracks) { discardedTracks.map { it.track } }
    val zone = timelineZone()
    val pages = remember(discardedTracks, page.filter, zone) { deletedPages(discardedTracks, page.filter, zone) }
    val rows = remember(discardedTracks) { discardedTracks.associateBy { it.track.id } }
    val nowMs = remember { System.currentTimeMillis() }
    TrackDetailScreen(
        tracks = tracks,
        pages = pages,
        openedId = page.trackId,
        openWhole = false,
        viewModel = viewModel,
        onBack = onBack,
        // Its one page has no day to hand on.
        leaving = false,
        onLeaveDay = {},
        placeLeft = { null },
        // Discarded tracks must be restored before they can be split or edited.
        onSplit = null,
        onDelete = null,
        onEditTrip = null,
        onShowOnTimeline = null,
        joinsTrips = false,
        turnsFromGone = true,
        underHeader = { id ->
            rows[id]?.let { row ->
                DeletedStrip(
                    row,
                    nowMs,
                    onRestore = { viewModel.importExport.restoreDeleted(listOf(id)) },
                    // Below it, the sheet's gap and the stats card's margin keep cards 16dp apart.
                    Modifier.padding(horizontal = 16.dp).padding(top = 8.dp),
                )
            }
        },
    )
}

@Composable
internal fun TripDetailPage(
    page: Destination.TripPage,
    viewModel: TrackListViewModel,
    undo: UndoSnackbar,
    closes: () -> Boolean,
    leaving: Boolean,
    onLeaveDay: (LocalDate) -> Unit,
    onEditTrip: (TripDraft) -> Unit,
    onShowOnTimeline: (TimelineJump) -> Unit,
) {
    val writes = rememberTripWrites(viewModel, undo, closes)

    // The sheets read track summaries: the resolved timeline also re-emits for derivation changes that leave
    // track rows unchanged.
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val timeline by viewModel.timeline.collectAsStateWithLifecycle()
    // The timeline's rows hold no recording: each screen adds its row, which pages the trip being recorded.
    val recording by viewModel.recordingRow.collectAsStateWithLifecycle()
    val itemsByDay = rememberItemsByDay(remember(timeline, recording) { withRecording(timeline.orEmpty(), recording) })
    val pages = remember(itemsByDay) { tripPages(itemsByDay) }
    TrackDetailScreen(
        tracks = tracks,
        pages = pages,
        openedId = page.id,
        openWhole = page.wholeTrip,
        viewModel = viewModel,
        onBack = { closes() },
        leaving = leaving,
        onLeaveDay = onLeaveDay,
        placeLeft = remember(itemsByDay) { { id -> itemsByDay.values.firstNotNullOfOrNull { placeLeftBy(id, it) }?.place } },
        onSplit = writes.onSplit,
        onDelete = writes.onDelete,
        // The form stacks on this screen, which stays open underneath.
        onEditTrip = onEditTrip,
        onShowOnTimeline = { trip -> onShowOnTimeline(TimelineJump.TripRow(trip)) },
        joinsTrips = true,
        turnsFromGone = false,
        underHeader = null,
    )
}

@Composable
internal fun rememberVanished(subject: Any?, present: Boolean): Boolean {
    val seen = remember(subject) { mutableStateOf(false) }
    SideEffect(subject, present) { if (present) seen.value = true }
    return seen.value && !present
}

@Composable
private fun rememberFollowedPlace(
    summaries: List<PlaceResolver.PlaceSummary>?,
    pending: TrackListViewModel.PendingPlace?,
    key: String,
    seed: PlaceResolver.PlaceSummary?,
    onRekey: (String) -> Unit,
): PlaceResolver.PlaceSummary? {
    var snapshot by remember { mutableStateOf(seed) }
    val summary = rememberPlaceSummary(summaries, key, snapshot, pending)
    SideEffect(summary) {
        // PlaceResolver.reacquire returns snapshot unchanged on a miss, which would re-key a newly
        // created place back to its old cluster.
        if (summary != null && summary !== snapshot) {
            snapshot = summary
            if (summary.key != key) onRekey(summary.key)
        }
    }
    return summary
}

@Composable
internal fun PlaceDetailPage(
    page: Destination.PlacePage,
    viewModel: TrackListViewModel,
    onRekey: (String) -> Unit,
    onBack: () -> Unit,
    onOpenVisit: (StayDeriver.Stay) -> Unit,
    onOpenGap: (PlaceResolver.PlaceGap) -> Unit,
    onOpenPlace: (String) -> Unit,
    onAdjustArea: (PlaceResolver.PlaceSummary) -> Unit,
    onRemove: (Place) -> Unit,
    onOpenMerge: (PlaceResolver.PlaceSummary) -> Unit,
) {
    // Computes `places` summaries only while this page is open.
    val placeSummaries by viewModel.places.collectAsStateWithLifecycle()
    val pending by viewModel.pendingPlaceRow.collectAsStateWithLifecycle()
    val summary = rememberFollowedPlace(placeSummaries, pending, page.key, page.seed, onRekey)
    // `storedPlaces` starts empty, and a created row reaches it after the page already shows it.
    val storedPlaces by viewModel.storedPlaces.collectAsStateWithLifecycle()
    val placeId = summary?.place?.id
    val stored = remember(storedPlaces, placeId) { storedPlaces.any { it.id == placeId } }
    val removed = rememberVanished(placeId, stored)
    if (removed) LaunchedEffect(Unit) { onBack() }
    summary?.let { detail ->
        val canMerge = remember(detail.place, placeSummaries) {
            val row = detail.place ?: return@remember false
            PlaceOverlap.candidatesFor(row, placeSummaries.orEmpty().mapNotNull { it.place }, AndroidDistance)
                .isNotEmpty()
        }
        PlaceDetailScreen(
            summary = detail,
            viewModel = viewModel,
            onBack = onBack,
            onOpenVisit = onOpenVisit,
            onOpenGap = onOpenGap,
            onOpenPlace = onOpenPlace,
            onAdjustArea = { onAdjustArea(detail) },
            onRemove = onRemove,
            canMerge = canMerge,
            onOpenMerge = { onOpenMerge(detail) },
            categoryHint = page.categoryHint,
        )
    }
}

@Composable
internal fun JourneyDetailPage(
    firstNightAt: Long,
    viewModel: TrackListViewModel,
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenPlace: (String) -> Unit,
) {
    // Derives `travels` only while this page is open.
    val travels by viewModel.travels.collectAsStateWithLifecycle()
    // Holds the last resolved summary while the derivation re-runs or shifts the journey's
    // firstNightAt.
    var snapshot by remember { mutableStateOf<TravelNaming.Summary?>(null) }
    val resolved = travels?.firstOrNull { it.travel.firstNightAt == firstNightAt }
    if (resolved != null) SideEffect(resolved) { snapshot = resolved }
    (resolved ?: snapshot)?.let { detail ->
        JourneyDetailScreen(
            summary = detail,
            viewModel = viewModel,
            onBack = onBack,
            onOpenDay = onOpenDay,
            onOpenPlace = onOpenPlace,
        )
    }
}

@Composable
internal fun PlaceEditPage(
    page: Destination.PlaceEditor,
    viewModel: TrackListViewModel,
    snackbarHostState: SnackbarHostState,
    onRekey: (String) -> Unit,
    onClose: () -> Unit,
    onSaved: (categoryHint: PlaceCategory?) -> ((createdId: Long) -> Unit)?,
    onRemove: (Place) -> Unit,
) {
    val placeSummaries by viewModel.places.collectAsStateWithLifecycle()
    val pending by viewModel.pendingPlaceRow.collectAsStateWithLifecycle()
    // A named place's key is `place:<id>` and nothing can move it, but a cluster being named here is
    // keyed by its rounded centroid, which a re-derivation is free to move.
    val summary = rememberFollowedPlace(placeSummaries, pending, page.key, page.seed, onRekey)
    summary?.let { detail ->
        val neighborhood = rememberNeighborhood(page.key, detail, placeSummaries)
        val neighbors = remember(neighborhood) {
            buildList(neighborhood.candidates.size) {
                for (other in neighborhood.nearby) {
                    for (endpoint in other.endpoints) add(PlaceMarker(endpoint.at))
                    other.place?.let { add(PlaceMarker(other.anchor, it)) }
                }
            }
        }
        PlaceEditScreen(
            summary = detail,
            neighbors = neighbors,
            candidates = neighborhood.candidates,
            rivals = neighborhood.rivals,
            viewModel = viewModel,
            snackbarHostState = snackbarHostState,
            onClose = onClose,
            onSaved = onSaved,
            stayClaim = page.stayClaim,
            onRemove = onRemove,
        )
    }
}

@Composable
internal fun PlaceMergePage(
    page: Destination.PlaceMerge,
    leaving: Boolean,
    viewModel: TrackListViewModel,
    onRekey: (String) -> Unit,
    onBack: () -> Unit,
    onMerge: (Place, List<Place>) -> Unit,
) {
    val liveSummaries by viewModel.places.collectAsStateWithLifecycle()
    val livePending by viewModel.pendingPlaceRow.collectAsStateWithLifecycle()
    // A merge removes the absorbed rows, the opened one among them, while this page is still
    // animating out.
    val held = remember { HeldMergeSources() }
    if (!leaving || held.summaries == null) {
        held.summaries = liveSummaries
        held.pending = livePending
    }
    val placeSummaries = held.summaries
    val pending = held.pending
    val opened = rememberFollowedPlace(placeSummaries, pending, page.key, page.seed, onRekey)?.place ?: return
    val placed = remember(placeSummaries) {
        placeSummaries.orEmpty().mapNotNull { s -> s.place?.let { it to s } }
    }
    val rows = remember(placed) { placed.map { it.first } }
    // Fixed on open: choosing a keeper changes only the roles.
    val memberIds = remember(page.key, placeSummaries != null) {
        listOf(opened.id) + PlaceOverlap.candidatesFor(opened, rows, AndroidDistance).map { it.id }
    }
    val members = remember(placed, memberIds) {
        val byId = placed.filter { it.first.id in memberIds }.associate { it.first.id to it.second }
        memberIds.mapNotNull { byId[it] }
    }
    MergePlacesScreen(
        opened = opened,
        members = members,
        onBack = onBack,
        onMerge = onMerge,
    )
}

private class HeldMergeSources {
    var summaries: List<PlaceResolver.PlaceSummary>? = null
    var pending: TrackListViewModel.PendingPlace? = null
}

/** Applies [pending] because [PlaceResolver.reacquire] may return [snapshot], which is not in [summaries]. */
@Composable
private fun rememberPlaceSummary(
    summaries: List<PlaceResolver.PlaceSummary>?,
    key: String?,
    snapshot: PlaceResolver.PlaceSummary?,
    pending: TrackListViewModel.PendingPlace?,
): PlaceResolver.PlaceSummary? =
    remember(summaries, key, snapshot, pending) {
        PlaceResolver.reacquire(summaries.orEmpty(), key, snapshot)?.let { pending?.dress(it) ?: it }
    }

@Composable
internal fun SettingsSectionPage(
    page: SettingsPage,
    viewModel: TrackListViewModel,
    unitChoice: UnitChoice,
    onUnitChoice: (UnitChoice) -> Unit,
    onMapShade: (MapShade) -> Unit,
    onSmoothTracks: (Boolean) -> Unit,
    armed: Boolean,
    onToggleAuto: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenTrack: (Long, DiscardFilter) -> Unit,
) {
    when (page) {
        SettingsPage.Recording -> RecordingSettingsScreen(armed, onToggleAuto, onBack)

        SettingsPage.Notifications -> NotificationsSettingsScreen(onBack)

        SettingsPage.Trips -> TripsSettingsScreen(onBack)

        SettingsPage.Display -> DisplaySettingsScreen(onBack, unitChoice, onUnitChoice, onMapShade, onSmoothTracks)

        SettingsPage.Privacy -> PrivacySettingsScreen(onBack)

        SettingsPage.Data -> DataSettingsScreen(onBack, viewModel)

        SettingsPage.RecentlyDeleted -> DiscardedTracksScreen(
            viewModel = viewModel,
            onBack = onBack,
            onOpenTrack = onOpenTrack,
        )

        SettingsPage.Logs -> LogsScreen(onBack = onBack)

        SettingsPage.About -> AboutSettingsScreen(viewModel::say, onBack)
    }
}
