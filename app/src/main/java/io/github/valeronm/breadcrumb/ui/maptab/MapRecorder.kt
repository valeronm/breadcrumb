package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.domain.recording.FixWait
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
import io.github.valeronm.breadcrumb.domain.recording.fixWait
import io.github.valeronm.breadcrumb.domain.recording.stalled
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.format.cardState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What floats over the Map tab's map about recording: the switch to turn it on, the setup it owes, or a stalled detection. */
internal enum class RecordingOffer { TURN_ON, SETUP, STALLED }

/**
 * The Map tab's whole reading of the recorder: the [offer] over the map, whether today's ongoing stay is [ready] for
 * a new trip, and the first fix a recording without a track still waits for, drawn at today's open end.
 */
internal data class MapRecorder(val offer: RecordingOffer?, val ready: Boolean, val fixWait: FixWait?) {
    /** A stalled detection still allows a start by hand. */
    val canStart: Boolean get() = ready || offer == RecordingOffer.STALLED
}

/**
 * Read off the Record [card], so the two surfaces agree on what the recorder is doing. They differ in one order: the
 * Record card puts owed setup above off, and here off comes first, since turning recording on runs the setup asks.
 */
internal fun mapRecorder(card: RecordCardState, autoOn: Boolean, deaf: Boolean, hasOpenTrack: Boolean): MapRecorder {
    val stalled = card.stalled(deaf)
    val offer = when {
        !autoOn -> RecordingOffer.TURN_ON
        card == RecordCardState.SETUP -> RecordingOffer.SETUP
        stalled -> RecordingOffer.STALLED
        else -> null
    }
    return MapRecorder(offer, ready = card == RecordCardState.WAITING_FOR_MOVEMENT && !stalled, fixWait = card.fixWait.takeIf { !hasOpenTrack })
}

@Composable
internal fun rememberMapRecorder(autoOn: Boolean, setupComplete: Boolean): MapRecorder {
    // Mapped before it is collected: the status changes with every fix, and the tab redraws only when this does.
    val reading = remember(autoOn, setupComplete) {
        TrackingStatus.state.map { it.mapRecorder(autoOn, setupComplete) }.distinctUntilChanged()
    }
    // Only the first composition's initial value is used; the collector keeps its state across new flows.
    val shown by reading.collectAsStateWithLifecycle(initialValue = remember { TrackingStatus.state.value.mapRecorder(autoOn, setupComplete) })
    return shown
}

private fun TrackingStatus.State.mapRecorder(autoOn: Boolean, setupComplete: Boolean): MapRecorder =
    mapRecorder(cardState(autoOn, setupComplete), autoOn, deaf, openTrack != null)
