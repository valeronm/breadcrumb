package io.github.valeronm.breadcrumb.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.valeronm.breadcrumb.domain.recording.LiveFigures
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
import io.github.valeronm.breadcrumb.domain.recording.RecorderText
import io.github.valeronm.breadcrumb.domain.recording.cardStateWithSetup
import io.github.valeronm.breadcrumb.domain.recording.recordCardState
import io.github.valeronm.breadcrumb.domain.recording.recorderText
import io.github.valeronm.breadcrumb.location.TrackingStatus
import kotlin.time.Duration.Companion.milliseconds

/** The Record card's state for this recorder status, with what setup still owes laid over it. */
internal fun TrackingStatus.State.cardState(autoOn: Boolean, setupComplete: Boolean): RecordCardState = cardStateWithSetup(
    recordCardState(
        // The stored flag, not armed-and-complete: a track already running when a requirement was
        // revoked is still running, and this is the decision about what to draw of it.
        armed = autoOn,
        tracking = tracking,
        recording = recording,
        gpsSuspended = gpsSuspended,
        points = points,
        hasOpenTrack = openTrack != null,
    ),
    setupComplete,
)

/** The recorder's [state] in words for a live surface, quoting the moving figures [status] carries. */
@Composable
internal fun liveRecorderText(state: RecordCardState, status: TrackingStatus.State): RecorderText {
    // Only the idle state's figure, the quiet time since the last reading, moves, and in whole minutes.
    val nowMs = tickingNowMs(10_000.milliseconds, enabled = state == RecordCardState.WAITING_FOR_MOVEMENT)
    val context = LocalContext.current
    val words = remember(context) { recorderWords(context) }
    return words.recorderText(
        state = state,
        activity = status.activity,
        deaf = status.deaf,
        live = LiveFigures(
            nowMs = nowMs,
            lastReadingAtMs = status.lastReadingAtMillis,
            rejectedAccuracyM = status.lastFixAccuracyM?.takeIf { status.lastFixRejectedByAccuracy },
            gpsSuspendedSinceMs = status.gpsSuspendedSinceMillis,
        ),
    )
}
