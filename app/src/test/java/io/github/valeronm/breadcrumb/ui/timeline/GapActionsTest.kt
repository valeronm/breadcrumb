package io.github.valeronm.breadcrumb.ui.timeline

import io.github.valeronm.breadcrumb.domain.timeline.GapDiagnosis
import io.github.valeronm.breadcrumb.domain.tracks.TrackMerge
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures.detail
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures.place
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures.side
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures.verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.ZoneId

class GapActionsTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    // --- Stayed here -----------------------------------------------------------

    @Test
    fun `two sides on one place need no question`() {
        val from = side(place(id = 7, label = "Gym"), visits = 1)
        val to = side(place(id = 7, label = "Gym"), visits = 1)

        val choice = stayedHereChoice(listOf(from, to)) as StayedHereChoice.Direct

        assertSame(from.place, choice.place)
    }

    @Test
    fun `a lone named side takes the stay without a question`() {
        val from = side(place(id = 1, label = null), visits = 9)
        val to = side(place(id = 2, label = "Home"), visits = 1)

        val choice = stayedHereChoice(listOf(from, to)) as StayedHereChoice.Direct

        assertSame(to.place, choice.place)
    }

    @Test
    fun `with both sides named the question offers the departure first`() {
        val from = side(place(id = 1, label = "Work"), visits = 2)
        val to = side(place(id = 2, label = "Home"), visits = 5)

        val choice = stayedHereChoice(listOf(from, to)) as StayedHereChoice.Ask

        assertSame(from.place, choice.from)
        assertSame(to.place, choice.to)
    }

    @Test
    fun `a stay is offered only at the ends the verdict lets take it`() {
        val d = detail(zone, verdict = verdict(stayAt = setOf(GapDiagnosis.End.ARRIVAL)))

        val choice = gapAction(GapDiagnosis.Fix.STAYED_HERE, d) as StayedHereChoice.Direct

        assertSame(d.toPlace!!.place, choice.place)
    }

    // --- Dispatch --------------------------------------------------------------

    @Test
    fun `the missed start asks a road for its own draft's departure`() {
        val action = gapAction(GapDiagnosis.Fix.MISSED_START, detail(zone)) as GapAction.ProposeStart

        assertNull(action.draft.origin?.timeMs)
    }

    @Test
    fun `the whole gap opens the form on its own draft`() {
        val d = detail(zone)

        val action = gapAction(GapDiagnosis.Fix.ADD_TRIP, d) as GapAction.AddTrip

        assertEquals(d.gap.start, action.draft.origin?.timeMs)
    }

    @Test
    fun `a merge carries the verdict's plan`() {
        val plan = TrackMerge.Plan(earlierId = 1, laterId = 2)
        val d = detail(zone, verdict = verdict(GapDiagnosis.Fix.MERGE, GapDiagnosis.Reason.DROPOUT, merge = plan))

        assertEquals(GapAction.Merge(plan), gapAction(GapDiagnosis.Fix.MERGE, d))
    }
}
