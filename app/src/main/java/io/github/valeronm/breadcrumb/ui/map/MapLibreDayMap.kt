package io.github.valeronm.breadcrumb.ui.map

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.domain.Coordinate

/**
 * A day's tracks over the places it stayed at, drawn as the journey map draws them, with a stay or gap [opened] over
 * them; a page draws what it opened with no day. The camera fits [frame] above [coveredPx] of the bottom edge, whatever
 * covers the map at the time with none, again when [frameKey] changes, and again when [coveredPx] does unless the user
 * has moved it. [mutedLines] and [mutedLiveLines] are drawn faded beneath, and
 * with [unmutedPlaces] every other place is muted too. [subject] is one track drawn among the day's lines from its fixes,
 * with its legend. [liveHead], a recording's newest fix, is framed with [frame]; with [keepLiveHead] the frame is fitted
 * again once the head stops showing well, unless the camera was moved since it was last fitted.
 */
@Composable
internal fun MapLibreDayMap(
    lines: List<JourneyLine>,
    liveLines: List<JourneyLine>,
    places: List<OverviewPlace>,
    frame: List<Coordinate>,
    frameKey: Any?,
    frameComplete: Boolean,
    coveredPx: Int?,
    obscured: () -> MapInsets,
    onOpenPlace: (String) -> Unit,
    modifier: Modifier = Modifier,
    camera: CameraCarry? = null,
    kept: KeptMap? = null,
    /** Where the camera goes for the phone's position — see [MapCenterRequest]. */
    goTo: MapCenterRequest? = null,
    /** The phone's position as drawn, or null while it is hidden. */
    mark: LocationMark? = null,
    liveHead: Coordinate? = null,
    keepLiveHead: Boolean = false,
    /** The reader moving the camera, by hand or by fitting it to the day. */
    onUserMove: (byGesture: Boolean) -> Unit = {},
    mutedLines: List<JourneyLine> = emptyList(),
    mutedLiveLines: List<JourneyLine> = emptyList(),
    unmutedPlaces: Set<String>? = null,
    subject: SubjectTrack? = null,
    opened: OpenOverlay? = null,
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
        frame = { map ->
            val positions = (frame + listOfNotNull(liveHead)).map { it.toLatLng() }
            frameUpdate(map, positions, singlePointZoom = 13.0, bearing = NORTH, headroom = if (liveHead != null) LIVE_HEADROOM else 1.0, shown = coveredAbove(map, obscured, coveredPx))
        },
        frameComplete = frameComplete,
        frameKey = frameKey,
        frameArea = coveredPx,
        // The live line alone: the rest of the frame fills in as a day loads, which would offer a reset on
        // every open.
        frameCovers = liveLines.map { it.corners },
        refitShowing = liveHead.takeIf { keepLiveHead },
        openAt = goTo?.let { request -> { map -> moveCameraTo(map, request, glide = false) } },
        centerRequest = goTo,
        onCenterRequest = ::moveCameraTo,
        onUserMove = onUserMove,
        onClick = { map, at -> overviewPlaceKeyNear(map, at)?.also(onOpenPlace) != null },
        onStyleLoaded = { ctx, style, dark ->
            addJourneyLayers(ctx, style, dark, muting = true, JourneyExtras(under = ::addSubjectStops, over = { addOpenLayers(ctx, it, dark) }))
            addUserLocationLayer(ctx, style)
        },
        styled = {
            // Lines built before the camera lands are built for zooms it passes through, not the one it lands on.
            val landed = landed.value
            MutedJourneyFeeds(mutedLines.takeIf { landed }.orEmpty(), mutedLiveLines.takeIf { landed }.orEmpty())
            JourneyFeeds(
                lines.takeIf { landed }.orEmpty(),
                liveLines.takeIf { landed }.orEmpty(),
                places,
                unmutedPlaces,
                subject,
                (opened as? StayOverlay)?.highlighted?.key,
            )
            OpenFeeds(opened)
            SubjectStopsFeed(subject)
            UserLocationFeed(mark)
        },
    )
}
