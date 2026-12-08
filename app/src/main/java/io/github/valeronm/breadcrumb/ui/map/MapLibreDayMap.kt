package io.github.valeronm.breadcrumb.ui.map

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.domain.Coordinate

/**
 * A day's tracks over the places it stayed at, drawn as the journey map draws them. The camera fits [frame] above
 * [coveredPx] of the bottom edge whatever covers the map at the time, again when [frameKey] changes, and again
 * when [coveredPx] does unless the user has moved it. [mutedLines] and [mutedLiveLines] are drawn faded beneath, and
 * with [unmutedPlaces] every other place is muted too. [subject] is one track drawn among the day's lines from its fixes,
 * with its legend.
 */
@Composable
internal fun MapLibreDayMap(
    lines: List<JourneyLine>,
    liveLines: List<JourneyLine>,
    places: List<OverviewPlace>,
    frame: List<Coordinate>,
    frameKey: Any?,
    frameComplete: Boolean,
    camera: CameraCarry,
    kept: KeptMap,
    coveredPx: Int,
    obscured: () -> MapInsets,
    /** Where the camera goes for the phone's position — see [MapCenterRequest]. */
    goTo: MapCenterRequest?,
    /** The phone's position as drawn, or null while it is hidden. */
    mark: LocationMark?,
    /** The reader moving the camera, by hand or by fitting it to the day. */
    onUserMove: (byGesture: Boolean) -> Unit,
    onOpenPlace: (String) -> Unit,
    modifier: Modifier = Modifier,
    mutedLines: List<JourneyLine> = emptyList(),
    mutedLiveLines: List<JourneyLine> = emptyList(),
    unmutedPlaces: Set<String>? = null,
    subject: SubjectTrack? = null,
    /** The stay opened over the day, drawn as its page's map draws it. */
    stay: StayOverlay? = null,
    topStart: (@Composable ColumnScope.() -> Unit)? = null,
    corner: @Composable () -> Unit = {},
) {
    MapLibreStyledMap(
        modifier = modifier,
        camera = camera,
        kept = kept,
        obscured = obscured,
        corner = corner,
        topStart = topStart,
        legend = subject?.let { { SubjectTrackLegend(it) } },
        overMap = { map -> if (subject != null) SubjectTrackMarker(map, subject) },
        frame = { map -> frameUpdate(map, frame.map { it.toLatLng() }, singlePointZoom = 13.0, shown = covered(map, obscured().copy(bottom = coveredPx))) },
        frameComplete = frameComplete,
        frameKey = frameKey,
        frameArea = coveredPx,
        // The live line alone: the rest of the frame fills in as a day loads, which would offer a reset on
        // every open.
        frameCovers = liveLines.map { it.corners },
        openAt = goTo?.let { request -> { map -> moveCameraTo(map, request, glide = false) } },
        centerRequest = goTo,
        onCenterRequest = ::moveCameraTo,
        onUserMove = onUserMove,
        onClick = { map, at -> overviewPlaceKeyNear(map, at)?.also(onOpenPlace) != null },
        onStyleLoaded = { ctx, style, dark ->
            addJourneyLayers(ctx, style, dark, muting = true, JourneyExtras(under = ::addSubjectStops, over = { addStayLayers(ctx, it) }))
            addUserLocationLayer(ctx, style)
        },
        styled = {
            MutedJourneyFeeds(mutedLines, mutedLiveLines)
            JourneyFeeds(lines, liveLines, places, unmutedPlaces, subject, stay?.highlighted?.key)
            StayFeeds(stay)
            SubjectStopsFeed(subject)
            UserLocationFeed(mark)
        },
    )
}
