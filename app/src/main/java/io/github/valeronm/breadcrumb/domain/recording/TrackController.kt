package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.domain.ActivityType

/**
 * Owns the track lifecycle: turns trusted activity changes (from [ActivityGate]) into
 * track-lifecycle actions, holding the current [Phase]. A stop **closes** the track — the row
 * reaches the timeline with its stats and its stays derived, and the recorder reads as idle — so
 * nothing here is held open waiting to be continued. Whether the next stretch of movement belongs to
 * that track is asked of the stored history when it arrives ([StitchRule]), which is why this has no
 * window, no deadline and no clock in it at all.
 *
 * What is left is the **motion family** — walking ⇄ running stays one track, walking → driving
 * splits — and the naming of a track with no label yet ([RecordingAction.Relabel]), unless the
 * ground proved that stretch something the name cannot be.
 * Pure and Android-free; the ingest performs the returned [RecordingAction] and moves the
 * phase as it opens and closes the track, through [onRecording] / [onClosed] — the same calls the
 * paths that never ask [onActivity] (a departure, an arrival, a disarm) move it by.
 */
class TrackController {

    sealed interface Phase {
        data object Idle : Phase
        data class Recording(val activity: ActivityType, val gps: Gps = Gps.Requested) : Phase
    }

    var phase: Phase = Phase.Idle
        private set

    /** What GPS is doing for the open track; null while nothing is open. */
    val gps: Gps? get() = (phase as? Phase.Recording)?.gps

    /**
     * A trusted activity change. [contradicted] is the ground's verdict on an unlabelled track: true
     * when it proved the stretch so far something [activity] cannot be, and long enough to keep.
     */
    fun onActivity(activity: ActivityType, contradicted: Boolean = false): RecordingAction =
        if (!activity.recording) onStop() else onMoving(activity, contradicted)

    private fun onStop(): RecordingAction = when (phase) {
        is Phase.Recording -> RecordingAction.Close
        else -> RecordingAction.Noop // nothing open to close
    }

    private fun onMoving(activity: ActivityType, contradicted: Boolean): RecordingAction = when (val p = phase) {
        is Phase.Recording -> when {
            p.activity.sharesTrackWith(activity) -> RecordingAction.ContinueSameTrack(activity)
            p.activity == ActivityType.UNKNOWN && !contradicted -> RecordingAction.Relabel(activity)
            else -> RecordingAction.StartNew(activity)
        }

        Phase.Idle -> RecordingAction.StartNew(activity)
    }

    /** A track opened from idle, or the open one carrying on as [activity] with its GPS as it was. */
    fun onRecording(activity: ActivityType) {
        phase = Phase.Recording(activity, gps ?: Gps.Requested)
    }

    /** Moves the open track's GPS on by [transform]; nothing while no track is open. */
    fun updateGps(transform: (Gps) -> Gps) {
        val recording = phase as? Phase.Recording ?: return
        phase = recording.copy(gps = transform(recording.gps))
    }

    fun onClosed() {
        phase = Phase.Idle
    }
}

/** What the service should do for a trusted activity change. Names mirror its side-effect methods. */
sealed interface RecordingAction {
    data object Noop : RecordingAction

    /** Close the open track. */
    data object Close : RecordingAction

    /** Close whatever is open and ask for a track to record [activity] into. */
    data class StartNew(val activity: ActivityType) : RecordingAction

    /**
     * Keep the live track open across a same-family activity switch. The track keeps its original
     * label.
     */
    data class ContinueSameTrack(val activity: ActivityType) : RecordingAction

    /**
     * Keep the live track open and give it [activity] as its label: a departure trigger opened it as
     * [ActivityType.UNKNOWN], knowing the ground moved and nothing of what carried it, and the first
     * reading names it.
     */
    data class Relabel(val activity: ActivityType) : RecordingAction
}
