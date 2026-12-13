package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.places.PlaceResolver
import io.github.valeronm.breadcrumb.domain.timeline.HiddenStay
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.StaySwipe
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.format.ReaderClock
import io.github.valeronm.breadcrumb.ui.format.durationSymbols
import io.github.valeronm.breadcrumb.ui.format.formatDurationMs
import io.github.valeronm.breadcrumb.ui.format.readerClockOf
import io.github.valeronm.breadcrumb.ui.timeline.StayBounds
import io.github.valeronm.breadcrumb.ui.timeline.TimelineRowActions
import io.github.valeronm.breadcrumb.ui.timeline.stayBounds
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class DaySpineTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val zone: ZoneId get() = timelineZone()

    private val clock: ReaderClock = readerClockOf(ApplicationProvider.getApplicationContext())

    private var opened: Long? = null
    private var openedWhole: Long? = null
    private var openedGap: Long? = null
    private var shownStay: HiddenStay? = null

    private val actions = TimelineRowActions(
        onOpen = { opened = it },
        onOpenTrip = { openedWhole = it },
        onDelete = {},
        onReplay = null,
        onShowStay = { shownStay = it },
        onMerge = {},
        onHide = {},
        onOpenStay = {},
        onOpenGap = { openedGap = it },
    )

    private fun spine(newestFirst: List<TimelineItem>, anchoredAtEnd: Boolean = false) {
        compose.setContent {
            AppTestTheme { DaySpine(newestFirst, anchoredAtEnd, actions, endPadding = 16.dp, background = Color.Black) }
        }
    }

    @Test
    fun `the day reads morning at the top, opened at its start`() {
        spine(listOf(stay(noon + 2 * HOUR, noon + 3 * HOUR, "Later"), trip(noon + HOUR), stay(noon, noon + HOUR, "Earlier")))

        assertMorningOnTop()
    }

    @Test
    fun `the day reads morning at the top, opened at its end`() {
        spine(
            listOf(stay(noon + 2 * HOUR, noon + 3 * HOUR, "Later"), trip(noon + HOUR), stay(noon, noon + HOUR, "Earlier")),
            anchoredAtEnd = true,
        )

        assertMorningOnTop()
    }

    private fun assertMorningOnTop() {
        val earlier = compose.onNodeWithText("Earlier").getBoundsInRoot().top
        val later = compose.onNodeWithText("Later").getBoundsInRoot().top
        assertTrue("the earlier stay sits above the later one", earlier < later)
    }

    @Test
    fun `a day scrolled to its end keeps it in view as its sheet shrinks`() {
        var height by mutableStateOf(600.dp)
        val stays = (0 until 30).map { stay(midnight + it * HOUR / 2, midnight + it * HOUR / 2 + HOUR / 4, "Stay $it") }
        compose.setContent {
            AppTestTheme {
                Box(Modifier.height(height)) {
                    DaySpine(stays.asReversed(), anchoredAtEnd = false, actions, endPadding = 16.dp, background = Color.Black)
                }
            }
        }
        compose.onNode(hasScrollAction()).performScrollToIndex(stays.lastIndex)
        val end = compose.onNodeWithText("Stay 29").getBoundsInRoot().bottom - compose.onNode(hasScrollAction()).getBoundsInRoot().bottom

        height = 300.dp
        compose.waitForIdle()

        val shrunk = compose.onNodeWithText("Stay 29").getBoundsInRoot().bottom - compose.onNode(hasScrollAction()).getBoundsInRoot().bottom
        assertEquals(end, shrunk)
    }

    @Test
    fun `a day's summary scrolls away with its rows`() {
        val stays = (0 until 30).map { stay(midnight + it * HOUR / 2, midnight + it * HOUR / 2 + HOUR / 4, "Stay $it") }
        compose.setContent {
            AppTestTheme {
                Box(Modifier.height(300.dp)) {
                    DaySpine(stays.asReversed(), anchoredAtEnd = false, actions, endPadding = 16.dp, background = Color.Black) {
                        Text("Summary")
                    }
                }
            }
        }
        compose.onNodeWithText("Summary").assertIsDisplayed()

        compose.onNode(hasScrollAction()).performScrollToIndex(stays.size)

        val top = compose.onNode(hasScrollAction()).getBoundsInRoot().top
        assertTrue(compose.onAllNodesWithText("Summary").fetchSemanticsNodes().all { it.boundsInRoot.bottom <= top.value })
    }

    @Test
    fun `a short day opened at its end reads from the top, under its summary`() {
        compose.setContent {
            AppTestTheme {
                Box(Modifier.height(600.dp)) {
                    DaySpine(
                        listOf(stay(noon + 2 * HOUR, noon + 3 * HOUR, "Later"), trip(noon + HOUR), stay(noon, noon + HOUR, "Earlier")),
                        anchoredAtEnd = true,
                        actions,
                        endPadding = 16.dp,
                        background = Color.Black,
                    ) { Text("Summary") }
                }
            }
        }

        val list = compose.onNode(hasScrollAction()).getBoundsInRoot()
        val summary = compose.onNodeWithText("Summary").getBoundsInRoot()
        val earlier = compose.onNodeWithText("Earlier").getBoundsInRoot()
        assertEquals(list.top.value, summary.top.value, 1f)
        assertTrue(summary.bottom <= earlier.top)
        assertTrue(compose.onNodeWithText("Later").getBoundsInRoot().bottom < compose.onRoot().getBoundsInRoot().bottom - 100.dp)
    }

    @Test
    fun `the open end follows the day's last row, opened at its start`() {
        assertOpenEndLast(anchoredAtEnd = false)
    }

    @Test
    fun `the open end follows the day's last row, opened at its end`() {
        assertOpenEndLast(anchoredAtEnd = true)
    }

    private fun assertOpenEndLast(anchoredAtEnd: Boolean) {
        compose.setContent {
            AppTestTheme {
                DaySpine(
                    listOf(stay(noon + 2 * HOUR, null, "Later"), trip(noon + HOUR), stay(noon, noon + HOUR, "Earlier")),
                    anchoredAtEnd,
                    actions,
                    endPadding = 16.dp,
                    background = Color.Black,
                    openEnd = { Text("Open end") },
                )
            }
        }

        val later = compose.onNodeWithText("Later").getBoundsInRoot()
        val end = compose.onNodeWithText("Open end").getBoundsInRoot()
        assertTrue("the open end ${end.top} sits below the last row ${later.bottom}", end.top >= later.bottom)
    }

    @Test
    fun `a stay stamps its start beside it and states how long it lasted`() {
        spine(listOf(stay(noon, noon + HOUR, "Café")))

        compose.onNodeWithText(clock.time(noon, zone)).assertIsDisplayed()
        compose.onNodeWithText(durationOf(HOUR), substring = true).assertIsDisplayed()
        compose.onNodeWithText(clock.time(noon + HOUR, zone), substring = true).assertDoesNotExist()
    }

    @Test
    fun `a stay the day cut at its start stamps its end, worded, where a start would be`() {
        spine(listOf(stay(midnight, noon, "Home", holdsStart = false)))

        compose.onNodeWithText(context.getString(R.string.timeline_stay_until_gutter, clock.time(noon, zone))).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.timeline_stay_until, clock.time(noon, zone)), substring = true).assertDoesNotExist()
        compose.onNodeWithText(clock.time(midnight, zone)).assertDoesNotExist()
    }

    /** [statedTime] is exhaustive: a case added later does not compile here until it says what the gutter shows. */
    @Test
    fun `every stay case states its time in the gutter`() {
        val stays = listOf(
            stay(midnight - DAY_MS, midnight, "All day", holdsStart = false, holdsEnd = false),
            stay(midnight, midnight + HOUR, "Until", holdsStart = false),
            stay(midnight + 3 * HOUR, midnight + 4 * HOUR, "Between"),
            stay(midnight + 5 * HOUR, midnight + 5 * HOUR + 20_000, "At"),
            stay(midnight + 7 * HOUR, midnight + DAY_MS, "From", holdsEnd = false),
            stay(midnight + 9 * HOUR, null, "Since"),
        )
        spine(stays.asReversed())

        for (item in stays) {
            val bounds = stayBounds(item.stay.start, item.stay.end, item.holdsStart, item.holdsEnd)
            compose.onNodeWithText(statedTime(bounds)).assertExists()
        }
    }

    private fun statedTime(bounds: StayBounds): String = when (bounds) {
        StayBounds.AllDay -> context.getString(R.string.timeline_all_day_gutter)
        is StayBounds.Until -> context.getString(R.string.timeline_stay_until_gutter, clock.time(bounds.end, zone))
        is StayBounds.From -> clock.time(bounds.start, zone)
        is StayBounds.Since -> clock.time(bounds.start, zone)
        is StayBounds.At -> clock.time(bounds.moment, zone)
        is StayBounds.Between -> clock.time(bounds.start, zone)
    }

    @Test
    fun `a trip leads with its activity, stamps no start and opens on a tap`() {
        spine(listOf(trip(noon)))

        compose.onNodeWithText(context.getString(R.string.activity_driving), substring = true).performClick()
        compose.onNodeWithText(clock.time(noon, zone), substring = true).assertDoesNotExist()
        assertEquals(TRIP_ID, opened)
    }

    @Test
    fun `each trip row opens the selection the trip pages hold for it`() {
        val part = tripOf(noon + 2 * HOUR).main.copy(id = TRIP_ID + 1, activityType = ActivityType.WALKING.name)
        val chain = Trip(listOf(part, part.copy(id = TRIP_ID + 2, startedAt = part.endedAt!!, endedAt = part.endedAt + HOUR)))
        val rows = listOf(TimelineItem.TrackItem(chain), trip(noon))
        val pages = tripPages(mapOf(DAY to rows)).map { it.selection }
        spine(rows)

        compose.onNodeWithText(context.getString(R.string.activity_driving), substring = true).performClick()
        compose.onNodeWithText(context.getString(R.string.activity_walking), substring = true).performClick()

        assertEquals(pages, listOf(TripSelection(opened!!, whole = false), TripSelection(openedWhole!!, whole = true)))
    }

    @Test
    fun `a trip leaves its origin to its page`() {
        spine(listOf(TimelineItem.TrackItem(tripOf(noon, TrackOrigin.MANUAL))))

        compose.onNodeWithContentDescription(context.getString(R.string.common_origin_entered_by_hand))
            .assertDoesNotExist()
    }

    @Test
    fun `no row offers an action under a swipe`() {
        val hideable = stay(noon, noon + HOUR, "Café").copy(swipe = StaySwipe.Hide(HiddenStay(TRIP_ID, TRIP_ID + 1)))
        spine(listOf(trip(noon + HOUR), hideable))

        compose.onNodeWithContentDescription(context.getString(R.string.common_delete)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.timeline_hide_stay)).assertDoesNotExist()
    }

    @Test
    fun `a trip a hidden stay follows offers to show it`() {
        val hidden = HiddenStay(beforeId = TRIP_ID, afterId = TRIP_ID + 1)
        spine(listOf(TimelineItem.TrackItem(tripOf(noon), hiddenStayAfter = hidden)))

        compose.onNodeWithContentDescription(context.getString(R.string.timeline_show_hidden_stay)).performClick()

        assertEquals(hidden, shownStay)
    }

    @Test
    fun `a hidden stay sits between its trip and the row after, opened at the start`() {
        assertHiddenStayBetween(anchoredAtEnd = false)
    }

    @Test
    fun `a hidden stay sits between its trip and the row after, opened at the end`() {
        assertHiddenStayBetween(anchoredAtEnd = true)
    }

    private fun assertHiddenStayBetween(anchoredAtEnd: Boolean) {
        val hidden = HiddenStay(beforeId = TRIP_ID, afterId = TRIP_ID + 1)
        spine(
            listOf(stay(noon + 2 * HOUR, null, "Later"), TimelineItem.TrackItem(tripOf(noon), hiddenStayAfter = hidden)),
            anchoredAtEnd,
        )

        val trip = compose.onNodeWithText(durationOf(HOUR)).getBoundsInRoot()
        val mark = compose.onNodeWithContentDescription(context.getString(R.string.timeline_show_hidden_stay))
            .getBoundsInRoot()
        val later = compose.onNodeWithText("Later").getBoundsInRoot()
        assertTrue("the mark ${mark.top} clears the trip's text ${trip.bottom}", mark.top >= trip.bottom)
        assertTrue("the mark ${mark.bottom} clears the next row's text ${later.top}", mark.bottom <= later.top)
    }

    @Test
    fun `a gap names the places at both its ends, says how long it ran and opens as one`() {
        spine(listOf(gap(noon, noon + HOUR).copy(fromPlace = resolved("Left"), toPlace = resolved("Right"))))

        compose.onNodeWithText("Left").assertIsDisplayed()
        compose.onNodeWithText("Right").assertIsDisplayed()
        compose.onNodeWithText(durationOf(HOUR)).performClick()
        assertEquals(GAP_AFTER, openedGap)
    }

    private fun stay(
        start: Long,
        end: Long?,
        label: String,
        holdsStart: Boolean = true,
        holdsEnd: Boolean = true,
    ) = TimelineItem.StayItem(
        stay = StayDeriver.Stay(start = start, end = end, afterTrackId = start, clusterId = 0),
        place = resolved(label),
        zone = zone,
        holdsStart = holdsStart,
        holdsEnd = holdsEnd,
    )

    private fun tripOf(start: Long, origin: TrackOrigin = TrackOrigin.RECORDED) = Trip(
        TrackSummary(
            id = TRIP_ID,
            activityType = ActivityType.DRIVING.name,
            startedAt = start,
            endedAt = start + HOUR,
            distanceMeters = 5_000.0,
            pointCount = 100,
            ignoredCount = 0,
            source = origin.code,
            startPlaceId = null,
            endPlaceId = null,
            hidesStayBefore = false,
            hidesStayAfter = false,
        ),
    )

    private fun trip(start: Long) = TimelineItem.TrackItem(tripOf(start))

    private fun gap(start: Long, end: Long) = TimelineItem.GapItem(
        gap = StayDeriver.Gap(start = start, end = end, afterTrackId = GAP_AFTER),
        departureZone = zone,
        arrivalZone = zone,
        holdsDeparture = true,
        holdsArrival = true,
    )

    private fun resolved(label: String) = PlaceResolver.ResolvedStay(
        place = Place(id = 1, label = label, lat = ORIGIN.lat, lon = ORIGIN.lon, createdAt = 0, radiusM = 60.0),
        visitCount = 1,
        centroid = ORIGIN,
        radiusM = 150.0,
    )

    private val midnight: Long get() = DAY.atStartOfDay(zone).toInstant().toEpochMilli()

    private val noon: Long get() = midnight + 12 * HOUR

    private fun durationOf(ms: Long) = formatDurationMs(ms, durationSymbols(context))

    private companion object {
        val ORIGIN = Coordinate(lat = 1.0, lon = -2.0)
        val DAY: LocalDate = LocalDate.of(2021, 3, 4)
        const val HOUR = 3_600_000L
        val DAY_MS = TimeUnit.DAYS.toMillis(1)
        const val TRIP_ID = 7L
        const val GAP_AFTER = 9L
    }
}
