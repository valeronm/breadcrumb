package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.runtime.saveable.listSaver
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripChains
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.ui.map.GapOverlay
import io.github.valeronm.breadcrumb.ui.map.MapInsets
import io.github.valeronm.breadcrumb.ui.map.OverviewPlace
import io.github.valeronm.breadcrumb.ui.map.StayOverlay
import io.github.valeronm.breadcrumb.ui.map.gapFrame
import io.github.valeronm.breadcrumb.ui.map.stayFrame
import io.github.valeronm.breadcrumb.ui.tracks.TouchingTrack
import java.time.LocalDate

/** The trip opened over the day: the track tapped, and whether as the whole trip it is part of. */
internal data class TripSelection(val trackId: Long, val whole: Boolean) {
    companion object {
        val Saver = listSaver<TripSelection, Any>(save = { listOf(it.trackId, it.whole) }, restore = { TripSelection(it[0] as Long, it[1] as Boolean) })
    }
}

/** A trip opened as the day's row for it opens it, on the [day] that row is filed on. */
internal data class TripPage(val selection: TripSelection, val day: LocalDate)

/** The pages an open trip's sheet turns through, and the one at [index] it shows; [ofParts] where they are one trip's parts. */
internal class TripTurn(val pages: List<TripPage>, val index: Int, val ofParts: Boolean = false) {
    /** Set where the pages are one trip's parts, a list apart from the day's pages and from another trip's parts. */
    val listKey: TripSelection? get() = pages.first().selection.takeIf { ofParts }

    /** The pages a swipe can reach before the sheet turns again, the shown one among them. */
    val near: List<TripPage> get() = pages.subList((index - AHEAD).coerceAtLeast(0), (index + AHEAD + 1).coerceAtMost(pages.size))

    companion object {
        const val AHEAD = 1
    }
}

/**
 * [selection] among [pages], or a part among its trip's parts in [tracks], newest first: a combined trip is one page of
 * its day, and its parts turn among themselves alone, oldest first. A trip no row opens is the one page of its own sheet.
 */
internal fun tripTurn(pages: List<TripPage>, selection: TripSelection, day: LocalDate, tracks: List<TrackSummary>): TripTurn {
    val parts = if (selection.whole) emptyList() else TripChains.containing(tracks, selection.trackId)?.parts?.map { it.id }.orEmpty()
    if (parts.size > 1) {
        return TripTurn(parts.map { TripPage(TripSelection(it, whole = false), day) }, parts.indexOf(selection.trackId), ofParts = true)
    }
    return pages.indexOfFirst { it.selection == selection }.let { at -> if (at >= 0) TripTurn(pages, at) else TripTurn(listOf(TripPage(selection, day)), 0) }
}

/** A trip's page in its day's swipe: the whole trip where it has parts, which then swipe among themselves. */
internal val Trip.dayPage: TripSelection get() = TripSelection(main.id, whole = chained)

/** Oldest first. A day's items are newest first. */
internal fun tripPages(itemsByDay: Map<LocalDate, List<TimelineItem>>): List<TripPage> =
    itemsByDay.entries.sortedBy { it.key }.flatMap { (day, items) ->
        items.asReversed().mapNotNull { item ->
            when (item) {
                is TimelineItem.TrackItem -> item.trip.dayPage
                is TimelineItem.RecordingItem -> TripSelection(item.trackId, whole = false)
                is TimelineItem.StayItem, is TimelineItem.GapItem, is TimelineItem.HeadItem -> null
            }?.let { TripPage(it, day) }
        }
    }

/**
 * The key that lowers a trip sheet: a new one when a part or the whole trip is picked on the sheet, whose peek differs,
 * and the one it had when the sheet turns, which keeps the sheet where it rests.
 */
internal class LowerKeys {
    private var picks = 0

    fun picked() {
        picks++
    }

    /** Null until the open trip's sheet is [known]. */
    fun keyFor(known: Boolean): Int? = picks.takeIf { known }
}

/** An empty result leaves the camera where it is. */
internal fun mapTabFrame(
    lineCorners: List<Coordinate>,
    dayPlaces: List<Coordinate>,
    allPlaces: List<Coordinate>,
    opening: Boolean,
): List<Coordinate> = (lineCorners + dayPlaces).ifEmpty { if (opening) allPlaces else emptyList() }

/**
 * [home] counts the open tab tapped again, each tap framing the day anew even where it is already shown. [emphasized]
 * is what the trip or stay opened over the day keeps, framed in the day's place.
 */
internal data class MapFraming(
    val day: LocalDate? = null,
    val pastOpening: Boolean = false,
    val home: Int = 0,
    val emphasized: DayEmphasis? = null,
) {
    fun framed(next: LocalDate, home: Int, emphasized: DayEmphasis? = null): MapFraming = when {
        next != day -> MapFraming(next, pastOpening = day != null, home = home, emphasized = emphasized)
        home != this.home || emphasized != this.emphasized -> copy(home = home, emphasized = emphasized)
        else -> this
    }
}

/**
 * A trip or stay opened over its day: the tracks in [trackIds] and the places in [placeKeys] draw as they do with
 * nothing opened, and the rest of the day is muted. [framed], if any, is framed in place of what it keeps.
 */
internal data class DayEmphasis(val trackIds: Set<Long>, val placeKeys: Set<String>, val framed: List<Coordinate>? = null)

/**
 * What [focus] emphasizes among the day's rows: the tracks it shows, and the places of the stays beside the trip's row
 * at the ends it shows. A part inside a trip has no stay at the end where the trip goes on.
 */
internal fun tripEmphasis(focus: TripFocus, newestFirst: List<TimelineItem>): DayEmphasis {
    val shown = focus.shownTrip.parts
    val row = rowOf(focus.trip.main.id, newestFirst)

    fun placeBeside(offset: Int) = newestFirst.getOrNull(row + offset)?.stayedPlace?.key
    val left = if (row >= 0 && shown.first().id == focus.trip.parts.first().id) placeBeside(1) else null
    val reached = if (row >= 0 && shown.last().id == focus.trip.parts.last().id) placeBeside(-1) else null
    return DayEmphasis(shown.mapTo(HashSet()) { it.id }, setOfNotNull(left, reached))
}

/**
 * What a stay drawn as [overlay] among its map's [places] emphasizes: those places, framed as its page frames them.
 * Every track of the day is muted, the stay's map drawing the ones that arrive and leave.
 */
internal fun stayEmphasis(overlay: StayOverlay, places: List<OverviewPlace>): DayEmphasis = DayEmphasis(
    emptySet(),
    places.mapTo(HashSet()) { it.key },
    stayFrame(overlay, places),
)

/** What a gap drawn as [overlay] emphasizes: its places, framed as its page frames them. Every track of the day is muted. */
internal fun gapEmphasis(overlay: GapOverlay): DayEmphasis = DayEmphasis(emptySet(), overlay.places.mapTo(HashSet()) { it.key }, gapFrame(overlay))

/** The places drawn with a stay open over the day: the stay's [stayPlaces], and the day's places it has no copy of. */
internal fun stayDayPlaces(dayPlaces: List<OverviewPlace>, stayPlaces: List<OverviewPlace>): List<OverviewPlace> {
    val stayKeys = stayPlaces.mapTo(HashSet()) { it.key }
    return dayPlaces.filter { it.key !in stayKeys } + stayPlaces
}

/** A stay's [touching] trips fade out over their muted lines, so their lines on other days join [muted] unless [mutedLive] holds them. */
internal fun mutedUnderStay(muted: List<JourneyLine>, mutedLive: List<JourneyLine>, touching: List<TouchingTrack>): List<JourneyLine> {
    if (touching.isEmpty()) return muted
    val drawn = muted.mapTo(HashSet()) { it.trackId }.also { ids -> mutedLive.mapTo(ids) { it.trackId } }
    return muted + touching.flatMap { it.lines }.filter { drawn.add(it.trackId) }
}

/** The place the trip [trackId] is part of left, from the stay beside its row among [newestFirst]. */
internal fun placeLeftBy(trackId: Long, newestFirst: List<TimelineItem>): PlaceResolver.ResolvedStay? =
    rowOf(trackId, newestFirst).takeIf { it >= 0 }?.let { newestFirst.getOrNull(it + 1)?.stayedPlace }

/** The place of a row that stays somewhere: a stay, or the place before the history's first trip. */
private val TimelineItem.stayedPlace: PlaceResolver.ResolvedStay?
    get() = when (this) {
        is TimelineItem.StayItem -> place
        is TimelineItem.HeadItem -> place
        is TimelineItem.TrackItem, is TimelineItem.RecordingItem, is TimelineItem.GapItem -> null
    }

private fun rowOf(trackId: Long, newestFirst: List<TimelineItem>): Int = newestFirst.indexOfFirst {
    (it is TimelineItem.TrackItem && it.trip.parts.any { part -> part.id == trackId }) ||
        (it is TimelineItem.RecordingItem && it.trackId == trackId)
}

/**
 * Where the map's credit sits on the tab: at the day sheet's lowered edge, which it keeps while a trip's or stay's
 * taller peek stands in the day's place and covers it.
 */
internal class CreditLine {
    private var dayLowered = 0

    fun insets(actual: MapInsets, opened: Boolean): MapInsets =
        if (opened) actual.copy(lowered = dayLowered) else actual.also { dayLowered = it.lowered }
}

/**
 * A day's recorded lines as its map takes them: [shown] drawn in full, [muted] faded beneath, and [framed] the ones
 * the camera fits.
 */
internal class DayLineSplit(val shown: List<JourneyLine>, val muted: List<JourneyLine>, val framed: List<JourneyLine>)

/**
 * With no [emphasis] the whole day is shown and framed. A trip opened over the day mutes the rest; where its track is
 * [drawnFromFixes], the map's subject line stands in for the day's line for it, which is only framed.
 */
internal fun dayLineSplit(lines: List<JourneyLine>, emphasis: DayEmphasis?, drawnFromFixes: Boolean): DayLineSplit =
    if (emphasis == null) {
        DayLineSplit(lines, emptyList(), lines)
    } else {
        val (own, rest) = lines.partition { it.trackId in emphasis.trackIds }
        DayLineSplit(if (drawnFromFixes) emptyList() else own, rest, own)
    }
