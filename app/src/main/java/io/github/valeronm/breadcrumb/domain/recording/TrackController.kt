package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.domain.ActivityType

/**
 * Owns the track lifecycle: turns trusted activity changes (from [ActivityGate]) into
 * track-lifecycle actions, holding the current [Phase]. A stop **closes** the track — the row
 * reaches the timeline with its stats and its stays derived, and the recorder reads as idle — so
 * nothing here is held open waiting to be continued. A stretch that has not yet found its first good
 * fix has no track, and a stop just ends it. Whether the next stretch of movement belongs to
 * that track is asked of the stored history when it arrives ([StitchRule]), which is why this has no
 * window, no deadline and no clock in it at all.
 *
 * What is left is the **motion family** — walking ⇄ running stays one track, walking → driving
 * splits — and the naming of a track with no label yet ([RecordingAction.Relabel]), unless the
 * ground proved that stretch something the name cannot be.
 * Pure and Android-free; the ingest performs the returned [RecordingAction] and moves the
 * phase through [onReady] / [onRecording] / [onClosed] as a stretch starts, its track opens and it
 * ends — the same calls the paths that never ask [onActivity] (a departure, an arrival, a disarm)
 * move it by.
 */
class TrackController {

    sealed interface Phase {
        data object Idle : Phase

        /** A stretch of movement, with GPS asked for on its behalf. */
        sealed interface UnderWay : Phase {
            val activity: ActivityType
            val gps: Gps
        }

        /** No track yet: one opens at the first good fix. */
        data class Ready(override val activity: ActivityType, override val gps: Gps) : UnderWay

        data class Recording(override val activity: ActivityType, override val gps: Gps) : UnderWay
    }

    var phase: Phase = Phase.Idle
        private set

    /** What GPS is doing for the stretch under way; null while idle. */
    val gps: Gps? get() = (phase as? Phase.UnderWay)?.gps

    /** The activity the stretch under way is recorded as; null while idle. */
    val activity: ActivityType? get() = (phase as? Phase.UnderWay)?.activity

    /**
     * A trusted activity change. [contradicted] is the ground's verdict on an unlabelled track: true
     * when it proved the stretch so far something [activity] cannot be, and long enough to keep.
     */
    fun onActivity(activity: ActivityType, contradicted: Boolean = false): RecordingAction =
        if (!activity.recording) onStop() else onMoving(activity, contradicted)

    private fun onStop(): RecordingAction = when (phase) {
        Phase.Idle -> RecordingAction.Noop
        is Phase.UnderWay -> RecordingAction.Close
    }

    private fun onMoving(activity: ActivityType, contradicted: Boolean): RecordingAction = when (val p = phase) {
        is Phase.Recording -> when {
            p.activity.sharesTrackWith(activity) -> RecordingAction.ContinueSameTrack(activity)
            p.activity == ActivityType.UNKNOWN && !contradicted -> RecordingAction.Relabel(activity)
            else -> RecordingAction.StartNew(activity)
        }

        is Phase.Ready -> RecordingAction.Await(activity)

        Phase.Idle -> RecordingAction.StartNew(activity)
    }

    /** Waiting for a first good fix as [activity], with GPS as it was. */
    fun onReady(activity: ActivityType) {
        phase = Phase.Ready(activity, gps ?: Gps.Requested)
    }

    /**
     * A track opened at its first good fix, or the open one carrying on as [activity], with GPS as it
     * was; nothing while idle, where no stretch has asked for GPS.
     */
    fun onRecording(activity: ActivityType) {
        phase = when (val p = phase) {
            Phase.Idle -> return
            is Phase.UnderWay -> Phase.Recording(activity, p.gps)
        }
    }

    /** Moves GPS on by [transform]; nothing while idle. */
    fun updateGps(transform: (Gps) -> Gps) {
        phase = when (val p = phase) {
            Phase.Idle -> return
            is Phase.Ready -> p.copy(gps = transform(p.gps))
            is Phase.Recording -> p.copy(gps = transform(p.gps))
        }
    }

    fun onClosed() {
        phase = Phase.Idle
    }
}

/** What the service should do for a trusted activity change. Names mirror its side-effect methods. */
sealed interface RecordingAction {
    data object Noop : RecordingAction

    /** End the stretch under way, closing its track if one has opened. */
    data object Close : RecordingAction

    /** Close whatever is open and wait for a first good fix to open a track for [activity]. */
    data class StartNew(val activity: ActivityType) : RecordingAction

    /** No track is open yet: wait for its first good fix as [activity] instead. */
    data class Await(val activity: ActivityType) : RecordingAction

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
