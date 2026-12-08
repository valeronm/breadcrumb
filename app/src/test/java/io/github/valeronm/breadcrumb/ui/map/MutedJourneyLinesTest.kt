package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.JourneyLine
import org.junit.Assert.assertEquals
import org.junit.Test

class MutedJourneyLinesTest {

    @Test fun `muted lines draw oldest first, so a newer track is drawn over an older one`() {
        val lines = listOf(line(id = 3, startedAt = 300), line(id = 1, startedAt = 100), line(id = 2, startedAt = 200))

        val drawn = mutedJourneyLines(lines, dark = true)

        assertEquals(listOf(1L, 2L, 3L), drawn.map { cased -> lines.single { it.lonLat === cased.lonLat }.trackId })
    }

    private fun line(id: Long, startedAt: Long) =
        JourneyLine(id, "walking", greatCircle = false, segments = listOf(doubleArrayOf(-2.0, 1.0, -2.0, 1.1)), unmeasured = false, startedAt = startedAt)
}
