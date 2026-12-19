package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.recording.RecordCardState
import io.github.valeronm.breadcrumb.domain.recording.RecorderVocabulary
import io.github.valeronm.breadcrumb.domain.recording.stalledText
import io.github.valeronm.breadcrumb.location.LocationRecordingService
import io.github.valeronm.breadcrumb.ui.format.recorderWords
import io.github.valeronm.breadcrumb.ui.map.MapInset
import io.github.valeronm.breadcrumb.ui.record.SetupState
import io.github.valeronm.breadcrumb.ui.record.SetupStep
import io.github.valeronm.breadcrumb.ui.record.SetupSteps
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

// A top bar is 64 dp tall with 4 dp at its end, so these put the gear's center where the other tabs draw theirs.
private val MapButtonsTop = 8.dp
private val MapSettingsEnd = 4.dp

/** A circle around the icon alone, and a card's corners once it opens and its text wraps. */
private val MapRecorderCardShape = RoundedCornerShape(24.dp)

/**
 * At the map's top start, what the recorder is doing as [mapRecorder] decides it. Closed, it is an icon for the
 * state. [open], it grows from that icon toward the map's end with the state in words and what the reader can do
 * about it: turn recording on, grant the setup it owes, or start a trip by hand. A tap on the icon asks to [onToggle].
 */
@Composable
internal fun MapRecorderCard(
    recorder: MapRecorder,
    open: Boolean,
    setup: SetupState,
    onToggle: () -> Unit,
    onTurnOn: () -> Unit,
    onGrant: (SetupStep) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tone = when {
        open && recorder == MapRecorder.Off -> MaterialTheme.colorScheme.secondaryContainer
        open && recorder == MapRecorder.Stalled -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val color by animateColorAsState(tone, tween(GROW_MS), label = "recorder card")
    // The setup card hangs its steps under a title row of the icon's height, so it only grows down.
    val centered = recorder != MapRecorder.Setup
    // An icon button's touch target, which is the closed card's whole size.
    val iconSlot = LocalMinimumInteractiveComponentSize.current
    Surface(
        modifier
            .padding(start = MapInset, top = MapButtonsTop, end = 8.dp, bottom = 8.dp)
            // A card taller than its icon grows up as far as it grows down, into the padding above it. Its content
            // stays centered in it as it grows, so the icon keeps the place it has while the card is closed.
            .layout { measurable, constraints ->
                val card = measurable.measure(constraints)
                val rise = if (centered) ((card.height - iconSlot.roundToPx()) / 2).coerceIn(0, MapButtonsTop.roundToPx()) else 0
                layout(card.width, card.height - rise) { card.place(0, -rise) }
            }
            .animateContentSize(tween(GROW_MS), alignment = if (centered) Alignment.CenterStart else Alignment.TopStart),
        shape = MapRecorderCardShape,
        color = color,
        shadowElevation = 6.dp,
    ) {
        val title = recorderTitle(recorder)
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RecorderIcon(recorder, title, onToggle)
                // Taking the row's spare width is what stretches the open card to the map's end.
                Unfolding(open, Modifier.weight(1f)) {
                    Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        // The words wrap before a button does: a verb broken over two lines reads as two words.
                        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                            Text(title, style = MaterialTheme.typography.titleMedium)
                            // A stall is not a button: only a restart cures it, which the app cannot do.
                            if (recorder == MapRecorder.Stalled) Text(rememberRecorderWords().stalledText().detailLine(), style = MaterialTheme.typography.bodyMedium)
                        }
                        when {
                            recorder == MapRecorder.Off -> Button(onClick = onTurnOn) { Text(stringResource(R.string.maptab_turn_on), maxLines = 1, softWrap = false) }
                            recorder.canStart -> FilledTonalButton(onClick = onStart) { Text(stringResource(R.string.maptab_record), maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }
            Unfolding(open && recorder == MapRecorder.Setup) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 20.dp),
                ) {
                    SetupSteps(setup, onGrant)
                }
            }
        }
    }
}

private const val GROW_MS = 200
private const val NANOS_PER_MS = 1_000_000L

/**
 * What an open card holds beside its icon. It takes its full size at once, for the card to grow around, and fades
 * in over the second half of that growth. Closing, it fades out before the card shrinks, so the card's edge never
 * crosses its text.
 */
@Composable
private fun Unfolding(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible,
        modifier,
        enter = fadeIn(tween(GROW_MS / 2, delayMillis = GROW_MS / 2)),
        exit = fadeOut(tween(GROW_MS / 2)),
    ) { content() }
}

/** The card's title, which also names its icon for a screen reader: a closed card shows it nowhere else. */
@Composable
private fun recorderTitle(recorder: MapRecorder): String = when (recorder) {
    MapRecorder.Off -> stringResource(R.string.maptab_recording_off)
    MapRecorder.Setup -> stringResource(R.string.setup_title)
    MapRecorder.Stalled -> rememberRecorderWords().stalledText().title
    is MapRecorder.Status -> rememberRecorderWords().statusTitle(recorder.state, recorder.activity, stringResource(R.string.maptab_recorder_ready))
}

@Composable
private fun RecorderIcon(recorder: MapRecorder, name: String, onToggle: () -> Unit) {
    val tint = when (recorder) {
        MapRecorder.Setup, MapRecorder.Stalled -> MaterialTheme.colorScheme.error
        MapRecorder.Off -> MaterialTheme.colorScheme.onSurfaceVariant
        is MapRecorder.Status -> if (recorder.state == RecordCardState.LIVE_MAP) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    }
    IconButton(onToggle) { Icon(recorder.icon, contentDescription = name, modifier = recorder.motion.modifier(tint), tint = tint) }
}

@Composable
private fun rememberRecorderWords(): RecorderVocabulary {
    val context = LocalContext.current
    return remember(context) { recorderWords(context) }
}

/** How a working recorder's icon moves, which a recorder that will not work never does: its tone is the signal. */
private enum class IconMotion {
    STILL,

    /** A ring leaving the icon every few seconds, for a recorder listening for movement. */
    RIPPLE,

    /** A slow fade and return, for a recorder at work on a trip. */
    PULSE,
}

private val MapRecorder.motion: IconMotion
    get() = when (this) {
        is MapRecorder.Block -> IconMotion.STILL

        is MapRecorder.Status -> when (state) {
            RecordCardState.WAITING_FOR_MOVEMENT -> IconMotion.RIPPLE

            RecordCardState.WAITING_FOR_GPS, RecordCardState.LIVE_MAP -> IconMotion.PULSE

            // GPS is switched off, and nothing is under way to show.
            RecordCardState.NO_GPS_SIGNAL -> IconMotion.STILL

            RecordCardState.STARTING, RecordCardState.STATS_ONLY, RecordCardState.SETUP -> IconMotion.STILL
        }
    }

/** Read where it is drawn, so the motion redraws the icon without recomposing it. */
@Composable
private fun IconMotion.modifier(tint: Color): Modifier = when (this) {
    IconMotion.STILL -> Modifier

    IconMotion.RIPPLE -> {
        // A loop in place of an infinite transition, which would ask for a frame all through the rest.
        val phase = remember { Animatable(1f) }
        LaunchedEffect(phase) {
            while (true) {
                phase.snapTo(0f)
                phase.animateTo(1f, tween(RIPPLE_MS, easing = LinearOutSlowInEasing))
                delay(RIPPLE_REST_MS)
            }
        }
        Modifier.drawBehind {
            val at = phase.value
            if (at < 1f) {
                val radius = RippleFrom.toPx() + (RippleTo - RippleFrom).toPx() * at
                drawCircle(tint, radius, alpha = RIPPLE_ALPHA * (1f - at), style = Stroke(RippleStroke.toPx()))
            }
        }
    }

    IconMotion.PULSE -> {
        val alpha by rememberInfiniteTransition(label = "recorder pulse").animateFloat(
            initialValue = 1f,
            targetValue = PULSE_LOW,
            animationSpec = infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "recorder pulse",
        )
        Modifier.graphicsLayer { this.alpha = alpha }
    }
}

private const val RIPPLE_MS = 1500
private const val RIPPLE_REST_MS = 1500L
private const val RIPPLE_ALPHA = 0.6f

private val RippleFrom = 8.dp
private val RippleTo = 18.dp
private val RippleStroke = 1.5.dp

private const val PULSE_MS = 900
private const val PULSE_LOW = 0.35f

private val MapRecorder.icon: ImageVector
    get() = when (this) {
        MapRecorder.Off -> Icons.Filled.Block

        MapRecorder.Setup, MapRecorder.Stalled -> Icons.Filled.Warning

        is MapRecorder.Status -> when (state) {
            RecordCardState.LIVE_MAP -> Icons.Filled.FiberManualRecord
            RecordCardState.WAITING_FOR_GPS -> Icons.Filled.SatelliteAlt
            RecordCardState.NO_GPS_SIGNAL -> Icons.Filled.GpsOff
            RecordCardState.WAITING_FOR_MOVEMENT, RecordCardState.STARTING, RecordCardState.STATS_ONLY, RecordCardState.SETUP -> Icons.Outlined.Circle
        }
    }

/**
 * The card's title for a recorder that works, which carries no detail: how long it has been idle or how wide its
 * last point was changes nothing the reader can do. A recorder whose GPS was switched off waits for movement, as an
 * idle one does.
 */
private fun RecorderVocabulary.statusTitle(state: RecordCardState, activity: ActivityType?, ready: String): String = when (state) {
    RecordCardState.WAITING_FOR_MOVEMENT, RecordCardState.NO_GPS_SIGNAL -> ready

    // The vocabulary words it as a detail, which a title capitalizes.
    RecordCardState.WAITING_FOR_GPS -> positioning(null).replaceFirstChar(Char::uppercase)

    RecordCardState.LIVE_MAP -> recording(activity)

    // STATS_ONLY and SETUP never reach a status: [mapRecorder] reads them as off and as owed setup.
    RecordCardState.STARTING, RecordCardState.STATS_ONLY, RecordCardState.SETUP -> starting()
}

/**
 * What floats over the top of the Map tab's map: the recorder's card with what opens and closes it, and the Settings
 * button. [onCovers] is told how far down they cover the map.
 */
@Composable
internal fun BoxScope.MapTopControls(
    autoOn: Boolean,
    setup: SetupState,
    onTurnOn: () -> Unit,
    onGrant: (SetupStep) -> Unit,
    onOpenSettings: () -> Unit,
    card: MutableState<CardOpening>,
    onCovers: (px: Int) -> Unit,
) {
    val recorder = rememberMapRecorder(autoOn, setup.complete)
    val block = recorder as? MapRecorder.Block
    var opening by card
    LaunchedEffect(block) { opening = opening.at(block) }
    var rowPx by remember { mutableIntStateOf(0) }
    val covers by rememberUpdatedState(onCovers)
    LaunchedEffect(Unit) {
        var told = false
        snapshotFlow { rowPx.takeIf { it > 0 && card.value.countsAsCover } }.filterNotNull().collectLatest { px ->
            // A height on its way to another is not one for the map to follow. The wait outlasts the fade that
            // precedes a closing card's first smaller frame, and runs on the clock the card's motion runs on.
            if (told) {
                val start = withFrameNanos { it }
                do {
                    val now = withFrameNanos { it }
                } while (now - start < GROW_MS * NANOS_PER_MS)
            }
            covers(px)
            told = true
        }
    }
    if (opening.tapped) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    opening = opening.tappedOutside()
                }
            },
        )
    }
    // Laid over the map rather than above it, which would resize it as the card opens and closes.
    Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().onSizeChanged { rowPx = it.height }) {
        Box(Modifier.weight(1f)) {
            MapRecorderCard(
                recorder,
                open = opening.open(block),
                setup,
                onToggle = { opening = opening.toggled(block) },
                onTurnOn,
                onGrant,
                onStart = { LocationRecordingService.instance?.startByHand() },
            )
        }
        MapSettingsButton(onOpenSettings)
    }
}

/** What the other tabs carry in their top bar, which the Map tab gives to its map. */
@Composable
internal fun MapSettingsButton(onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier.padding(top = MapButtonsTop, end = MapSettingsEnd),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
    ) {
        IconButton(onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.action_settings)) }
    }
}
