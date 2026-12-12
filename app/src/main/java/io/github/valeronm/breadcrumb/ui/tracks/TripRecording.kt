package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.DistanceFn
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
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
