package io.github.valeronm.breadcrumb.ui.tracks

import io.github.valeronm.breadcrumb.data.db.DiscardedSummary
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.tracks.DiscardReason
import io.github.valeronm.breadcrumb.ui.maptab.TripPage
import io.github.valeronm.breadcrumb.ui.maptab.TripSelection
import io.github.valeronm.breadcrumb.ui.maptab.TripTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class DeletedTrackPagesTest {

    @Test fun `the pages are the rows the list shows, oldest first, each its own track`() {
        val pages = deletedPages(ROWS, DiscardFilter.ALL, ZoneOffset.UTC)

        assertEquals(listOf(1L, 2L, 3L), pages.map { it.selection.trackId })
        assertEquals(listOf(false, false, false), pages.map { it.selection.whole })
        assertEquals(LocalDate.of(1970, 1, 1), pages.first().day)
    }

    @Test fun `the pages keep to the chip the list was opened under`() {
        assertEquals(listOf(1L, 3L), deletedPages(ROWS, DiscardFilter.YOU, ZoneOffset.UTC).map { it.selection.trackId })
        assertEquals(listOf(2L), deletedPages(ROWS, DiscardFilter.AUTOMATIC, ZoneOffset.UTC).map { it.selection.trackId })
    }

    @Test fun `a restored page gives way to the next one still deleted`() {
        val last = TripTurn(listOf(page(1), page(2), page(3)), index = 1)

        assertEquals(TripSelection(3, whole = false), turnedFromGone(last, listOf(page(1), page(3))))
    }

    @Test fun `the last page restored gives way to the one before it`() {
        val last = TripTurn(listOf(page(1), page(2), page(3)), index = 2)

        assertEquals(TripSelection(2, whole = false), turnedFromGone(last, listOf(page(1), page(2))))
    }

    @Test fun `the only page restored gives way to none`() {
        assertNull(turnedFromGone(TripTurn(listOf(page(1)), index = 0), emptyList()))
    }

    private companion object {
        fun page(id: Long) = TripPage(TripSelection(id, whole = false), LocalDate.of(1970, 1, 1))

        fun row(id: Long, reason: DiscardReason) = DiscardedSummary(
            TrackSummary(
                id = id, activityType = "walking", startedAt = id * 600_000, endedAt = id * 600_000 + 60_000,
                distanceMeters = 0.0, pointCount = 2, ignoredCount = 0, source = "recorded",
                startPlaceId = null, endPlaceId = null, hidesStayBefore = false, hidesStayAfter = false,
            ),
            discardedAt = 0,
            discardReason = reason.code,
        )

        /** Newest first, as the list holds them. */
        val ROWS = listOf(row(3, DiscardReason.DELETED), row(2, DiscardReason.FILTERED), row(1, DiscardReason.DELETED))
    }
}
