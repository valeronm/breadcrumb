package io.github.valeronm.breadcrumb.ui.timeline

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.format.durationSymbols
import io.github.valeronm.breadcrumb.ui.format.formatDurationMs
import io.github.valeronm.breadcrumb.ui.format.readerClockOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class SpineRowsTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val zone: ZoneId get() = timelineZone()

    private var opened: Long? = null
    private var openedWhole: Long? = null

    private val actions = TimelineRowActions(
        onOpen = { opened = it },
        onOpenTrip = { openedWhole = it },
        onDelete = {},
        onReplay = null,
        onShowStay = {},
        onMerge = {},
        onHide = {},
        onOpenStay = {},
        onOpenGap = {},
    )

    private fun entry(item: TimelineItem, look: SpineLook) {
        compose.setContent { AppTestTheme { SpineEntry(item, look, actions) } }
    }

    /** Read unmerged: a row that opens as one merges its discs into a single node. */
    private fun discs() = compose.onAllNodesWithContentDescription(context.getString(R.string.place_stay), useUnmergedTree = true)

    private fun described(id: Int) = compose.onAllNodesWithContentDescription(context.getString(id))

    @Test
    fun `a stay the swipe hides offers the hide, not the merge`() {
        entry(stay("Café").copy(swipe = StaySwipe.Hide(HiddenStay(beforeId = 1, afterId = 2))), SWIPED)

        described(R.string.timeline_hide_stay).assertCountEquals(1)
        described(R.string.timeline_merge).assertCountEquals(0)
    }

    @Test
    fun `a stay the swipe merges offers the merge, not the hide`() {
        entry(stay("Café").copy(swipe = StaySwipe.Merge(MERGE_PLAN)), SWIPED)

        described(R.string.timeline_merge).assertCountEquals(1)
        described(R.string.timeline_hide_stay).assertCountEquals(0)
    }

    @Test
    fun `a trip offers its delete under a swipe`() {
        entry(TimelineItem.TrackItem(Trip(part(1, ActivityType.DRIVING, noon))), SWIPED)

        described(R.string.common_delete).assertCountEquals(1)
    }

    @Test
    fun `a gap two tracks can close offers the merge under a swipe`() {
        entry(gap().copy(merge = MERGE_PLAN), SWIPED)

        described(R.string.timeline_merge).assertCountEquals(1)
    }

    @Test
    fun `a trip of several parts unfolds them in place of its row, each opening as its own track`() {
        entry(chained(), SpineLook(Color.Black))
        compose.onAllNodesWithText(durationOf(LAST_PART_MS)).assertCountEquals(0)
        compose.onNodeWithText(durationOf(WHOLE_MS)).assertExists()

        described(R.string.timeline_show_parts)[0].performClick()

        compose.onAllNodesWithText(durationOf(WHOLE_MS)).assertCountEquals(0)
        described(R.string.timeline_show_parts).assertCountEquals(0)
        compose.onNodeWithText(durationOf(LAST_PART_MS)).performClick()
        assertEquals(LAST_PART_ID, opened)
        assertEquals(null, openedWhole)
    }

    @Test
    fun `an unfolded trip holds a fold mark where each two of its parts meet, any of them folding it back`() {
        entry(chained(), SpineLook(Color.Black))
        described(R.string.timeline_show_parts)[0].performClick()

        val marks = described(R.string.timeline_hide_parts)
        marks.assertCountEquals(2)
        val first = compose.onNodeWithText(durationOf(FIRST_PART_MS), useUnmergedTree = true).getBoundsInRoot()
        val second = compose.onNodeWithText(durationOf(2 * HOUR), useUnmergedTree = true).getBoundsInRoot()
        val mark = marks[0].getBoundsInRoot()
        val middle = (mark.top + mark.bottom) / 2
        assertTrue("the mark at $middle sits between ${first.bottom} and ${second.top}", middle in first.bottom..second.top)

        marks[1].performClick()

        compose.onNodeWithText(durationOf(WHOLE_MS)).assertExists()
        compose.onAllNodesWithText(durationOf(LAST_PART_MS)).assertCountEquals(0)
        described(R.string.timeline_hide_parts).assertCountEquals(0)
    }

    @Test
    fun `read newest first, a trip's later part sits above its earlier one`() {
        entry(chained(), SpineLook(Color.Black, newestOnTop = true))

        described(R.string.timeline_show_parts)[0].performClick()

        val last = compose.onNodeWithText(durationOf(LAST_PART_MS), useUnmergedTree = true).getBoundsInRoot()
        val first = compose.onNodeWithText(durationOf(FIRST_PART_MS), useUnmergedTree = true).getBoundsInRoot()
        assertTrue("the later part at ${last.top} sits above the earlier one at ${first.top}", last.top < first.top)
    }

    @Test
    fun `a time on another clock stacks its shift under it`() {
        val clock = readerClockOf(context)
        val abroad = ZoneOffset.ofTotalSeconds(zone.rules.getOffset(Instant.ofEpochMilli(noon)).totalSeconds + 2 * 3600)
        entry(stay("Café").copy(zone = abroad), SpineLook(Color.Black))

        val shift = checkNotNull(zoneShiftLabel(noon, abroad, zone, clock.shiftHourSymbol))
        compose.onNodeWithText("${clock.time(noon, abroad)}\n$shift", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a gap wears the disc of the place at each end it holds`() {
        entry(gap().copy(fromPlace = resolved("Left"), toPlace = resolved("Right")), SpineLook(Color.Black))

        discs().assertCountEquals(2)
    }

    @Test
    fun `a gap end no place holds wears no disc`() {
        entry(gap().copy(fromPlace = resolved("Left")), SpineLook(Color.Black))

        discs().assertCountEquals(1)
    }

    @Test
    fun `read newest first, a gap names its arrival above its departure`() {
        entry(gap().copy(fromPlace = resolved("Left"), toPlace = resolved("Right")), SpineLook(Color.Black, newestOnTop = true))

        val left = compose.onNodeWithText("Left", useUnmergedTree = true).getBoundsInRoot()
        val right = compose.onNodeWithText("Right", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("the arrival at ${right.top} sits above the departure at ${left.top}", right.top < left.top)
    }

    @Test
    fun `read morning first, a gap names its departure above its arrival`() {
        entry(gap().copy(fromPlace = resolved("Left"), toPlace = resolved("Right")), SpineLook(Color.Black))

        val left = compose.onNodeWithText("Left", useUnmergedTree = true).getBoundsInRoot()
        val right = compose.onNodeWithText("Right", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("the departure at ${left.top} sits above the arrival at ${right.top}", left.top < right.top)
    }

    @Test
    fun `read newest first, the stay hidden after a trip is offered above it`() {
        val hidden = HiddenStay(beforeId = 1, afterId = 2)
        entry(
            TimelineItem.TrackItem(Trip(part(1, ActivityType.DRIVING, noon)), hiddenStayAfter = hidden),
            SpineLook(Color.Black, newestOnTop = true),
        )

        val mark = compose.onNodeWithContentDescription(context.getString(R.string.timeline_show_hidden_stay)).getBoundsInRoot()
        val trip = compose.onNodeWithText(durationOf(HOUR), useUnmergedTree = true).getBoundsInRoot()
        assertTrue("the mark ${mark.bottom} sits above the trip's text ${trip.top}", mark.bottom <= trip.top)
    }

    private fun stay(label: String) = TimelineItem.StayItem(
        stay = StayDeriver.Stay(start = noon, end = noon + HOUR, afterTrackId = noon, clusterId = 0),
        place = resolved(label),
        zone = zone,
        holdsStart = true,
        holdsEnd = true,
    )

    private fun part(id: Long, activity: ActivityType, start: Long, lastsMs: Long = HOUR) = TrackSummary(
        id = id,
        activityType = activity.name,
        startedAt = start,
        endedAt = start + lastsMs,
        distanceMeters = 5_000.0,
        pointCount = 100,
        ignoredCount = 0,
        source = TrackOrigin.RECORDED.code,
        startPlaceId = null,
        endPlaceId = null,
        hidesStayBefore = false,
        hidesStayAfter = false,
    )

    private fun chained() = TimelineItem.TrackItem(
        Trip(
            listOf(
                part(1, ActivityType.DRIVING, noon, lastsMs = FIRST_PART_MS),
                part(2, ActivityType.DRIVING, noon + FIRST_PART_MS, lastsMs = 2 * HOUR),
                part(LAST_PART_ID, ActivityType.DRIVING, noon + 3 * HOUR, lastsMs = LAST_PART_MS),
            ),
        ),
    )

    private fun gap() = TimelineItem.GapItem(
        gap = StayDeriver.Gap(start = noon, end = noon + HOUR, afterTrackId = 9),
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

    private val noon: Long get() = DAY.atStartOfDay(zone).toInstant().toEpochMilli() + 12 * HOUR

    private fun durationOf(ms: Long) = formatDurationMs(ms, durationSymbols(context))

    private companion object {
        val SWIPED = SpineLook(Color.Black, swipes = true)
        val MERGE_PLAN = TrackMerge.Plan(earlierId = 1, laterId = 2)
        val ORIGIN = Coordinate(lat = 1.0, lon = -2.0)
        val DAY: LocalDate = LocalDate.of(2021, 3, 4)
        const val HOUR = 3_600_000L
        const val LAST_PART_ID = 3L
        const val FIRST_PART_MS = HOUR / 4
        const val LAST_PART_MS = HOUR / 2
        const val WHOLE_MS = 3 * HOUR + LAST_PART_MS
    }
}
