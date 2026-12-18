package io.github.valeronm.breadcrumb.ui.map

import android.content.Context
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.valeronm.breadcrumb.BuildConfig
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.ui.DebugTools
import io.github.valeronm.breadcrumb.ui.MapCredit
import io.github.valeronm.breadcrumb.ui.MapFilterChips
import io.github.valeronm.breadcrumb.ui.groupedRowShape
import io.github.valeronm.breadcrumb.ui.theme.LocalDarkTheme
import io.github.valeronm.breadcrumb.ui.touchHalo
import io.github.valeronm.breadcrumb.util.DebugLog
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import java.util.WeakHashMap
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * The map every screen draws on: the [MapView] and its lifecycle, the basemap flavor, the camera and
 * its frame, and what sits in the map's corners. Nothing here knows which map is on top of it.
 */

/** Measured to what the eye sees of a control, not to its touch target ([touchHalo]). */
internal val MapInset = 12.dp

/**
 * The card a page draws its map in: a block of content, not the page's own ground. Its inset keeps
 * the texture-mode map off the back-gesture edge strips.
 */
@Composable
internal fun MapCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        shape = groupedRowShape(0, 1),
        content = content,
    )
}

/**
 * Shared host for the map composables: owns the [MapView], loads the Protomaps style once, and moves
 * the camera. A map adds its sources and layers in [onStyleLoaded], in the order they draw, and fills
 * the sources from [styled] ([SourceFeed]).
 */
@Composable
internal fun MapLibreStyledMap(
    modifier: Modifier = Modifier,
    camera: CameraCarry? = null,
    kept: KeptMap? = null,
    /** What the screen's own controls cover of the map right now, read on every frame of a drag. */
    obscured: () -> MapInsets = { MapInsets.NONE },
    /** Puts [AimCrosshair] at the middle of what [obscured] leaves showing. */
    crosshair: Boolean = false,
    /** A key to what the map's colors mean, stacked over the credit in the bottom-left corner. */
    legend: (@Composable ColumnScope.() -> Unit)? = null,
    /** Filters and hints stacked in the top-left corner ([MapFilterChips]), below what [obscured] covers. */
    topStart: (@Composable ColumnScope.() -> Unit)? = null,
    /**
     * The fit the map opens on, unless a carried camera or [openAt] places it, and the one the reset
     * button returns to once the camera has left it, gliding there once it is complete. Null where nothing is framed.
     */
    frame: ((MapLibreMap) -> CameraUpdate?)? = null,
    /** Whether [frame] holds all it will: until it does, the map fits it only on opening. */
    frameComplete: Boolean = true,
    /** [frame] runs again, once the layout the change sets off has run, whenever this differs from the
     *  value it last ran under. */
    frameKey: Any? = null,
    /** What [frame] fits: a change no refit follows leaves the camera off its frame, except while [refitShowing] keeps
     *  a head, whose refits follow the line growing under it. Compared by equality. */
    frameCovers: Any? = null,
    /** How far up from the bottom [frame] fits above, as [coveredAbove] takes it: on a change [frame] runs again,
     *  unless the user has moved the camera since it last ran. */
    frameArea: Int? = null,
    /** A view of the map's own to open on in place of [frame], which leaves the camera off its frame. */
    openAt: ((MapLibreMap) -> Unit)? = null,
    /**
     * Runs, once the layout the change sets off has run, whenever [keepInViewKey] differs from the value it last
     * ran under or the map opened with; it moves the camera only where what it keeps in view has left it.
     */
    keepInView: ((MapLibreMap) -> Unit)? = null,
    keepInViewKey: Any? = null,
    /** A position [frame] holds: once it changes to one that no longer shows well while the camera rests where it
     *  was last fitted, [frame] is fitted again, as the reset button fits it. */
    refitShowing: Coordinate? = null,
    /** Answered by [onCenterRequest] once; the request outstanding when the map opens is answered by the opening. */
    centerRequest: MapCenterRequest? = null,
    onCenterRequest: (MapLibreMap, MapCenterRequest) -> Unit = { _, _ -> },
    /** A tap on the map, true where it was handled. The handler is read at each tap. */
    onClick: (MapLibreMap, LatLng) -> Boolean = { _, _ -> false },
    /** A long press on the map, in map coordinates. The handler is read at each press. */
    onLongClick: ((Coordinate) -> Unit)? = null,
    /** Where the camera came to rest, each time it stops. The handler is read at each stop. */
    onCameraIdle: (Coordinate) -> Unit = {},
    /** The reader moving the camera: a gesture, or a refit. The handler is read at each move. */
    onUserMove: (byGesture: Boolean) -> Unit = {},
    /** The screen's own button in the bottom-right corner, under the reset button. */
    corner: @Composable () -> Unit = {},
    /** Drawn over the map's own pixels and under its controls, in the map view's coordinates. */
    overMap: @Composable BoxScope.(MapLibreMap) -> Unit = {},
    /** Composed for as long as the map and its loaded style live. */
    styled: @Composable StyledMap.() -> Unit = {},
    onStyleLoaded: (ctx: Context, style: Style, dark: Boolean) -> Unit,
) {
    val dark = isMapDark()
    // A map's style loads once per MapView.
    key(dark) {
        val mount = rememberMount(dark, camera, kept)
        val host = mount.host
        val mapView = mount.view
        val readyMap = mount.readyMap
        val styledMap = mount.styledMap
        val zoom = mount.zoom
        // Read through the host at the tap, so a frame rebuilt with each composition never reaches the
        // overlay's inputs.
        val onReset: () -> Unit = remember(host) { { host.map?.let(host::reset) } }
        LaunchedEffect(readyMap.value) {
            val map = readyMap.value ?: return@LaunchedEffect
            // Read once per view: a kept view comes back with the margin this effect last set.
            val defaultTop = host.compassTop ?: map.uiSettings.compassMarginTop.also { host.compassTop = it }
            snapshotFlow { host.coverage.obscured().compassTop() }.collect { top ->
                with(map.uiSettings) {
                    setCompassMargins(compassMarginLeft, defaultTop + top, compassMarginRight, compassMarginBottom)
                }
            }
        }
        // The style loads asynchronously and a kept map outlives the composition that built it, so the load,
        // the opening and the map's listeners read these through the host: the *latest* composition's, not
        // what the first composition captured.
        host.camera = camera
        host.onClick = onClick
        host.onLongClick = onLongClick
        host.onCameraIdle = onCameraIdle
        host.onStyleLoaded = onStyleLoaded
        host.frame = frame
        host.frameComplete = frameComplete
        host.frameKey = frameKey
        host.frameCovers = frameCovers
        host.frameArea = frameArea
        host.openAt = openAt
        host.keepInView = keepInView
        host.keepInViewKey = keepInViewKey
        host.refitShowing = refitShowing
        host.centerRequest = centerRequest
        host.onCenterRequest = onCenterRequest
        host.onUserMove = onUserMove
        host.coverage.obscured = obscured
        // The view's update reruns only when its captures change, which a new frame key alone does not.
        SideEffect { if (host.map?.style != null) host.follow() }
        DisposableEffect(readyMap.value) {
            val map = readyMap.value ?: return@DisposableEffect onDispose {}
            val readZoom = MapLibreMap.OnCameraMoveListener {
                zoom.floatValue = map.cameraPosition.zoom.toFloat()
            }
            // A moveCamera jump reports only to the idle listener.
            val settle = MapLibreMap.OnCameraIdleListener {
                readZoom.onCameraMove()
                map.cameraPosition.target?.let { host.onCameraIdle(it.toCoordinate()) }
            }
            map.addOnCameraMoveListener(readZoom)
            map.addOnCameraIdleListener(settle)
            readZoom.onCameraMove()
            onDispose {
                map.removeOnCameraMoveListener(readZoom)
                map.removeOnCameraIdleListener(settle)
            }
        }
        styledMap.value?.styled()
        Box(modifier) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                // A kept view comes back still held by the composition it left.
                factory = { mapView.also { (it.parent as? ViewGroup)?.removeView(it) } },
                update = { view ->
                    if (!host.inited) {
                        host.inited = true
                        view.getMapAsync { map ->
                            host.map = map
                            coverages[map] = host.coverage
                            map.addOnCameraMoveStartedListener { reason ->
                                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                                    host.coverage.stand.value = CameraStand.MOVED
                                    host.onUserMove(true)
                                }
                            }
                            readyMap.value = map
                            host.camera?.attach(map)
                            map.addOnMapClickListener { at -> host.onClick(map, at) }
                            map.addOnMapLongClickListener { at ->
                                val handler = host.onLongClick ?: return@addOnMapLongClickListener false
                                handler(at.toCoordinate())
                                true
                            }
                            map.setStyle(Style.Builder().fromJson(styleFlavor(view.context, dark).json)) { style ->
                                host.onStyleLoaded(view.context, style, dark)
                                host.open(map, host.camera?.takeCarried())
                                // The opening jump comes before the idle listener is attached.
                                map.cameraPosition.target?.let { host.onCameraIdle(it.toCoordinate()) }
                                styledMap.value = StyledMap(mapView, style, zoom, dark, host.landed)
                            }
                        }
                    }
                },
            )
            readyMap.value?.let { overMap(it) }
            MapOverlay(zoom, host.coverage, crosshair, legend, topStart, onReset.takeIf { frame != null }, corner)
        }
    }
}

/**
 * What [MapLibreStyledMap]'s `styled` slot composes in: the map's view, its loaded style, its camera's zoom and its
 * shade. Only the slot holds one, since a style is cleared when its map is destroyed and a cleared style throws on any
 * source read. [landed] turns true once the camera rests on a complete frame or a view of its own, and stays.
 */
internal class StyledMap(val view: MapView, val style: Style, val zoom: FloatState, val dark: Boolean, val landed: State<Boolean>)

/** Its own scope, so the map host recomposing for a caller's [MapLibreStyledMap] inputs skips it. */
@Composable
private fun MapOverlay(
    zoom: FloatState,
    coverage: Coverage,
    crosshair: Boolean,
    legend: (@Composable ColumnScope.() -> Unit)?,
    topStart: (@Composable ColumnScope.() -> Unit)?,
    onReset: (() -> Unit)?,
    corner: @Composable () -> Unit,
) {
    val indent = Modifier.padding(start = MapInset)
    // The bottom-left corner is the one no screen puts a control in. Narrower than the map by a corner
    // control, so a long credit wraps rather than running under one.
    val bottomStart = Modifier.padding(end = CornerControlReach + 8.dp)
    Box(Modifier.fillMaxSize()) {
        Box(
            bottomStart
                .align(Alignment.BottomStart)
                .offset { IntOffset(0, -coverage.obscured().lowered) }
                .onSizeChanged { coverage.creditPx = it.height },
        ) { CreditSurface(coverage) }
        Column(
            bottomStart
                .align(Alignment.BottomStart)
                .offset { IntOffset(0, -coverage.obscured().aboveCredit(coverage.creditPx)) },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left out of the fits, so a map frames alike with Debug tools on or off.
            if (DebugTools.enabled) ZoomReadout(zoom, indent)
            // Composed even when empty, so a legend that goes away measures as nothing.
            Column(Modifier.onSizeChanged { coverage.legendPx = it.height }) {
                legend?.let { Column(indent.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = it) }
            }
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(0, -coverage.obscured().bottom) },
    ) {
        if (crosshair) AimCrosshair()
        MapCorner(coverage.away, onReset, corner)
    }
    topStart?.let {
        Box(Modifier.fillMaxSize().offset { IntOffset(0, coverage.obscured().top) }) { MapFilterChips(it) }
    }
}

/** Flush in the map's corner and fainter than what floats over it, so it reads as part of the map. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreditSurface(coverage: Coverage) {
    val color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
    val sheetCorner = (BottomSheetDefaults.ExpandedShape as CornerBasedShape).topStart
    // A sheet over the map's bottom edge rounds away from it at its corner, uncovering the map beside
    // the credit. Derived, so a drag never redraws the credit.
    val overSheet by remember(coverage) { derivedStateOf { coverage.obscured().lowered > 0 } }
    Box(
        Modifier.drawBehind {
            val under = if (overSheet) sheetCorner.toPx(size, this) else 0f
            drawOutline(CreditShape.createOutline(Size(size.width, size.height + under), layoutDirection, this), color)
        },
    ) {
        MapCredit(Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

private val CreditShape = legendShape.copy(topStart = ZeroCornerSize, bottomEnd = ZeroCornerSize, bottomStart = ZeroCornerSize)

// Zoom changes on every camera frame.
@Composable
private fun ZoomReadout(zoom: FloatState, modifier: Modifier) {
    LegendSurface(modifier) {
        Text("z %.1f".format(zoom.floatValue), style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * Per-[MapView] mutable state held outside Compose's snapshot system: a plain object, not a
 * snapshot state, so writing it never recomposes. [Coverage.stand], which draws the reset button, and
 * [Coverage.creditPx], which places the legend, are the exceptions.
 */
private class MapHost(val view: MapView, carried: CameraStand) {
    var map: MapLibreMap? = null
    val coverage = Coverage(carried)
    var inited = false
    var camera: CameraCarry? = null
    var onClick: (MapLibreMap, LatLng) -> Boolean = { _, _ -> false }
    var onLongClick: ((Coordinate) -> Unit)? = null
    var onCameraIdle: (Coordinate) -> Unit = {}
    var onStyleLoaded: (Context, Style, Boolean) -> Unit = { _, _, _ -> }
    var frame: ((MapLibreMap) -> CameraUpdate?)? = null
    var frameComplete = true
    var frameKey: Any? = null
    var frameCovers: Any? = null
    var frameArea: Int? = null
    var openAt: ((MapLibreMap) -> Unit)? = null
    var keepInView: ((MapLibreMap) -> Unit)? = null
    var keepInViewKey: Any? = null
    var refitShowing: Coordinate? = null
    var centerRequest: MapCenterRequest? = null
    var onCenterRequest: (MapLibreMap, MapCenterRequest) -> Unit = { _, _ -> }
    var onUserMove: (byGesture: Boolean) -> Unit = {}
    var compassTop: Int? = null
    private var fittedKey: Any? = null
    private var fittedCovers: Any? = null
    private var fittedArea: Int? = null
    private var framedWhole = false
    private val landedState = mutableStateOf(false)
    val landed: State<Boolean> get() = landedState
    private var fits = 0
    private var keptKey: Any? = null
    private var refitShown: Coordinate? = null
    private var answered: MapCenterRequest? = null

    /** MapLibre keeps the world in view around the camera's target, which a fit's sheet padding moves off the map's middle. */
    private fun inWorld(map: MapLibreMap, update: CameraUpdate): CameraUpdate {
        val position = update.getCameraPosition(map) ?: return update
        val target = position.target ?: return update
        val padding = position.padding ?: return update
        val dpPx = view.resources.displayMetrics.density
        val center = worldBoundCenter(
            target.latitude,
            worldPx = WORLD_DP * dpPx * 2.0.pow(position.zoom),
            mapPx = map.height.toDouble(),
            topPx = padding[1],
            bottomPx = padding[3],
        ) ?: return update
        return CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder(position).target(LatLng(center, target.longitude)).padding(padding[0], 0.0, padding[2], 0.0).build(),
        )
    }

    // Posted rather than run in the update: a screen's sheet can grow in the layout the same change
    // sets off, and a fit taken before it would leave what it frames under the sheet.
    val postedRefit = Runnable { map?.let { refit(it, glide = true) } }
    val keep = Runnable { map?.let { keepInView?.invoke(it) } }
    val showRefit = Runnable {
        val map = map ?: return@Runnable
        val at = refitShowing ?: return@Runnable
        if (frame == null || coverage.stand.value == CameraStand.MOVED) return@Runnable
        if (!showsWell(map, listOf(at.toLatLng()), coveredAbove(map, coverage.obscured, frameArea))) reset(map)
    }

    fun open(map: MapLibreMap, carried: CameraPosition?) {
        keptKey = keepInViewKey
        refitShown = refitShowing
        answered = centerRequest
        val opening = openAt
        when {
            carried != null -> {
                map.cameraPosition = carried
                markFitted()
                framedWhole = true
                landedState.value = true
            }

            opening != null -> {
                opening(map)
                markFitted()
                framedWhole = true
                landedState.value = true
                coverage.stand.value = CameraStand.MOVED
            }

            else -> fit(map, glide = false)
        }
    }

    /** The reset button: a fit whatever has changed, moving as a refit of a new frame would. */
    fun reset(map: MapLibreMap) {
        refit(map, glide = frameComplete)
    }

    /** Unlike the opening fit, this one is reported through [onUserMove]. */
    private fun refit(map: MapLibreMap, glide: Boolean) {
        fit(map, glide)
        onUserMove(false)
    }

    private fun fit(map: MapLibreMap, glide: Boolean) {
        val whole = framedWhole || frameComplete
        val fit = ++fits
        // A later fit cancels this one's glide, and lands when its own does.
        val land = { if (whole && fit == fits) landedState.value = true }
        val update = frame?.invoke(map)?.let { inWorld(map, it) }
        when {
            update == null -> land()
            glide -> map.animateCamera(update, REFIT_GLIDE_MS, Landing(land))
            else -> map.moveCamera(update).also { land() }
        }
        markFitted()
        framedWhole = whole
        coverage.stand.value = CameraStand.FRAMED
    }

    fun follow() {
        val request = centerRequest
        if (request !== answered) {
            answered = request
            if (request != null) map?.let { onCenterRequest(it, request) }
        }
        if (keepInViewKey != keptKey) {
            keptKey = keepInViewKey
            view.removeCallbacks(keep)
            view.post(keep)
        }
        if (refitShowing != refitShown) {
            refitShown = refitShowing
            view.removeCallbacks(showRefit)
            view.post(showRefit)
        }
        if (frame == null) return
        val areaChanged = frameArea != fittedArea && coverage.stand.value != CameraStand.MOVED
        if (refitsFrame(changed = frameKey != fittedKey || areaChanged, frameComplete, framedWhole)) {
            markFitted()
            view.removeCallbacks(postedRefit)
            view.post(postedRefit)
            return
        }
        val moved = refitShowing == null && frameCovers != fittedCovers
        // Kept even when equal, so the next comparison meets the same instance.
        fittedCovers = frameCovers
        if (moved && coverage.stand.value == CameraStand.FRAMED) coverage.stand.value = CameraStand.OFF_FRAME
    }

    private fun markFitted() {
        fittedKey = frameKey
        fittedCovers = frameCovers
        fittedArea = frameArea
    }
}

/**
 * How much basemap MapLibre may keep in its ambient tile cache (`files/mbgl-offline.db`). The
 * library default (~a tenth of this) is a few screenfuls: Protomaps vector tiles average ~45 KiB,
 * so it fills at roughly a thousand and LRU-evicts what a session just viewed — reopening a track
 * an hour later re-downloads its tiles, and with map data the app's only network use, that
 * eviction *is* the data bill. This holds several times a day's worth of viewing. Nothing is
 * pinned: a ceiling raise, not an offline region — the cache stays opportunistic, and ground the
 * map has never shown still needs a connection.
 */
private const val AMBIENT_CACHE_BYTES = 250L * 1024 * 1024

/** Set once per process — the ceiling is a property of the shared file source, not of a map. */
@Volatile private var ambientCacheCeilingRaised = false

private fun raiseAmbientCacheCeiling(ctx: Context) {
    if (ambientCacheCeilingRaised) return
    ambientCacheCeilingRaised = true
    OfflineManager.getInstance(ctx.applicationContext)
        .setMaximumAmbientCacheSize(
            AMBIENT_CACHE_BYTES,
            object : OfflineManager.FileSourceCallback {
                override fun onSuccess() = Unit

                // Not fatal: the cache keeps working at whatever ceiling it already had.
                override fun onError(message: String) {
                    DebugLog.w("Breadcrumb", "Could not raise the map tile cache ceiling: $message")
                }
            },
        )
}

/**
 * Holds a screen's map view, stopped, with its style and drawn tiles while the screen is out of composition, since a
 * new view draws its basemap tile by tile. The view is destroyed when [rememberKeptMap]'s caller leaves.
 */
internal sealed interface KeptMap

@Composable
internal fun rememberKeptMap(): KeptMap {
    val kept = remember { KeptMount() }
    DisposableEffect(kept) { onDispose { kept.release() } }
    return kept
}

private class KeptMount : KeptMap {
    var mount: Mount? = null

    fun release() {
        mount?.destroy()
        mount = null
    }
}

private class Mount(val view: MapView, val dark: Boolean, carried: CameraStand) {
    val host = MapHost(view, carried)
    val readyMap = mutableStateOf<MapLibreMap?>(null)
    val styledMap = mutableStateOf<StyledMap?>(null)
    val zoom = mutableFloatStateOf(0f)
    private var destroyed = false

    fun stop() {
        if (destroyed) return
        view.onPause()
        view.onStop()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        host.camera?.detach(host.coverage.stand.value)
        host.map?.let(coverages::remove)
        view.removeCallbacks(host.postedRefit)
        view.removeCallbacks(host.keep)
        view.removeCallbacks(host.showRefit)
        view.onStop()
        view.onDestroy()
    }
}

/**
 * A [Mount] whose view's lifecycle follows the composition's [LocalLifecycleOwner]. Leaving the composition destroys
 * it, or stops it when [kept] holds it; a kept mount is reused only for the same [dark].
 */
@Composable
private fun rememberMount(dark: Boolean, camera: CameraCarry?, kept: KeptMap?): Mount {
    val ctx = LocalContext.current
    val keeper = kept as KeptMount?
    val mount = remember(keeper) {
        keeper?.mount?.takeIf { it.dark == dark }?.let { return@remember it }
        // Destroyed before the new one is built, which opens on the camera this one hands over.
        keeper?.release()
        Mount(newMapView(ctx, dark), dark, camera?.carriedStand ?: CameraStand.FRAMED).also { keeper?.mount = it }
    }
    val mapView = mount.view
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mount) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            // A kept mount of another shade is destroyed by the one that replaces it.
            if (keeper == null) mount.destroy() else mount.stop()
        }
    }
    return mount
}

private fun newMapView(ctx: Context, dark: Boolean): MapView {
    MapLibre.getInstance(ctx)
    raiseAmbientCacheCeiling(ctx)
    // Texture mode instead of the default SurfaceView: a SurfaceView composites in its own
    // layer and ignores Compose clipping, so it would bleed over rounded card corners. The
    // cards' side padding also keeps the map out of the back-gesture edge strips, so no
    // edge-swipe handling is needed on the view itself.
    val options = MapLibreMapOptions.createFromAttributes(ctx)
        .textureMode(true)
        // OSM's attribution guideline wants the credit readable without a tap, which MapLibre's
        // attribution button is not; [MapCredit] carries it instead.
        .attributionEnabled(false)
        .logoEnabled(false)
        // The default white shows until the first frame and flashes hard against a dark basemap.
        // Taken from the style rather than spelled here, so a style refresh keeps it matching.
        .foregroundLoadColor(styleFlavor(ctx, dark).backgroundColor)
    return MapView(ctx, options).apply {
        onCreate(null)
        onStart()
        onResume()
    }
}

/** These bounds with their half-spans scaled by [factor] around the center. */
private fun LatLngBounds.scaled(factor: Double): LatLngBounds {
    val centerLat = (latitudeNorth + latitudeSouth) / 2
    val centerLon = (longitudeEast + longitudeWest) / 2
    val halfLat = (latitudeNorth - latitudeSouth) / 2 * factor
    val halfLon = (longitudeEast - longitudeWest) / 2 * factor
    return LatLngBounds.from(
        centerLat + halfLat, centerLon + halfLon,
        centerLat - halfLat, centerLon - halfLon,
    )
}

/**
 * The camera move that fits the part of the map left uncovered by the [shown] insets, turned to [bearing]: ≥2
 * [positions] → a bounds fit [FRAME_MARGIN_PX] in from its edges, exactly 1 → [singlePointZoom].
 * [headroom] > 1 zooms out beyond the exact fit (half-spans scaled around the center), which is what
 * a caller re-framing a moving position needs: an exact fit lands it on the viewport edge, due to
 * re-frame again on the next fix.
 */
@Suppress("LongParameterList") // Each is an independent input to one fit; a bundle would name nothing.
internal fun frameUpdate(
    map: MapLibreMap,
    positions: List<LatLng>,
    singlePointZoom: Double,
    bearing: Float,
    headroom: Double = 1.0,
    shown: MapInsets = covered(map),
): CameraUpdate? = when {
    positions.size >= 2 -> {
        val bounds = LatLngBounds.Builder().includes(positions).build()
        boundsUpdate(map, if (headroom > 1.0) bounds.scaled(headroom) else bounds, bearing, FRAME_MARGIN_PX, shown)
    }

    positions.size == 1 -> CameraUpdateFactory.newCameraPosition(paddedCamera(map, positions[0], singlePointZoom, shown, bearing))

    else -> null
}

/** A frame is drawn north up, whatever turn the user gave the camera. */
internal const val NORTH = 0f

/** A glide cut short counts as landed where it stopped. */
private class Landing(private val land: () -> Unit) : MapLibreMap.CancelableCallback {
    override fun onFinish() = land()

    override fun onCancel() = land()
}

/** Long enough to follow the camera from one frame's ground to the next, short enough not to hold up the reading. */
private const val REFIT_GLIDE_MS = 400

/** [frameUpdate]'s fit, north up, coming no closer than [maxZoom], which is also a lone position's zoom. */
internal fun cappedFrameUpdate(map: MapLibreMap, positions: List<LatLng>, maxZoom: Double): CameraUpdate? {
    val shown = covered(map)
    val fit = frameUpdate(map, positions, singlePointZoom = maxZoom, bearing = NORTH, shown = shown) ?: return null
    val target = fit.getCameraPosition(map)?.takeIf { it.zoom > maxZoom }?.target ?: return fit
    return frameUpdate(map, listOf(target), singlePointZoom = maxZoom, bearing = NORTH, shown = shown)
}

/** Fits [bounds] turned to [bearing], [marginPx] in from the edges of the part of the map left uncovered by the [shown] insets. */
internal fun boundsUpdate(map: MapLibreMap, bounds: LatLngBounds, bearing: Float, marginPx: Int, shown: MapInsets): CameraUpdate =
    CameraUpdateFactory.newLatLngBounds(
        bounds,
        bearing.toDouble(),
        map.cameraPosition.tilt,
        marginPx,
        marginPx + shown.top,
        marginPx,
        marginPx + shown.bottom,
    )

/** [at] at [zoom], in the middle of the part of the map left uncovered by the [shown] insets, turned to [bearing] or
 *  as the map is turned now. */
internal fun paddedCamera(
    map: MapLibreMap,
    at: LatLng,
    zoom: Double,
    shown: MapInsets = covered(map),
    bearing: Float?,
): CameraPosition =
    CameraPosition.Builder()
        .target(at)
        .zoom(zoom)
        .bearing(bearing?.toDouble() ?: map.cameraPosition.bearing)
        .padding(0.0, shown.top.toDouble(), 0.0, shown.bottom.toDouble())
        .build()

/** Puts [at] at the middle of the part of the map [covered] leaves showing, keeping the zoom. */
internal fun centerOn(map: MapLibreMap, at: LatLng) {
    val shown = covered(map)
    map.moveCamera(
        CameraUpdateFactory.newLatLngPadding(at, 0.0, shown.top.toDouble(), 0.0, shown.bottom.toDouble()),
    )
    leftFrame(map)
}

/** Whether every one of [positions] sits inside the middle of the part of the map [shown] leaves
 *  showing, [EDGE_MARGIN] in from each edge. */
internal fun showsWell(map: MapLibreMap, positions: List<LatLng>, shown: MapInsets = covered(map)): Boolean {
    val top = shown.top.toFloat()
    val bottom = map.height - shown.bottom
    val marginX = map.width * EDGE_MARGIN.toFloat()
    val marginY = (bottom - top) * EDGE_MARGIN.toFloat()
    return positions.all {
        val at = map.projection.toScreenLocation(it)
        at.x in marginX..(map.width - marginX) && at.y in (top + marginY)..(bottom - marginY)
    }
}

/**
 * How far, in pixels, a screen's own controls cover a map from its top and bottom edges. [lowered] is
 * what a sheet covers at its lowest stop: the map's credit stays there, under a sheet that rises.
 * [topEnd] is how far down the top end corner is covered, which the compass has to clear.
 */
internal data class MapInsets(val top: Int, val bottom: Int, val lowered: Int = bottom, val topEnd: Int = 0) {
    fun aboveCredit(creditPx: Int): Int = maxOf(bottom, lowered + creditPx)

    fun compassTop(): Int = maxOf(top, topEnd)

    companion object {
        val NONE = MapInsets(0, 0)
    }
}

private const val FRAME_MARGIN_PX = 96

/** Where a map's camera stands against its fitted frame. */
internal enum class CameraStand { FRAMED, OFF_FRAME, MOVED }

/** What hides a map — the screen's own controls, and the measured [MapCredit] chip and legend above
 *  them — and whether its camera has left the frame fitted inside the rest. */
private class Coverage(carried: CameraStand) {
    var obscured: () -> MapInsets = { MapInsets.NONE }
    var creditPx by mutableIntStateOf(0)
    var legendPx = 0
    val stand = mutableStateOf(carried)
    val away = derivedStateOf { stand.value != CameraStand.FRAMED }
}

/** Weak on the map, and an entry is removed when its map view is destroyed, so a screen's [Coverage.obscured]
 *  cannot keep the map alive. */
private val coverages = WeakHashMap<MapLibreMap, Coverage>()

/**
 * What hides [map] right now, or would with the screen's controls covering [controls] instead. Read
 * unobserved: a camera move made from a recomposition must not subscribe it to a sheet drag.
 */
internal fun covered(map: MapLibreMap, controls: MapInsets? = null): MapInsets {
    val coverage = coverages[map] ?: return MapInsets.NONE
    val obscured = controls ?: Snapshot.withoutReadObservation(coverage.obscured)
    return obscured.copy(bottom = obscured.aboveCredit(coverage.creditPx) + coverage.legendPx)
}

/** What covers [map] with a sheet covering [coveredPx] of its bottom; null takes whatever covers it at the time. */
internal fun coveredAbove(map: MapLibreMap, obscured: () -> MapInsets, coveredPx: Int?): MapInsets =
    covered(map, coveredPx?.let { obscured().copy(bottom = it) })

/** Marks [map]'s camera as having left its fitted frame by a move no gesture made. */
internal fun leftFrame(map: MapLibreMap) {
    coverages[map]?.stand?.value = CameraStand.MOVED
}

/** How far in from each edge, as a share of the part of the map left showing, a position still reads
 *  as comfortably on screen. */
private const val EDGE_MARGIN = 0.1

internal enum class MapShade(@StringRes val labelRes: Int, val dark: Boolean?) {
    THEME(R.string.settings_map_shade_theme, null),
    LIGHT(R.string.settings_map_shade_light, false),
    DARK(R.string.settings_map_shade_dark, true),
    ;

    companion object {
        fun of(dark: Boolean?): MapShade = entries.first { it.dark == dark }
    }
}

internal val LocalMapShade = compositionLocalOf { MapShade.THEME }

/** The "Smooth tracks" setting: whether a track's line and its speed and elevation graphs are drawn smoothed. */
internal val LocalSmoothTracks = compositionLocalOf { true }

@Composable
@ReadOnlyComposable
internal fun isMapDark(): Boolean = LocalMapShade.current.dark ?: LocalDarkTheme.current

private val BACKGROUND_COLOR_RE = Regex("\"background-color\":\\s*\"(#[0-9a-fA-F]{6})\"")

/** One flavor's resolved style: the key-injected JSON and its own background color. */
private class StyleFlavor(val json: String, val backgroundColor: Int)

/** A style is read for every map creation. */
private val cachedStyles = HashMap<Boolean, StyleFlavor>()

/**
 * The bundled official Protomaps style for the [dark] or light shade
 * (assets/protomaps-{dark,light}.json) with the hosted-API key injected. The background color is
 * scanned out on the same cache miss: it is a constant of the flavor, and the document is ~268 KB —
 * far too big to re-scan per map.
 */
private fun styleFlavor(ctx: Context, dark: Boolean): StyleFlavor =
    cachedStyles.getOrPut(dark) {
        val asset = if (dark) "protomaps-dark.json" else "protomaps-light.json"
        val json = ctx.assets.open(asset).bufferedReader().use { it.readText() }
            .replace("{PROTOMAPS_KEY}", BuildConfig.PROTOMAPS_API_KEY)
        val background = BACKGROUND_COLOR_RE.find(json)
            ?.groupValues?.get(1)?.let(android.graphics.Color::parseColor)
            ?: android.graphics.Color.DKGRAY
        StyleFlavor(json, background)
    }

/** Where the controls floating over the map and the sheet's top edge sit, in window pixels. */
internal class MapCover {
    var mapTop by mutableFloatStateOf(0f)
    var mapBottom by mutableFloatStateOf(0f)
    var headerBottom by mutableFloatStateOf(0f)

    /** Unset until the sheet is first laid out, when nothing is known to cover the map. */
    var sheetTop by mutableFloatStateOf(Float.NaN)

    /** What the sheet covers at its lowest stop; null for a sheet that may open raised. */
    var loweredPx by mutableStateOf<Int?>(null)

    fun insets(): MapInsets {
        val bottom = if (sheetTop.isNaN()) 0 else (mapBottom - sheetTop).roundToInt().coerceAtLeast(0)
        return MapInsets(top = (headerBottom - mapTop).roundToInt().coerceAtLeast(0), bottom = bottom, lowered = loweredPx ?: bottom)
    }
}
