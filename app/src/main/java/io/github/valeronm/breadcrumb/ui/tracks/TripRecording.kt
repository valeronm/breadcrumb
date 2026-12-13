package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.DistanceFn
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
import io.github.valeronm.breadcrumb.domain.recording.recordCardState
import io.github.valeronm.breadcrumb.domain.recording.waitsForFix
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.map.LocationMark
import io.github.valeronm.breadcrumb.ui.map.liveFixOf

/** The recording's head shows on every part of its trip, not only the part being recorded. */
internal fun recordingHead(focus: TripFocus?, fixes: (Long) -> List<TrackPoint>?, distance: DistanceFn): LocationMark.Head? =
    focus?.recordingPart()?.let { fixes(it.id) }?.let { liveFixOf(it, distance) }

/** An earlier part of a recording trip frames that part, not the recording's head. */
internal fun showsRecording(focus: TripFocus?): Boolean {
    val recording = focus?.recordingPart() ?: return false
    return focus !is TripFocus.Part || focus.part.id == recording.id
}

private fun TripFocus.recordingPart(): TrackSummary? = trip.parts.firstOrNull { it.endedAt == null }

/** Null once the part being recorded has a line, and for a view whose figures include finished parts. */
internal fun recordingWait(focus: TripFocus?, status: TrackingStatus.State): RecordCardState? {
    val part = (focus as? TripFocus.Part)?.part?.takeIf { it.endedAt == null } ?: return null
    if (status.openTrack?.id != part.id) return null
    val state = recordCardState(
        // An open track is the live service's, which records only while armed.
        armed = true,
        tracking = status.tracking,
        recording = status.recording,
        gpsSuspended = status.gpsSuspended,
        points = status.points,
        hasOpenTrack = true,
    )
    return state.takeIf { it.waitsForFix }
}
