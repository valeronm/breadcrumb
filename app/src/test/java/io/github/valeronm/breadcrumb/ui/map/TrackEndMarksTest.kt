package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.domain.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackEndMarksTest {

    @Test fun `where a track ended is marked as an end and where one started as a start`() {
        val ended = Coordinate(1.0, 1.0)
        val started = Coordinate(1.0, 1.001)

        assertEquals(
            listOf(
                ended to endpointIcon(isStart = false),
                started to endpointIcon(isStart = true),
            ),
            trackEndMarks(ended, started),
        )
    }

    @Test fun `a missing side is not marked`() {
        val ended = Coordinate(1.0, 1.0)

        assertEquals(listOf(ended to endpointIcon(isStart = false)), trackEndMarks(ended, null))
    }
}
