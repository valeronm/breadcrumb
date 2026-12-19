package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
import io.github.valeronm.breadcrumb.domain.recording.stalled
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.format.cardState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What the Map tab's card over its map shows of the recorder. */
internal sealed interface MapRecorder {
    /** Why recording will not work, which opens the card without a tap. */
    sealed interface Block : MapRecorder

    /** Recording is off, with the switch that turns it on. */
    data object Off : Block

    /** Recording is on and owes setup, with the steps that ask for it. */
    data object Setup : Block

    /** Recording is on and set up, and its detection has gone deaf while idle. */
    data object Stalled : Block

    /** What a recorder that works is doing, with the [activity] of the trip it records and of nothing else. */
    data class Status(val state: RecordCardState, val activity: ActivityType? = null) : MapRecorder
}

/** A stalled detection still allows a start by hand. */
internal val MapRecorder.canStart: Boolean
    get() = this == MapRecorder.Stalled || (this is MapRecorder.Status && state == RecordCardState.WAITING_FOR_MOVEMENT)

/**
 * Whether the recorder's card is open: [tapped] open by hand, or showing a block the reader has not [dismissed].
 * Kept with the tab's state, so a dismissal lasts until the app is opened anew.
 * Each function takes the recorder's block as it stands, null while recording works.
 */
internal data class CardOpening(val tapped: Boolean = false, val dismissed: MapRecorder.Block? = null) {
    fun open(block: MapRecorder.Block?): Boolean = tapped || (block != null && block != dismissed)

    /** A tap on the card's icon. Closing a card that shows a block dismisses that block. */
    fun toggled(block: MapRecorder.Block?): CardOpening = if (open(block)) CardOpening(tapped = false, dismissed = block) else copy(tapped = true)

    /** A card opened by a tap is gone again before a refit would settle. */
    val countsAsCover: Boolean get() = !tapped

    /** A tap outside the card, which closes only what a tap opened. */
    fun tappedOutside(): CardOpening = copy(tapped = false)

    /** Leaving the dismissed block clears the dismissal and any tap that reopened the card for it. */
    fun at(block: MapRecorder.Block?): CardOpening = if (dismissed != null && dismissed != block) CardOpening() else this
}

/**
 * Read off the Record [card], so the two surfaces agree on what the recorder is doing. They differ in one order: the
 * Record card puts owed setup above off, and here off comes first, since turning recording on runs the setup asks.
 */
internal fun mapRecorder(card: RecordCardState, autoOn: Boolean, deaf: Boolean, activity: ActivityType?): MapRecorder = when {
    !autoOn -> MapRecorder.Off

    card == RecordCardState.SETUP -> MapRecorder.Setup

    card.stalled(deaf) -> MapRecorder.Stalled

    // Named only where the card names it, so a reading during any other state leaves the card as it is.
    else -> MapRecorder.Status(card, activity.takeIf { card == RecordCardState.LIVE_MAP })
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
    mapRecorder(cardState(autoOn, setupComplete), autoOn, deaf, activity)
