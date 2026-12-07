package io.github.valeronm.breadcrumb.ui.map

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.DistanceFn
import io.github.valeronm.breadcrumb.location.DeviceLocation
import io.github.valeronm.breadcrumb.ui.MapStackLegend
import io.github.valeronm.breadcrumb.ui.SmallSpinner
import io.github.valeronm.breadcrumb.ui.icon
import io.github.valeronm.breadcrumb.ui.mapStackArrangement
import io.github.valeronm.breadcrumb.ui.record.BlockedStepDialog
import io.github.valeronm.breadcrumb.ui.record.SetupStep
import io.github.valeronm.breadcrumb.ui.record.bodyRes
import io.github.valeronm.breadcrumb.ui.touchHalo
import io.github.valeronm.breadcrumb.util.LOCATION_PERMISSIONS
import io.github.valeronm.breadcrumb.util.anyPermanentlyDenied
import io.github.valeronm.breadcrumb.util.openAppSettings
import kotlinx.coroutines.launch
import io.github.valeronm.breadcrumb.data.Settings as AppSettings

/** Bottom-right, clear of the filter chip top-left and the compass top-right. */
@Composable
internal fun BoxScope.MapCorner(
    /** Read here rather than by the caller, so a change recomposes this corner alone. */
    away: State<Boolean>,
    onReset: (() -> Unit)?,
    corner: @Composable () -> Unit,
) {
    Column(
        Modifier.align(Alignment.BottomEnd).padding(MapInset - touchHalo(SmallFabSize)),
        verticalArrangement = mapStackArrangement(SmallFabSize),
        horizontalAlignment = Alignment.End,
    ) {
        if (onReset != null) {
            AnimatedVisibility(away.value, enter = fadeIn(), exit = fadeOut()) {
                CornerFab(onReset) {
                    Icon(Icons.Filled.ZoomOutMap, contentDescription = stringResource(R.string.common_map_reset_view))
                }
            }
        }
        corner()
    }
}

@Composable
internal fun PinAimControls(
    aiming: Boolean,
    /** What the crosshair's button is for on this map, said to a screen reader. */
    aimDescription: String,
    /** What confirming the crosshair does on this map. */
    confirmLabel: String,
    onAim: () -> Unit,
    onCancelAim: () -> Unit,
    onConfirmAim: () -> Unit,
) {
    if (aiming) {
        // Stacked rather than side by side: at the credit's height the corner stays one button wide.
        Column(
            verticalArrangement = mapStackArrangement(SmallFabSize),
            horizontalAlignment = Alignment.End,
        ) {
            // A small FAB's height, touch target and shape, so it matches the one below it.
            ExtendedFloatingActionButton(
                onClick = onConfirmAim,
                modifier = Modifier.minimumInteractiveComponentSize().height(SmallFabSize),
                shape = FloatingActionButtonDefaults.smallShape,
                icon = { Icon(Icons.Filled.Check, contentDescription = null) },
                text = { Text(confirmLabel) },
            )
            CornerFab(onCancelAim) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_cancel))
            }
        }
    } else {
        CornerFab(onAim) { Icon(Icons.Filled.PushPin, contentDescription = aimDescription) }
    }
}

@Composable
internal fun MyLocationControl(location: MyLocationState) {
    if (location.showingSettingsDialog) {
        val context = LocalContext.current
        BlockedStepDialog(
            step = SetupStep.LOCATION,
            bodyRes = R.string.places_location_reason,
            onOpenSettings = {
                location.dismissSettings()
                context.openAppSettings()
            },
            onDismiss = location::dismissSettings,
        )
    }
    CornerFab(
        location::goThere,
        Modifier.semantics { toggleableState = ToggleableState(location.mark != null) },
        active = location.following,
    ) {
        val name = stringResource(R.string.places_my_location)
        when {
            location.locating -> SmallSpinner(label = name)
            location.mark == null -> Icon(Icons.Filled.LocationSearching, contentDescription = name)
            else -> Icon(Icons.Filled.MyLocation, contentDescription = name)
        }
    }
}

@Composable
private fun CornerFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    content: @Composable () -> Unit,
) {
    SmallFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = if (active) MaterialTheme.colorScheme.primary else contentColorFor(MaterialTheme.colorScheme.surface),
        content = content,
    )
}

/** Material's small FAB container, which its library keeps internal. */
private val SmallFabSize = 40.dp

/** How far in from the map's right edge a [MapCorner] control reaches, its inset included. */
internal val CornerControlReach = MapInset + SmallFabSize

/**
 * The cross at the map's middle, where the pin would land. A long press drops a pin under a
 * fingertip, which covers the very spot it aims at; the cross stays visible while the map moves
 * under it, at any zoom. Drawn light over dark so it reads on either basemap.
 */
@Composable
internal fun BoxScope.AimCrosshair() {
    val ink = MaterialTheme.colorScheme.primary
    Canvas(Modifier.align(Alignment.Center).size(44.dp)) {
        val c = size.width / 2
        val gap = 5.dp.toPx()
        for ((color, width) in listOf(Color.White to 5.dp.toPx(), ink to 2.dp.toPx())) {
            drawLine(color, Offset(c, 0f), Offset(c, c - gap), width, StrokeCap.Round)
            drawLine(color, Offset(c, c + gap), Offset(c, size.height), width, StrokeCap.Round)
            drawLine(color, Offset(0f, c), Offset(c - gap, c), width, StrokeCap.Round)
            drawLine(color, Offset(c + gap, c), Offset(size.width, c), width, StrokeCap.Round)
        }
    }
}

@Composable
internal fun ColumnScope.AimHint() {
    MapStackLegend {
        Text(stringResource(R.string.places_pin_aim_hint), style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * The phone's position on a map, known only once the reader asks to see it ([mark]), since a
 * position cached by any provider can be hours old. While a recording is open its fixes are that
 * position, and the map can follow them. Asking is also what requests location when it
 * is not granted: wanting to see where you are is the intention the permission follows from.
 */
internal class MyLocationState(
    private val granted: () -> Boolean,
    /** Whether Android has stopped putting up its location dialog for this app. */
    private val blocked: () -> Boolean,
    private val fetch: suspend () -> Coordinate?,
    private val launch: (suspend () -> Unit) -> Unit,
    private val onUnavailable: () -> Unit,
) {
    var goTo by mutableStateOf<MapCenterRequest?>(null)
        private set

    private var mode by mutableStateOf<Mode>(Mode.Hidden)

    private var live by mutableStateOf<LocationMark?>(null)

    /** Opening the recording's trip waits for its first fix, where it has none yet, and for the refit to the trip's
     *  frame, which is followed back rather than taken as the reader looking elsewhere. */
    private var awaitsFirstFix = false
    private var awaitsOpeningFit = false

    private var followedBand: FollowBand? = null

    /** The position drawn on the map, or null while it is hidden. */
    val mark: LocationMark?
        get() = when (val shown = mode) {
            Mode.Hidden -> null
            is Mode.Fixed -> LocationMark(shown.at, heading = null)
            Mode.Following, Mode.Watching -> live
        }

    val following: Boolean get() = mode == Mode.Following

    var locating by mutableStateOf(false)
        private set

    var showingSettingsDialog by mutableStateOf(false)
        private set

    /** Puts up Android's location dialog, answering through [onAnswered]; a no-op while no
     *  launcher is registered. */
    var ask: () -> Unit = {}

    /** Shows the position, follows a recording, or hides the position, by what is shown now. */
    fun goThere() {
        val fix = live
        when {
            locating -> Unit
            mode == Mode.Following -> stopFollowing(fix)
            fix != null -> follow(fix)
            mode != Mode.Hidden -> mode = Mode.Hidden
            granted() -> locate()
            blocked() -> showingSettingsDialog = true
            else -> ask()
        }
    }

    /** A grant finishes the tap that asked for it. */
    fun onAnswered() {
        if (granted()) locate()
    }

    /** The open recording's newest fix, or null once none is open. */
    fun onLiveFix(fix: LocationMark?) {
        val last = live
        live = fix
        if (awaitsFirstFix && fix != null) {
            awaitsFirstFix = false
            if (mode != Mode.Following) return follow(fix)
        }
        when (mode) {
            Mode.Hidden -> Unit

            is Mode.Fixed -> if (fix != null) mode = Mode.Watching

            Mode.Following, Mode.Watching -> when {
                fix == null -> mode = last?.let { Mode.Fixed(it.at) } ?: Mode.Hidden
                mode == Mode.Following -> goTo = followRequest(fix, glide = true)
            }
        }
    }

    fun followLive() {
        awaitsOpeningFit = true
        val fix = live
        if (fix == null) awaitsFirstFix = true else follow(fix)
    }

    fun leaveLive() {
        stopAwaiting()
        if (mode == Mode.Following) mode = Mode.Watching
    }

    /** A pan, a pinch or a refit to the frame: the reader wants to look somewhere else, except by the refit that
     *  opening the recording's trip sets off. */
    fun onUserMove(byGesture: Boolean) {
        if (byGesture) stopAwaiting()
        if (awaitsOpeningFit) {
            awaitsOpeningFit = false
            val fix = live
            if (mode == Mode.Following && fix != null) goTo = followRequest(fix, glide = true)
            return
        }
        if (mode == Mode.Following) mode = Mode.Watching
    }

    fun dismissSettings() {
        showingSettingsDialog = false
    }

    private fun follow(fix: LocationMark) {
        mode = Mode.Following
        followedBand = null
        goTo = followRequest(fix, glide = false)
    }

    private fun followRequest(fix: LocationMark, glide: Boolean): MapCenterRequest {
        val band = followZoom(fix.speedMps, followedBand).also { followedBand = it }
        return MapCenterRequest(fix.at, fix.heading, glide, band.zoom)
    }

    private fun stopAwaiting() {
        awaitsFirstFix = false
        awaitsOpeningFit = false
    }

    /** Following turns the map to the course, so a tap off returns it north up. */
    private fun stopFollowing(fix: LocationMark?) {
        stopAwaiting()
        mode = Mode.Hidden
        if (fix != null) goTo = MapCenterRequest(fix.at, bearing = 0f)
    }

    private fun locate() {
        locating = true
        launch {
            val here = fetch()
            locating = false
            if (here == null) {
                onUnavailable()
            } else {
                mode = Mode.Fixed(here)
                goTo = MapCenterRequest(here)
            }
        }
    }

    /** What the button has made of the position; the recording's own fixes say where it is. */
    private sealed interface Mode {
        data object Hidden : Mode

        /** A one-shot position, or where a recording ended. */
        data class Fixed(val at: Coordinate) : Mode

        data object Following : Mode

        /** A recording shown without the camera on it. */
        data object Watching : Mode
    }
}

/** The phone's position as drawn, turned to [heading] where a course is known, moving at [speedMps] where known. */
internal class LocationMark(val at: Coordinate, val heading: Float?, val speedMps: Double? = null)

/** Where a recording is now, pointing along the course it last reported. */
internal fun liveFixOf(fixes: List<TrackPoint>, distance: DistanceFn): LocationMark? {
    val last = fixes.lastOrNull() ?: return null
    return LocationMark(Coordinate(last.latitude, last.longitude), lastCourse(fixes), followSpeed(fixes, distance))
}

@Composable
internal fun rememberMyLocation(say: (String) -> Unit): MyLocationState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noLocation = stringResource(R.string.places_no_location)
    val location = remember {
        MyLocationState(
            granted = { DeviceLocation.granted(context) },
            blocked = { context.anyPermanentlyDenied(LOCATION_PERMISSIONS, AppSettings.askedPermissions(context)) },
            fetch = { DeviceLocation.current(context) },
            launch = { block -> scope.launch { block() } },
            onUnavailable = { say(noLocation) },
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        location.onAnswered()
    }
    DisposableEffect(launcher) {
        location.ask = {
            // Recorded before the dialog: a process death before the answer would otherwise leave a
            // refusal reading as a permission never asked for.
            AppSettings.markPermissionsAsked(context, LOCATION_PERMISSIONS)
            launcher.launch(LOCATION_PERMISSIONS.toTypedArray())
        }
        onDispose { location.ask = {} }
    }
    return location
}
