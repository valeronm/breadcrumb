package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.domain.recording.recorderWait
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.format.cardState
import io.github.valeronm.breadcrumb.ui.timeline.SpineRecorderWait
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Today's open end on the day sheet: what the recorder waits for, until a track opens and its own row takes over. */
@Composable
internal fun RecorderWaitRow(autoOn: Boolean, setupComplete: Boolean, background: Color) {
    // The status changes with every fix while a track is open, when this row draws nothing.
    val waiting = remember { TrackingStatus.state.map(::withoutTrack).distinctUntilChanged() }
    val status by waiting.collectAsStateWithLifecycle(initialValue = withoutTrack(TrackingStatus.state.value))
    val shown = status ?: return
    val wait = recorderWait(shown.cardState(autoOn, setupComplete), hasOpenTrack = shown.openTrack != null) ?: return
    SpineRecorderWait(wait, shown, background)
}

private fun withoutTrack(status: TrackingStatus.State) = status.takeIf { it.openTrack == null }
