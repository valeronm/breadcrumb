package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.data.TrackPoints
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.OpenTrackFixes

/** The trip being recorded, as a sheet reads a finished one; its summary has no `endedAt`. */
internal class LiveTrack(val summary: TrackSummary, val points: TrackPoints)

/** Where [trip]'s stats run to: its end, or a recording's last fix read so far. */
internal fun statsEnd(trip: Trip, loads: Map<Long, TrackPoints>?): Long? =
    trip.endedAt ?: loads?.get(trip.parts.last().id)?.good?.lastOrNull()?.timestamp

/**
 * [open] at the recorder's [distanceMeters], since recorded fixes never write the track's row while it is open. The
 * altitudes [shown] works out are kept from [held] where [fixes] read on from it, as working all of them out again
 * costs O(track length).
 */
internal fun liveTrackOn(
    held: LiveTrack?,
    open: TrackingStatus.OpenTrack,
    distanceMeters: Double,
    fixes: OpenTrackFixes?,
    shown: (List<TrackPoint>) -> List<Double?>,
): LiveTrack {
    val good = fixes?.takeIf { it.trackId == open.id }?.good.orEmpty()
    val kept = held?.points?.takeIf { held.summary.id == open.id && readsOn(it.good, good) }
    val altitudes = when {
        kept == null -> shown(good)
        kept.good === good -> kept.shownAltitudes
        else -> kept.shownAltitudes + shown(good.subList(kept.good.size, good.size))
    }
    val summary = TrackSummary(
        id = open.id,
        activityType = open.label.name,
        startedAt = open.startedAt,
        endedAt = null,
        distanceMeters = distanceMeters,
        pointCount = good.size,
        ignoredCount = 0,
        source = TrackOrigin.RECORDED.code,
        startPlaceId = null,
        endPlaceId = null,
        hidesStayBefore = false,
        hidesStayAfter = false,
    )
    return LiveTrack(summary, TrackPoints(all = good, good = good, noisy = emptyList(), edgeStay = emptyList(), shownAltitudes = altitudes))
}

/** Whether [good] holds [held] and goes on from it, as a recording read on from its last row does. */
private fun readsOn(held: List<TrackPoint>, good: List<TrackPoint>): Boolean =
    held.isNotEmpty() && good.size >= held.size && good[held.lastIndex] === held.last()

/**
 * Whether a sheet's trip is still there. A recording that stops leaves the recorder's state before its finished row
 * reaches the tracks, or is discarded on the way: the sheet holds it as present until the tracks are read again.
 */
internal class StoppedRecording {
    private var live = false
    private var readAtStop: List<TrackSummary>? = null

    fun present(resolved: Boolean, live: Boolean, tracks: List<TrackSummary>): Boolean {
        if (this.live && !live) readAtStop = tracks
        if (live || resolved) readAtStop = null
        this.live = live
        return resolved || readAtStop === tracks
    }
}
