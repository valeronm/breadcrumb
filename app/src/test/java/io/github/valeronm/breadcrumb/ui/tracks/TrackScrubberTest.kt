package io.github.valeronm.breadcrumb.ui.tracks

import android.content.Context
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.data.TrackQuality
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.MIN
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.format.readerClockOf
import io.github.valeronm.breadcrumb.ui.format.unitSymbols
import io.github.valeronm.breadcrumb.ui.map.ColorMode
import io.github.valeronm.breadcrumb.ui.map.PlottedPoints
import io.github.valeronm.breadcrumb.ui.map.plottedSeries
import io.github.valeronm.breadcrumb.ui.map.trackColoring
import io.github.valeronm.breadcrumb.ui.timeline.timelineZone
import io.github.valeronm.breadcrumb.util.Measures
import io.github.valeronm.breadcrumb.util.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TrackScrubberTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val measures get() = Measures(UnitSystem.METRIC, unitSymbols(context))

    private val start = 1_700_000_000_000L

    private val lineArgb = 0xFF2196F3.toInt()

    private val points = (0..3).map { i ->
        TrackPoint(
            trackId = 1,
            latitude = 0.0,
            longitude = i * 0.01,
            altitude = null,
            accuracy = null,
            speed = null,
            bearing = null,
            timestamp = start + i * 10 * MIN,
        )
    }

    private var selected by mutableStateOf<Int?>(null)

    private fun speed(): MetricGraphData {
        val seams = TrackQuality.seams(points)
        return metricGraphData(seams, trackColoring(plottedSeries(PlottedPoints(seams, seams.points.map { it.altitude }), ColorMode.SPEED, measures, unmeasured = false, smoothed = true), ActivityType.DRIVING, dark = false))!!
    }

    private var parentDragged = false

    private fun scrubber(data: ScrubberData, scrubbable: Boolean = true, parent: Orientation? = null) {
        compose.setContent {
            AppTestTheme {
                val drag = rememberDraggableState { }
                Box(if (parent == null) Modifier else Modifier.draggable(drag, parent, onDragStarted = { parentDragged = true })) {
                    TrackScrubber(
                        data = data,
                        selectedIndex = selected,
                        onSelect = { index: Int? -> selected = index }.takeIf { scrubbable },
                        cut = null,
                        onCutOffered = null,
                        onCut = {},
                        zone = timelineZone(),
                        stops = emptyList(),
                        modifier = Modifier.width(300.dp),
                    )
                }
            }
        }
    }

    private fun scrubWithRest(rest: Float, resting: Offset) = compose.onRoot().performTouchInput {
        down(Offset(width * 0.02f, height * 0.3f))
        val steps = 10
        repeat(steps) { moveBy(Offset((width * rest - width * 0.02f) / steps, 0f)) }
        repeat(3) { moveBy(resting) }
        repeat(steps) { moveBy(Offset((width * 0.97f - width * rest) / steps, 0f)) }
        up()
    }

    private fun tapAt(fraction: Float) = compose.onRoot().performTouchInput { click(Offset(width * fraction, height * 0.3f)) }

    private fun timeOf(index: Int) = readerClockOf(context).time(points[index].timestamp, timelineZone())

    @Test fun `a tap on the metric card picks the fix nearest the tapped time and reads its value and time`() {
        scrubber(speed())

        tapAt(0.62f)
        assertEquals(2, selected)
        compose.onNodeWithText(" · ${timeOf(2)}", substring = true).assertExists()
    }

    @Test fun `a tap on a card of times alone picks the fix nearest the tapped time and reads its time alone`() {
        scrubber(FixTimes(points, lineArgb))

        tapAt(0.36f)
        assertEquals(1, selected)
        compose.onNodeWithText(timeOf(1)).assertExists()
    }

    @Test fun `a card that cannot be scrubbed picks no fix on a tap`() {
        scrubber(FixTimes(points, lineArgb), scrubbable = false)

        tapAt(0.36f)
        assertNull(selected)
    }

    @Test fun `a tap at either edge of the card picks the fix at that end`() {
        scrubber(FixTimes(points, lineArgb))

        tapAt(0.005f)
        assertEquals(0, selected)
        tapAt(0.995f)
        assertEquals(3, selected)
    }

    @Test fun `a finger resting mid-scrub keeps the scrub from the page's sideways swipe`() {
        scrubber(FixTimes(points, lineArgb), parent = Orientation.Horizontal)

        scrubWithRest(0.5f, resting = Offset.Zero)

        assertFalse(parentDragged)
        assertEquals(3, selected)
    }

    @Test fun `a finger drifting only up or down mid-scrub keeps the scrub from the sheet's drag`() {
        scrubber(FixTimes(points, lineArgb), parent = Orientation.Vertical)

        scrubWithRest(0.5f, resting = Offset(0f, 20f))

        assertFalse(parentDragged)
        assertEquals(3, selected)
    }

    @Test fun `each fix gets a dot at its time`() {
        assertEquals(listOf(0, 100, 200, 299), FixTimes(points, lineArgb).fixColumns(300).toList())
    }

    @Test fun `fixes within one pixel share a dot`() {
        val close = listOf(points[0], points[0].copy(timestamp = start + 1000), points[3])
        assertEquals(listOf(0, 299), FixTimes(close, lineArgb).fixColumns(300).toList())
    }

    @Test fun `a time falls across the axis by its share of the span`() {
        assertEquals(1 / 3f, FixTimes(points, lineArgb).xFractionAt(start + 10 * MIN), 1e-6f)
    }

    @Test fun `a time past the fixes falls on the axis's edge`() {
        val data = FixTimes(points, lineArgb)
        assertEquals(0f, data.xFractionAt(start - 5 * MIN))
        assertEquals(1f, data.xFractionAt(start + 40 * MIN))
    }

    @Test fun `a part with a metric is scrubbed over it`() {
        val metric = speed()
        assertSame(metric, scrubberDataOf(metric, points, TrackOrigin.RECORDED, lineArgb))
    }

    @Test fun `a Google Timeline part with no metric is scrubbed for its fixes' times`() {
        assertEquals(points, (scrubberDataOf(null, points, TrackOrigin.GOOGLE_TIMELINE, lineArgb) as? FixTimes)?.points)
    }

    @Test fun `an entered part has no scrubber`() {
        assertNull(scrubberDataOf(null, points, TrackOrigin.MANUAL, lineArgb))
    }

    @Test fun `a part with a single fix has no scrubber`() {
        assertNull(scrubberDataOf(null, points.take(1), TrackOrigin.GOOGLE_TIMELINE, lineArgb))
    }
}
