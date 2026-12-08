package io.github.valeronm.breadcrumb.ui.tracks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.OnlineRouting
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.TripPlaces
import io.github.valeronm.breadcrumb.domain.tracks.EndTime
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.map.MapCenterRequest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Includes foot types alongside carried transport because unrecorded trips happen on foot as well as on flights. */
internal val MANUAL_TRIP_TYPES = listOf(
    ActivityType.FLIGHT,
    ActivityType.TRANSIT,
    ActivityType.FERRY,
    ActivityType.TAXI,
    ActivityType.DRIVING,
    ActivityType.WALKING,
    ActivityType.RUNNING,
    ActivityType.CYCLING,
    ActivityType.UNKNOWN,
)

private const val HOUR_MS = 3_600_000L

private fun noonOf(day: LocalDate?, zone: ZoneId): ZonedDateTime =
    (day ?: LocalDate.now(zone)).atTime(12, 0).atZone(zone)

// Every parameter has a default, and each caller names the few it knows.
@Suppress("LongParameterList")
internal class TripDraft(
    /** The day an end with no time of its own opens its pickers on. */
    val day: LocalDate?,
    val origin: TripDraftEnd? = null,
    val destination: TripDraftEnd? = null,
    val editing: EditedTrip? = null,
    /** Adjacent recorded track ids (before, after) bounding the trip. */
    val tracksAround: Pair<Long?, Long?> = null to null,
    val activity: ActivityType? = null,
    val roadDeparture: RoadDeparture? = null,
)

internal class RoadDeparture(val route: OnlineRouting.Route, val departMs: Long)

/** The manual track a form was opened on: its row is rewritten in place rather than a new one inserted. */
internal class EditedTrip(
    val trackId: Long,
    val path: List<Coordinate>,
)

internal class TripDraftEnd(
    val at: Coordinate?,
    /** User-supplied name only, never a derived one — see [TripEnd.placeName]. */
    val placeName: String?,
    /**
     * Epoch millis rather than a wall clock: the zone isn't resolved until the form opens, and
     * picker minute-rounding would shift a gap bound onto the neighboring track and trigger an
     * overlap rejection.
     */
    val timeMs: Long?,
)

internal class TripEnd(drafted: TripDraftEnd?, coupled: Long? = null) {
    var pin by mutableStateOf(drafted?.at)

    /** Explicit place name for [TripPlaces.plan]; null for hand-placed pins and picked cities so a city centroid never becomes a capture circle. */
    var placeName by mutableStateOf(drafted?.placeName)

    var own by mutableStateOf(drafted?.timeMs?.let { EndTime.Held(it) } ?: EndTime.None)
        private set

    /** Kept separate from [own] so uncoupling restores the user's or drafted time. */
    var coupledMs by mutableStateOf(coupled)

    fun side(atMs: Long?): ManualPath.StaySide? {
        val at = pin ?: return null
        return atMs?.let { ManualPath.StaySide(it, at) }
    }

    fun epochIn(zone: ZoneId): Long? = coupledMs ?: own.epochIn(zone)

    fun dateIn(zone: ZoneId): LocalDate? = coupledMs?.toLocalDate(zone) ?: own.dateIn(zone)

    fun hold(time: EndTime) {
        own = time
        coupledMs = null
    }

    fun pickerStart(zone: ZoneId, fallback: ZonedDateTime): ZonedDateTime =
        epochIn(zone)?.let { Instant.ofEpochMilli(it).atZone(zone) } ?: own.dateIn(zone)?.let(fallback::with) ?: fallback
}

/** Carries the [profile], [from], and [to] it was fetched for so [AddTripState.leg] can reuse it if the user switches away and back. */
internal class RoutedLeg(
    val profile: OnlineRouting.Profile,
    val from: Coordinate,
    val to: Coordinate,
    val shape: List<Coordinate>,
    val durationMs: Long,
) {
    val lengthM: Double by lazy { storedLineM(from, to, shape) }
}

/** Passes `createdAt = 0` because previewing writes no rows. */
internal fun previewTripPlaces(ends: List<TripPlaces.End>, places: List<Place>): TripPlaces.Plan =
    TripPlaces.plan(ends, places, AndroidDistance, createdAt = 0)

/** Measures the stored pin-to-pin line rather than the router's distance between road-snapped endpoints. */
internal fun storedLineM(from: Coordinate, to: Coordinate, shape: List<Coordinate>): Double =
    ManualPath.lengthM(ManualPath.line(from, to, shape), AndroidDistance)

/** An edited trip's path is timed by the row's span, the duration its saved times were coupled by. */
private fun TripDraft.initialRoute(): RoutedLeg? {
    val profile = activity?.let(OnlineRouting.Profile::of) ?: return null
    val from = origin?.at ?: return null
    val to = destination?.at ?: return null
    roadDeparture?.let { return RoutedLeg(profile, from, to, it.route.shape, it.route.durationMs) }
    val edited = editing ?: return null
    if (edited.path.isEmpty()) return null
    val fromMs = origin.timeMs ?: return null
    val toMs = destination.timeMs ?: return null
    return RoutedLeg(profile, from, to, edited.path, toMs - fromMs)
}

internal class TimeEdit(
    val which: ManualPath.End,
    val zone: ZoneId,
    val date: Boolean,
    val start: ZonedDateTime,
    val days: ClosedRange<LocalDate>?,
)

internal class TouchingTrack(
    /** Its trip's parts from this track away from the trip being entered. */
    val lines: List<JourneyLine>,
    val activityType: String,
    val touching: Coordinate,
    val boundMs: Long,
    val placeId: Long?,
    /** Whether the track ends at [touching], coming before what it touches, rather than starting there. */
    val precedes: Boolean,
) {
    val activity: ActivityType? get() = ActivityType.ofName(activityType)
    val side get() = ManualPath.StaySide(boundMs, touching, placeId)
}

private fun nextToPlace(origin: TripEnd, destination: TripEnd): ManualPath.End? = when {
    origin.pin == null -> ManualPath.End.ORIGIN
    destination.pin == null -> ManualPath.End.DESTINATION
    else -> null
}

internal class AddTripState(val draft: TripDraft) {
    val origin = TripEnd(draft.origin, draft.roadDeparture?.departMs)
    val destination = TripEnd(draft.destination)

    // A default beyond the draft's would be a guess the user commits without reading: a missing
    // leg's two ends say nothing about how it was made.
    var activity by mutableStateOf(draft.activity?.takeIf { it in MANUAL_TRIP_TYPES })

    var picking by mutableStateOf(nextToPlace(origin, destination))
    var editing by mutableStateOf<TimeEdit?>(null)
    var choosingType by mutableStateOf(false)
    var centerRequest by mutableStateOf<MapCenterRequest?>(null)
    var frameKey by mutableIntStateOf(0)

    var mapCenter by mutableStateOf<Coordinate?>(null)
    private var routed by mutableStateOf(draft.initialRoute())
    var fetchingRoute by mutableStateOf(false)

    // Tracks whether picking lowered the sheet so canceling restores it only when the user didn't
    // lower it themselves.
    var sheetLowered by mutableStateOf(false)

    val profile: OnlineRouting.Profile?
        get() = activity?.let(OnlineRouting.Profile::of)

    val leg: RoutedLeg?
        get() = routed?.takeIf { it.profile == profile && it.from == origin.pin && it.to == destination.pin }

    val canStopPicking: Boolean
        get() = picking?.let { endOf(it).pin != null } == true

    fun endOf(which: ManualPath.End): TripEnd =
        if (which == ManualPath.End.ORIGIN) origin else destination

    fun keptEnd(): ManualPath.End? = when {
        destination.coupledMs != null -> ManualPath.End.ORIGIN
        origin.coupledMs != null -> ManualPath.End.DESTINATION
        else -> null
    }

    // Single-timed ends are auto-coupled when the route arrives, so manual estimation applies only
    // when both ends have own times.
    fun canEstimate(originZone: ZoneId, destinationZone: ZoneId): Boolean =
        leg != null &&
            keptEnd() == null &&
            origin.own.epochIn(originZone) != null &&
            destination.own.epochIn(destinationZone) != null

    private fun coupleTimes(from: ManualPath.End, durationMs: Long, originZone: ZoneId, destinationZone: ZoneId) {
        val forward = from == ManualPath.End.ORIGIN
        val kept = if (forward) origin else destination
        val other = if (forward) destination else origin
        val at = kept.own.epochIn(if (forward) originZone else destinationZone) ?: return
        kept.coupledMs = null
        other.coupledMs = ManualPath.coupledEnd(at, durationMs, forward)
    }

    fun estimate(end: ManualPath.End, originZone: ZoneId, destinationZone: ZoneId) {
        val durationMs = leg?.durationMs ?: return
        val from = if (end == ManualPath.End.ORIGIN) ManualPath.End.DESTINATION else ManualPath.End.ORIGIN
        coupleTimes(from, durationMs, originZone, destinationZone)
    }

    fun restoreTimes() {
        origin.coupledMs = null
        destination.coupledMs = null
    }

    fun applyRoute(
        leg: RoutedLeg,
        originZone: ZoneId,
        destinationZone: ZoneId,
    ) {
        routed = leg
        frameKey++
        // The end already kept may be the user's choice, which a new road leaves standing.
        val keep = keptEnd() ?: ManualPath.anchor(
            originTimed = origin.own.epochIn(originZone) != null,
            destinationTimed = destination.own.epochIn(destinationZone) != null,
            originNamed = origin.placeName != null,
            destinationNamed = destination.placeName != null,
        )
        keep?.let { coupleTimes(it, leg.durationMs, originZone, destinationZone) }
    }

    fun clearRoute() {
        routed = null
        frameKey++
    }

    fun placePin(at: Coordinate, placeName: String? = null): Boolean {
        val end = endOf(picking ?: return false)
        end.pin = at
        end.placeName = placeName
        picking = nextToPlace(origin, destination)
        return true
    }

    fun takeTouching(track: TouchingTrack, touching: Pair<TouchingTrack?, TouchingTrack?>): Boolean {
        val which = picking ?: return false
        if (track !== (if (which == ManualPath.End.ORIGIN) touching.first else touching.second)) return false
        endOf(which).hold(EndTime.Held(track.boundMs))
        return placePin(track.touching)
    }

    fun centerOn(end: TripEnd) {
        end.pin?.let { centerRequest = MapCenterRequest(it) }
    }

    fun editOrigin(date: Boolean, zone: ZoneId, days: ClosedRange<LocalDate>?) {
        editing = TimeEdit(
            ManualPath.End.ORIGIN,
            zone,
            date,
            origin.pickerStart(zone, noonOf(draft.day, zone)),
            days,
        )
    }

    // Defaults an hour after departure so the arrival picker opens near typical trip durations
    // instead of noon.
    fun editDestination(date: Boolean, zone: ZoneId, departMs: Long?, days: ClosedRange<LocalDate>?) {
        editing = TimeEdit(
            ManualPath.End.DESTINATION,
            zone,
            date,
            destination.pickerStart(
                zone,
                departMs?.let { Instant.ofEpochMilli(it + HOUR_MS).atZone(zone) }
                    ?: noonOf(draft.day, zone),
            ),
            days,
        )
    }

    fun commitTime(edit: TimeEdit, time: EndTime, originZone: ZoneId, destinationZone: ZoneId) {
        endOf(edit.which).hold(time)
        if (time.epochIn(edit.zone) != null) {
            leg?.let { coupleTimes(edit.which, it.durationMs, originZone, destinationZone) }
        }
        editing = null
    }
}
