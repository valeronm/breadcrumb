package io.github.valeronm.breadcrumb.ui.timeline

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.AndroidDistance
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceOrigin
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.HiddenStay
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.StaySwipe
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.trackSummary
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.domain.travel.TravelDeriver
import io.github.valeronm.breadcrumb.domain.travel.TravelNaming
import io.github.valeronm.breadcrumb.location.TrackingStatus
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.format.ReaderClock
import io.github.valeronm.breadcrumb.ui.format.durationSymbols
import io.github.valeronm.breadcrumb.ui.format.formatDurationMs
import io.github.valeronm.breadcrumb.ui.format.readerClockOf
import io.github.valeronm.breadcrumb.ui.format.unitSymbols
import io.github.valeronm.breadcrumb.util.Measures
import io.github.valeronm.breadcrumb.util.UnitSystem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * What a timeline row actually puts on screen, composed for real and read back off the semantics
 * tree. Every other suite here stops at the decision — which state, which resource id — and takes on
 * trust that the row renders it; these compose the row against the real resource table, which is the
 * only place a resource that is missing, misnamed, or wired to the wrong row can fail.
 *
 * **Expectations are read from the resource table, never spelled here.** A test asserting the literal
 * "Stayed" would pin English exactly as the recorder's old test fake did, and rot the same way; what
 * is pinned is that *this* state reaches *that* resource.
 *
 * The Portuguese cases are the ones that pay for the harness, and they carry their own guard: each
 * asserts the row renders the Portuguese string **and** that Portuguese differs from English for that
 * key. Without the second half a missing `values-pt` entry would fall back to English, the row would
 * render English, and the test would pass — the fails-open shape this suite exists to avoid.
 *
 * Robolectric rather than a device, so this runs in the normal `testDebugUnitTest` pass — and on an
 * arm64 dev box that means `-PqemuJdk`, like every other Robolectric class here.
 */
@RunWith(RobolectricTestRunner::class)
class TimelineRowTest {

    @get:Rule
    val compose = createComposeRule()

    /** Fetched per call: Robolectric swaps the configuration behind it for the `pt` cases below. */
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /**
     * The rows' clock is the reader's, deliberately. A row marks any time it draws with its offset
     * from the reader's zone, and the reader's zone is `timelineZone()` — a process global with no
     * seam to inject. Taking the same value here keeps the two agreeing without the test mutating
     * the JVM default, and every instant below is then derived from a calendar date in this zone
     * rather than hardcoded, so which branch a fixture lands in does not depend on the test host.
     */
    private val zone: ZoneId get() = timelineZone()

    /**
     * The clock an expectation is built from, which must be the one [AppTestTheme] composes the rows
     * under, so a case states the resource's wording and never the hour cycle.
     */
    private val clock: ReaderClock = readerClockOf(ApplicationProvider.getApplicationContext())

    /** A resource as a given language renders it, whatever language the test itself is running in. */
    private fun stringIn(locale: Locale, @StringRes id: Int): String {
        val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(config).getString(id)
    }

    /**
     * The Portuguese for a key, having first established that Portuguese and English disagree about
     * it. **A `pt` expectation cannot be obtained without that check running** — which is the point
     * of routing it through here: a missing `values-pt` entry falls back to English, the row renders
     * English, and an unguarded assertion passes. Left to each case to remember, that guard survives
     * only as long as whoever adds the next one reads this file's KDoc.
     */
    private fun translated(@StringRes id: Int): String {
        val portuguese = stringIn(PT, id)
        assertNotEquals(
            "${context.resources.getResourceEntryName(id)} reads the same in both languages, " +
                "so this case would pass on the English fallback and proves nothing",
            stringIn(Locale.ENGLISH, id),
            portuguese,
        )
        return portuguese
    }

    /** The units [AppTestTheme] composes the rows under, which an expectation is measured against. */
    private fun measures() = Measures(UnitSystem.METRIC, unitSymbols(context))

    /**
     * A row and no screen around it, under the app's own theme rather than Material's defaults: the
     * claim being tested is that the row renders as it ships.
     */
    private fun row(content: @Composable () -> Unit) {
        compose.setContent { AppTestTheme(content) }
    }

    // --- Stay rows -----------------------------------------------------------

    private fun stayItem(
        start: Long,
        end: Long?,
        place: Place? = null,
        merge: Boolean = false,
        /** Which bounds are the stay's own — the slicer's stamp, not something read off the clock. */
        holdsStart: Boolean = true,
        holdsEnd: Boolean = true,
    ) = TimelineItem.StayItem(
        stay = StayDeriver.Stay(
            start = start,
            end = end,
            afterTrackId = 1,
            clusterId = 0,
        ),
        place = PlaceResolver.ResolvedStay(place = place, visitCount = 1, centroid = ORIGIN, radiusM = 150.0),
        swipe = if (merge) StaySwipe.Merge(MERGE_PLAN) else null,
        holdsStart = holdsStart,
        holdsEnd = holdsEnd,
    )

    private fun stayRow(item: TimelineItem.StayItem) = row {
        StayCard(
            item = item,
            shape = SHAPE,
            zone = zone,
            onClick = {},
        )
    }

    @Test
    fun `an unnamed stay is titled by the resource for a plain stop`() {
        stayRow(stayItem(start = noon, end = noon + HOUR))

        compose.onNodeWithText(context.getString(R.string.timeline_stayed)).assertIsDisplayed()
    }

    @Test
    fun `a named stay is titled by what the user called it, not by a resource`() {
        stayRow(stayItem(noon, noon + HOUR, place = place("The allotment")))

        compose.onNodeWithText("The allotment").assertIsDisplayed()
    }

    @Test
    fun `a stay at a place an import made names its origin aloud`() {
        stayRow(stayItem(noon, noon + HOUR, place = importedPlace(label = null)))

        compose.onNodeWithContentDescription(context.getString(R.string.common_origin_google_timeline))
            .assertIsDisplayed()
    }

    @Test
    fun `a stay at an imported place the user edited carries no origin mark`() {
        stayRow(stayItem(noon, noon + HOUR, place = importedPlace(label = "Café").copy(source = PlaceOrigin.MANUAL.code)))

        compose.onNodeWithContentDescription(context.getString(R.string.common_origin_google_timeline))
            .assertDoesNotExist()
    }

    @Test
    fun `a stay running to midnight states only the bound it has`() {
        // The whole point of the sentence resources: this row names one clock time, and the wording
        // around it has to come from the one-bound resource rather than the two-bound one.
        stayRow(stayItem(start = noon, end = midnightNext, holdsEnd = false))

        val from = context.getString(R.string.timeline_stay_from, clock.time(noon, zone))
        compose.onNodeWithText(from).assertIsDisplayed()
    }

    @Test
    fun `a stay filling a whole day names no clock time at all`() {
        stayRow(stayItem(start = midnight, end = midnightNext, holdsStart = false, holdsEnd = false))

        compose.onNodeWithText(context.getString(R.string.timeline_all_day)).assertIsDisplayed()
    }

    @Test
    fun `a mergeable stop says so in its title and in the badge read aloud`() {
        stayRow(stayItem(noon, noon + 60_000, merge = true))

        compose.onNodeWithText(context.getString(R.string.timeline_short_stop)).assertIsDisplayed()
        compose.onNodeWithContentDescription(
            context.getString(R.string.timeline_short_stop_mergeable),
        ).assertIsDisplayed()
    }

    // --- Track rows ----------------------------------------------------------

    private fun trackRow(
        activity: ActivityType,
        hiddenStayAfter: HiddenStay? = null,
        onShowHiddenStay: () -> Unit = {},
    ) = row {
        val trip = Trip(
            TrackSummary(
                id = 1,
                activityType = activity.name,
                startedAt = noon,
                endedAt = noon + HOUR,
                distanceMeters = 5_000.0,
                pointCount = 100,
                ignoredCount = 0,
                source = TrackOrigin.RECORDED.code,
                startPlaceId = null,
                endPlaceId = null,
                hidesStayBefore = false,
                hidesStayAfter = false,
            ),
        )
        SpineEntry(TimelineItem.TrackItem(trip, hiddenStayAfter = hiddenStayAfter), LOOK, rowActions(onShowHiddenStay))
    }

    private fun rowActions(onShowStay: () -> Unit = {}) = TimelineRowActions(
        onOpen = {},
        onOpenTrip = {},
        onDelete = {},
        onReplay = null,
        onShowStay = { onShowStay() },
        onMerge = {},
        onHide = {},
        onOpenStay = {},
        onOpenGap = {},
    )

    @Test
    fun `a trip a hidden stay follows offers to show it`() {
        var shown = false
        trackRow(ActivityType.DRIVING, HiddenStay(beforeId = 1, afterId = 2)) { shown = true }

        compose.onNodeWithContentDescription(context.getString(R.string.timeline_show_hidden_stay)).performClick()

        assertTrue(shown)
    }

    @Test
    fun `a trip no hidden stay follows offers nothing to show`() {
        trackRow(ActivityType.DRIVING)

        compose.onAllNodesWithContentDescription(context.getString(R.string.timeline_show_hidden_stay))
            .assertCountEquals(0)
    }

    @Test
    fun `a track row leads with its activity`() {
        trackRow(ActivityType.CYCLING)

        compose.onNodeWithText(context.getString(R.string.activity_cycling), substring = true).assertIsDisplayed()
    }

    @Test
    fun `a track row states its distance in the display system's own unit`() {
        trackRow(ActivityType.DRIVING)

        // Not the literal "5 km": the number's shape is UnitsTest's business, the wiring is this
        // suite's — that the row asks the measures in composition rather than formatting its own.
        val distance = Measures(UnitSystem.METRIC, unitSymbols(context)).distance(5_000.0)
        compose.onNodeWithText(distance, substring = true).assertIsDisplayed()
    }

    private fun recordingRow(opened: MutableList<Long> = mutableListOf(), startedAt: Long = noon) = row {
        SpineEntry(
            TimelineItem.RecordingItem(trackId = 1, label = ActivityType.WALKING, startedAt = startedAt),
            LOOK,
            rowActions().copy(onOpen = { opened += it }),
        )
    }

    @After
    fun stopRecording() = TrackingStatus.reset()

    @Test
    fun `the recording row names its activity and says it is recording`() {
        recordingRow()

        val walking = context.getString(R.string.activity_walking)
        compose.onNodeWithText(walking, substring = true).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.duration_recording), substring = true).assertIsDisplayed()
    }

    @Test
    fun `the recording row states how long it has been recording`() {
        recordingRow(startedAt = System.currentTimeMillis() - 25 * 60_000L)

        val lasting = formatDurationMs(25 * 60_000L, durationSymbols(context))
        compose.onNodeWithText(context.getString(R.string.duration_recording_for, lasting)).assertIsDisplayed()
    }

    @Test
    fun `the recording row states the distance recorded so far, as a trip row does`() {
        TrackingStatus.update { it.copy(openTrack = TrackingStatus.OpenTrack(1, ActivityType.WALKING, noon), distanceMeters = 1_200.0) }
        recordingRow()

        compose.onNodeWithText(measures().distance(1_200.0), substring = true).assertIsDisplayed()
    }

    @Test
    fun `the recording row opens its track as a trip row opens its own`() {
        val opened = mutableListOf<Long>()
        recordingRow(opened)

        compose.onNodeWithText(context.getString(R.string.activity_walking), substring = true).performClick()

        assertEquals(listOf(1L), opened)
    }

    // --- Gap rows ------------------------------------------------------------

    private fun gapItem(
        start: Long,
        end: Long,
        holdsDeparture: Boolean = true,
        holdsArrival: Boolean = true,
    ) = TimelineItem.GapItem(
        gap = StayDeriver.Gap(
            start = start,
            end = end,
            afterTrackId = 1,
        ),
        departureZone = zone,
        arrivalZone = zone,
        holdsDeparture = holdsDeparture,
        holdsArrival = holdsArrival,
    )

    private fun gapRow(item: TimelineItem.GapItem) = row {
        SpineGap(item, newestOnTop = false, background = Color.Black, onClick = {})
    }

    @Test
    fun `a gap arriving at a place an import made names its origin aloud`() {
        val resolved = PlaceResolver.ResolvedStay(place = importedPlace(label = null), visitCount = 1, centroid = ORIGIN, radiusM = 150.0)
        gapRow(gapItem(start = noon, end = noon + HOUR).copy(toPlace = resolved))

        compose.onNodeWithContentDescription(context.getString(R.string.common_origin_google_timeline))
            .assertIsDisplayed()
    }

    private fun resolved(label: String) =
        PlaceResolver.ResolvedStay(place = place(label), visitCount = 1, centroid = ORIGIN, radiusM = 150.0)

    @Test
    fun `a gap holding both ends states how long it ran, each time beside its place`() {
        gapRow(gapItem(start = noon, end = noon + HOUR).copy(fromPlace = resolved("Left"), toPlace = resolved("Right")))

        compose.onNodeWithText(durationOf(HOUR)).assertIsDisplayed()
        compose.onNodeWithText(clock.time(noon, zone)).assertIsDisplayed()
        compose.onNodeWithText(clock.time(noon + HOUR, zone)).assertIsDisplayed()
    }

    @Test
    fun `a gap with a fix on both sides states how far apart they are`() {
        val to = Coordinate(lat = ORIGIN.lat + 0.05, lon = ORIGIN.lon)
        val item = gapItem(start = noon, end = noon + HOUR)
        gapRow(item.copy(gap = item.gap.copy(from = StayDeriver.Gap.Side(ORIGIN, clusterId = 0), to = StayDeriver.Gap.Side(to, clusterId = 1))))

        val apart = measures().distance(AndroidDistance.meters(ORIGIN.lat, ORIGIN.lon, to.lat, to.lon))
        compose.onNodeWithText("${durationOf(HOUR)} · $apart").assertIsDisplayed()
    }

    @Test
    fun `a gap holding only its arrival states that time alone`() {
        gapRow(gapItem(start = noon, end = noon + HOUR, holdsDeparture = false).copy(toPlace = resolved("Right")))

        compose.onNodeWithText(clock.time(noon + HOUR, zone)).assertIsDisplayed()
        compose.onNodeWithText(clock.time(noon, zone)).assertDoesNotExist()
        compose.onNodeWithText(durationOf(HOUR)).assertDoesNotExist()
    }

    @Test
    fun `a gap holding only its departure states that time alone`() {
        gapRow(gapItem(start = noon, end = noon + HOUR, holdsArrival = false).copy(fromPlace = resolved("Left")))

        compose.onNodeWithText(clock.time(noon, zone)).assertIsDisplayed()
        compose.onNodeWithText(clock.time(noon + HOUR, zone)).assertDoesNotExist()
        compose.onNodeWithText(durationOf(HOUR)).assertDoesNotExist()
    }

    // --- The place before the first track --------------------------------------

    @Test
    fun `the place before the first track names it and when it was left`() {
        val item = TimelineItem.HeadItem(StayDeriver.Head(beforeTrackId = 1, end = noon, clusterId = 0), resolved("Home"), zone)
        row { SpineHead(item, newestOnTop = false, background = Color.Black) }

        compose.onNodeWithText("Home").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.timeline_stay_until_gutter, clock.time(noon, zone))).assertIsDisplayed()
    }

    // --- Day headers ---------------------------------------------------------

    /** As tall as [short] when given [wrapsBelow] or more, else [tall], intrinsics included. */
    @Composable
    private fun WidthWrappedBox(wrapsBelow: Dp, tall: Dp, short: Dp, modifier: Modifier) {
        val policy = object : MeasurePolicy {
            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult =
                layout(constraints.maxWidth, heightAt(constraints.maxWidth)) {}

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = heightAt(width)

            private fun Density.heightAt(width: Int) = (if (width >= wrapsBelow.roundToPx()) short else tall).roundToPx()
        }
        Layout({}, modifier, policy)
    }

    private fun awayDay(destinations: List<String>): AwayDay {
        val travel = TravelDeriver.Travel(
            firstNight = DAY,
            lastNight = DAY.plusDays(9),
            firstNightAt = midnight,
            lastNightAt = midnight,
            leftHomeAt = null,
            reachedHomeAt = null,
            windowStart = midnight,
            windowEnd = midnight,
            clusterStayMs = emptyMap(),
        )
        val summary = TravelNaming.Summary(travel, destinations, emptySet(), emptySet(), emptyMap())
        return AwayDay(summary, ordinal = 9, dayCount = 10)
    }

    private fun dayOf(away: AwayDay) = context.getString(R.string.timeline_away_day_of, away.ordinal, away.dayCount)

    private fun dayTrips() = listOf(ActivityType.WALKING to 2 * HOUR, ActivityType.DRIVING to 3 * HOUR, ActivityType.CYCLING to HOUR)
        .mapIndexed { i, (activity, length) ->
            TimelineItem.TrackItem(trackSummary(i + 1L, activity.name, noon + i * 4 * HOUR, noon + i * 4 * HOUR + length, 5_000.0))
        }

    private fun dayHeaderIn(
        items: List<TimelineItem>,
        away: AwayDay? = null,
        width: Dp = 400.dp,
        onOpenJourney: (TravelNaming.Summary) -> Unit = {},
    ) = row {
        Box(Modifier.width(width)) {
            Column {
                DayHeader(DATE_LABEL, items.trackParts()) {}
                DaySummary(away, items, onOpenJourney)
            }
        }
    }

    @Test fun `a day header's line holds each figure's time, longest first`() {
        dayHeaderIn(dayTrips())

        val times = listOf(3 * HOUR, 2 * HOUR, HOUR).map { compose.onNodeWithText(durationOf(it)).getBoundsInRoot().left }
        assertEquals(times.sorted(), times)
    }

    @Test fun `a tap on a day's line shows each trip's distance, and a second tap hides it`() {
        dayHeaderIn(dayTrips())
        val longest = durationOf(3 * HOUR)

        compose.onNodeWithText(longest).performClick()
        compose.onNodeWithText(longest).assertDoesNotExist()
        compose.onNodeWithText("· $longest", substring = true).assertIsDisplayed()

        compose.onNodeWithText("· $longest", substring = true).performClick()
        compose.onNodeWithText(longest).assertIsDisplayed()
    }

    @Test fun `an opened day's figures keep the pill's rounded ends`() {
        dayHeaderIn(dayTrips())
        val longest = durationOf(3 * HOUR)

        compose.onNodeWithText(longest).performClick()

        compose.onNodeWithText("· $longest", substring = true).assert(SemanticsMatcher.expectValue(SemanticsProperties.Shape, CircleShape))
    }

    @Test fun `a pill's content clears its rounded ends at the height it wraps to inside them`() {
        row {
            Box(Modifier.width(300.dp).pillPadding(start = 12.dp, end = 8.dp, vertical = 8.dp)) {
                WidthWrappedBox(wrapsBelow = 276.dp, tall = 200.dp, short = 80.dp, Modifier.testTag("content"))
            }
        }

        val content = compose.onNodeWithTag("content").getBoundsInRoot()
        val pillHeight = (content.bottom - content.top + 16.dp).value
        assertTrue(content.left.value >= pillContentInset(pillHeight, 8f))
    }

    @Test fun `an opened day's figures keep their own width, centered`() {
        dayHeaderIn(dayTrips())
        val longest = durationOf(3 * HOUR)

        compose.onNodeWithText(longest).performClick()

        val row = compose.onRoot().getBoundsInRoot().right
        val card = compose.onNodeWithText("· $longest", substring = true).getBoundsInRoot()
        assertTrue(card.right - card.left < row - 16.dp * 2)
        assertEquals(card.left.value, (row - card.right).value, 1f)
    }

    @Test fun `a journey day's pill reads which day of the journey this is, without the journey's names`() {
        val away = awayDay(listOf("Seaside", "Hill town"))

        dayHeaderIn(emptyList(), away)

        compose.onNodeWithText(dayOf(away)).assertIsDisplayed()
        compose.onNodeWithText("Seaside", substring = true).assertDoesNotExist()
    }

    @Test fun `a journey day's pill leads the figures on their row`() {
        val away = awayDay(listOf("Seaside"))

        dayHeaderIn(dayTrips(), away)

        val pill = compose.onNodeWithText(dayOf(away)).getBoundsInRoot()
        val figure = compose.onNodeWithText(durationOf(3 * HOUR)).getBoundsInRoot()
        assertTrue(pill.right <= figure.left)
        assertTrue(pill.top < figure.bottom && figure.top < pill.bottom)
    }

    @Test fun `a journey day's line keeps beside the pill the figures that fit there whole`() {
        val away = awayDay(listOf("Seaside"))

        dayHeaderIn(dayTrips(), away, width = 220.dp)

        val pill = compose.onNodeWithText(dayOf(away)).getBoundsInRoot()
        val longest = compose.onNodeWithText(durationOf(3 * HOUR), useUnmergedTree = true).getBoundsInRoot()
        assertTrue(longest.top < pill.bottom)
        compose.onNodeWithText(durationOf(HOUR), useUnmergedTree = true).assertIsNotDisplayed()
    }

    @Test fun `a journey day's figures open onto their own line under the pill`() {
        val away = awayDay(listOf("Seaside"))
        val longest = durationOf(3 * HOUR)

        dayHeaderIn(dayTrips(), away)
        compose.onNodeWithText(longest).performClick()

        val pill = compose.onNodeWithText(dayOf(away)).getBoundsInRoot()
        val figure = compose.onNodeWithText("· $longest", substring = true).getBoundsInRoot()
        assertTrue(pill.bottom <= figure.top)
    }

    @Test fun `a tap on a journey day's pill opens its journey`() {
        val away = awayDay(listOf("Seaside"))
        var opened: TravelNaming.Summary? = null

        dayHeaderIn(dayTrips(), away, onOpenJourney = { opened = it })
        compose.onNodeWithText(dayOf(away)).performClick()

        assertEquals(away.summary, opened)
    }

    @Test fun `a journey day's header leads with the date and the pill follows`() {
        val away = awayDay(listOf("Seaside"))

        dayHeaderIn(emptyList(), away)

        val date = compose.onNodeWithText(DATE_LABEL).getBoundsInRoot()
        val pill = compose.onNodeWithText(dayOf(away)).getBoundsInRoot()
        assertTrue(date.bottom <= pill.top)
    }

    // --- The translation actually reaching a row -----------------------------

    @Test
    @Config(qualifiers = "pt")
    fun `a stay row renders Portuguese, not the English fallback`() {
        val stayed = translated(R.string.timeline_stayed)

        stayRow(stayItem(start = noon, end = noon + HOUR))

        compose.onNodeWithText(stayed).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "pt")
    fun `a track row names its activity in Portuguese`() {
        val cycling = translated(R.string.activity_cycling)

        trackRow(ActivityType.CYCLING)

        compose.onNodeWithText(cycling, substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "pt")
    fun `a journey pill reads its day in Portuguese`() {
        val away = awayDay(emptyList())
        val day = translated(R.string.timeline_away_day_of).format(away.ordinal, away.dayCount)

        dayHeaderIn(emptyList(), away)

        compose.onNodeWithText(day).assertIsDisplayed()
    }

    private fun importedPlace(label: String?) = place(label).copy(source = PlaceOrigin.GOOGLE_TIMELINE.code)

    private fun place(label: String?) = Place(
        id = 1,
        label = label,
        lat = ORIGIN.lat,
        lon = ORIGIN.lon,
        createdAt = 0,
        radiusM = 60.0,
    )

    /**
     * The fixture day's bounds **in the rows' own zone**, so a row's clock text reads as the day it
     * covers wherever the test host is set. Hardcoded epoch millis would drift off the hour on any
     * machine not running UTC; which bounds a row holds is stamped, not read off these.
     */
    private val midnight: Long get() = DAY.atStartOfDay(zone).toInstant().toEpochMilli()

    private val noon: Long get() = midnight + 12 * HOUR

    private val midnightNext: Long get() = DAY.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /** A span as the row spells it, from the same ladder the row reads. */
    private fun durationOf(ms: Long) = formatDurationMs(ms, durationSymbols(context))

    private companion object {
        /** The neutral fixture origin the rest of the suite uses; no real coordinate ships here. */
        val ORIGIN = Coordinate(lat = 1.0, lon = -2.0)

        val SHAPE = RoundedCornerShape(12.dp)
        val MERGE_PLAN = TrackMerge.Plan(earlierId = 1, laterId = 2)

        /** The Timeline list's own. */
        val LOOK = SpineLook(Color.Black, newestOnTop = true, swipes = true)
        val PT: Locale = Locale.forLanguageTag("pt")

        /** Any ordinary day; nothing here turns on which, only that it is whole in the row's zone. */
        val DAY: LocalDate = LocalDate.of(2021, 3, 4)

        /** A day header's date as the caller formats it; the header only places it. */
        const val DATE_LABEL = "4 March 2021"

        const val HOUR = 3_600_000L
    }
}
