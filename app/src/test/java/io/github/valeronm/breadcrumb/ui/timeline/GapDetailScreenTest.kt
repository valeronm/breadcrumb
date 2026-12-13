package io.github.valeronm.breadcrumb.ui.timeline

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.OnlineRouting
import io.github.valeronm.breadcrumb.data.db.Place
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.places.TripPlaces
import io.github.valeronm.breadcrumb.domain.timeline.GapDiagnosis
import io.github.valeronm.breadcrumb.domain.timeline.StayDeriver
import io.github.valeronm.breadcrumb.domain.timeline.TimelineItem
import io.github.valeronm.breadcrumb.domain.tracks.ManualPath
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.SheetSlots
import io.github.valeronm.breadcrumb.ui.format.durationText
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.format.rememberDayLabel
import io.github.valeronm.breadcrumb.ui.format.timeText
import io.github.valeronm.breadcrumb.ui.format.toLocalDate
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures.HOUR
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures.detail
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures.noon
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures.verdict
import io.github.valeronm.breadcrumb.ui.trackRowTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class GapDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val zone: ZoneId get() = timelineZone()

    private fun screen(content: @Composable () -> Unit) {
        compose.setContent { AppTestTheme(content) }
    }

    // --- Days ------------------------------------------------------------------

    @Test
    fun `a gap across midnight states both its days`() {
        val start = noon(zone)
        val overnight = detail(zone).let { it.copy(gap = it.gap.copy(end = start + TimeUnit.DAYS.toMillis(1))) }
        lateinit var expected: String
        screen {
            val dayLabel = rememberDayLabel()
            val first = start.toLocalDate(zone)
            expected = context.getString(R.string.gap_days, dayLabel(first), dayLabel(first.plusDays(1)))
            Text(gapDays(overnight))
        }

        compose.onNodeWithText(expected).assertIsDisplayed()
    }

    // --- Suggestion ------------------------------------------------------------

    @Test
    fun `the suggestion's button names the suggested fix`() {
        screen { GapSuggestion(verdict(GapDiagnosis.Fix.MISSED_START, GapDiagnosis.Reason.PARKED_THEN_LEFT)) {} }

        compose.onNodeWithText(context.getString(R.string.gap_fix_missed_start)).assertIsDisplayed()
    }

    @Test
    fun `the suggestion's button reports the suggested fix`() {
        var picked: GapDiagnosis.Fix? = null
        screen { GapSuggestion(verdict(GapDiagnosis.Fix.MERGE, GapDiagnosis.Reason.DROPOUT)) { picked = it } }

        compose.onNodeWithText(context.getString(R.string.gap_fix_merge)).performClick()

        assertEquals(GapDiagnosis.Fix.MERGE, picked)
    }

    // --- Stayed where ----------------------------------------------------------

    private fun askAbout(
        d: GapDetail,
        onPick: (Place) -> Unit = {},
        onCancel: () -> Unit = {},
        alongside: @Composable () -> Unit = {},
    ) {
        val ask = gapAction(GapDiagnosis.Fix.STAYED_HERE, d) as StayedHereChoice.Ask
        screen {
            alongside()
            StayedHereQuestion(d, ask, onPick, onCancel)
        }
    }

    @Test
    fun `tapping an end takes the stay there`() {
        var picked: Place? = null
        askAbout(detail(zone), onPick = { picked = it })

        compose.onNodeWithText("Home").performClick()

        assertEquals("Home", picked?.label)
    }

    @Test
    fun `an end tapped twice is taken once`() {
        var picks = 0
        askAbout(detail(zone), onPick = { picks++ })

        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Home").performClick()

        assertEquals(1, picks)
    }

    @Test
    fun `each end says when the recorded trips met it`() {
        val d = detail(zone)
        lateinit var arrived: String
        lateinit var left: String
        askAbout(d) {
            arrived = context.getString(R.string.places_gap_arrived, timeText(d.gap.start, zone))
            left = context.getString(R.string.places_gap_left, timeText(d.gap.end, zone))
        }

        compose.onNodeWithText(arrived).assertIsDisplayed()
        compose.onNodeWithText(left).assertIsDisplayed()
    }

    @Test
    fun `the question asks where, and Cancel hands the page back`() {
        var cancelled = false
        askAbout(detail(zone), onCancel = { cancelled = true })

        compose.onNodeWithText(context.getString(R.string.gap_stayed_where)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()

        assertTrue(cancelled)
    }

    // --- Proposal --------------------------------------------------------------

    @Test
    fun `Cancel on a proposal hands the sheet back to the suggestion`() {
        val d = detail(zone)
        val proposal = GapDrafts.withRoad(
            GapDrafts.missedStart(d),
            OnlineRouting.Route(20 * 60_000L, emptyList()),
            d.gap.start,
        )!!
        val state = GapSheetState().apply { ask(GapDecision.Proposing(proposal)) }
        sheet(d, state)

        compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()

        compose.onNodeWithText(context.getString(d.verdict.suggested.labelRes())).assertIsDisplayed()
        assertEquals(null, state.decision)
    }

    // --- Sheet -----------------------------------------------------------------

    private fun sheet(
        d: GapDetail,
        state: GapSheetState = GapSheetState(),
        onFix: (GapDiagnosis.Fix) -> Unit = {},
        onClose: () -> Unit = {},
        onShowOnTimeline: ((StayDeriver.Gap) -> Unit)? = {},
        alongside: @Composable () -> Unit = {},
    ) {
        val actions = GapSheetActions(onFix = onFix, onSave = {}, onStayedHere = {}, onEdit = {})
        screen {
            alongside()
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GapPageRows(d, SheetSlots(Modifier, Modifier, 0.dp), state, actions, saving = false, onOpenPlace = {}, onClose = onClose, onShowOnTimeline = onShowOnTimeline)
            }
        }
    }

    @Test
    fun `the sheet heads the gap with its title and day, and closes from its header`() {
        var closed = false
        val d = detail(zone)
        lateinit var day: String
        sheet(d, onClose = { closed = true }) { day = gapDays(d) }

        compose.onNodeWithText(context.getString(R.string.gap_title)).assertIsDisplayed()
        compose.onNodeWithText(day).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.common_close)).performClick()
        assertTrue(closed)
    }

    @Test
    fun `the sheet shows the gap on the timeline from its own rows`() {
        val d = detail(zone)
        var shown: StayDeriver.Gap? = null
        sheet(d, onShowOnTimeline = { shown = it })

        compose.onNodeWithText(context.getString(R.string.common_show_on_timeline)).performScrollTo().performClick()

        assertEquals(d.gap, shown)
    }

    @Test
    fun `a sheet with nowhere to show the gap offers no timeline link`() {
        sheet(detail(zone), onShowOnTimeline = null)

        compose.onNodeWithText(context.getString(R.string.common_show_on_timeline)).assertDoesNotExist()
    }

    @Test
    fun `a proposal takes the suggestion's place on the sheet`() {
        val d = detail(zone)
        val proposal = GapDrafts.withRoad(GapDrafts.missedStart(d), OnlineRouting.Route(20 * 60_000L, emptyList()), d.gap.start)!!
        val state = GapSheetState().apply { ask(GapDecision.Proposing(proposal)) }
        sheet(d, state)

        compose.onNodeWithText(context.getString(R.string.common_save)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(d.verdict.suggested.labelRes())).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.common_show_on_timeline)).assertDoesNotExist()
    }

    @Test
    fun `the sheet draws the gap as the spine does, its ends joined by how long it lasted`() {
        val d = detail(zone)
        lateinit var lasted: String
        sheet(d) { lasted = durationText(GapFixtures.HOUR) }

        compose.onNodeWithText(d.fromPlace!!.name!!).assertIsDisplayed()
        compose.onNodeWithText("$lasted · ", substring = true).assertIsDisplayed()
        compose.onNodeWithText(d.toPlace!!.name!!).assertIsDisplayed()
    }

    @Test
    fun `a missed start joins the trip after it, so the sheet shows that whole trip and no arrival stay`() {
        val d = detail(zone)
        val proposal = GapDrafts.withRoad(GapDrafts.missedStart(d), OnlineRouting.Route(20 * 60_000L, emptyList()), d.gap.start)!!
        val state = GapSheetState().apply { ask(GapDecision.Proposing(proposal)) }
        lateinit var whole: String
        sheet(d, state) { whole = trackRowTitle(context.getString(ActivityType.DRIVING.labelRes), proposal.lengthM + d.after.distanceMeters) }

        compose.onNodeWithText(d.fromPlace!!.name!!).assertIsDisplayed()
        compose.onNodeWithText(whole).assertIsDisplayed()
        compose.onNodeWithText(d.toPlace!!.name!!).assertDoesNotExist()
    }

    @Test
    fun `the sheet shows the trips either side of the gap as the timeline does`() {
        val d = detail(zone)
        lateinit var title: String
        sheet(d) { title = trackRowTitle(context.getString(ActivityType.DRIVING.labelRes), 5_000.0) }

        compose.onAllNodesWithText(title).assertCountEquals(2)
    }

    @Test
    fun `without a proposal the rows are the trip before, the gap and the trip after`() {
        val d = detail(zone)

        val rows = gapSheetRows(d, proposal = null)

        assertEquals(listOf(d.before.id), (rows[0] as TimelineItem.TrackItem).trip.parts.map { it.id })
        assertEquals(d.gap, (rows[1] as TimelineItem.GapItem).gap)
        assertEquals(listOf(d.after.id), (rows[2] as TimelineItem.TrackItem).trip.parts.map { it.id })
        assertEquals(3, rows.size)
    }

    @Test
    fun `a missed start's rows are the trip before, the stay it leaves and one trip running on into the track after`() {
        val d = detail(zone)
        val proposal = GapDrafts.withRoad(GapDrafts.missedStart(d), OnlineRouting.Route(20 * 60_000L, emptyList()), d.gap.start)!!

        val rows = gapSheetRows(d, proposal)

        assertEquals(listOf(d.before.id), (rows[0] as TimelineItem.TrackItem).trip.parts.map { it.id })
        val stay = rows[1] as TimelineItem.StayItem
        assertEquals(d.gap.start to proposal.track.startedAt, stay.stay.start to stay.stay.end)
        assertEquals(d.fromPlace, stay.place)
        assertEquals(listOf(proposal.track, d.after), (rows[2] as TimelineItem.TrackItem).trip.parts)
        assertEquals(3, rows.size)
    }

    @Test
    fun `the trip a proposal joins offers no unfolding of its parts on the sheet`() {
        val d = detail(zone)
        val proposal = GapDrafts.withRoad(GapDrafts.missedStart(d), OnlineRouting.Route(20 * 60_000L, emptyList()), d.gap.start)!!
        sheet(d, GapSheetState().apply { ask(GapDecision.Proposing(proposal)) })

        compose.onNodeWithContentDescription(context.getString(R.string.timeline_show_parts)).assertDoesNotExist()
    }

    @Test
    fun `the trip after the gap is shown whole, every part of its chain, with a proposal joined to it`() {
        val d = detail(zone, afterParts = 2)
        val proposal = GapDrafts.withRoad(GapDrafts.missedStart(d), OnlineRouting.Route(20 * 60_000L, emptyList()), d.gap.start)!!

        assertEquals(d.trips.after.parts, (gapSheetRows(d, proposal = null).last() as TimelineItem.TrackItem).trip.parts)
        assertEquals(listOf(proposal.track) + d.trips.after.parts, (gapSheetRows(d, proposal).last() as TimelineItem.TrackItem).trip.parts)
    }

    @Test
    fun `a proposal states how long the stay it leaves will last, under the place as the timeline does`() {
        val d = detail(zone)
        val proposal = GapDrafts.withRoad(GapDrafts.missedStart(d), OnlineRouting.Route(20 * 60_000L, emptyList()), d.gap.start)!!
        val state = GapSheetState().apply { ask(GapDecision.Proposing(proposal)) }
        lateinit var stayed: String
        sheet(d, state) { stayed = durationText(proposal.track.startedAt - d.gap.start) }

        compose.onNodeWithText(stayed, substring = true).assertIsDisplayed()
    }

    // --- Line ------------------------------------------------------------------

    @Test
    fun `a gap with no road proposed is drawn straight between its ends, each carrying on a track`() {
        val d = detail(zone)

        val line = gapLine(d, trip = null, outcomes = null)!!

        assertEquals(listOf(d.gap.from!!.at, d.gap.to!!.at), line.path)
        assertEquals(null, line.activity)
        assertEquals(setOf(ManualPath.End.ORIGIN, ManualPath.End.DESTINATION), line.continuing)
    }

    @Test
    fun `a road proposed across a gap is drawn along its path in its activity`() {
        val d = detail(zone)
        val bend = GapFixtures.ORIGIN.copy(lon = GapFixtures.ORIGIN.lon + 0.005)
        val proposal = GapDrafts.withRoad(GapDrafts.missedStart(d), OnlineRouting.Route(20 * 60_000L, listOf(bend)), d.gap.start)!!

        val line = gapLine(d, proposal.trip, outcomes = listOf(TripPlaces.Outcome.None, TripPlaces.Outcome.None))!!

        assertTrue(bend in line.path)
        assertEquals(proposal.trip.activityType, line.activity)
    }
}
