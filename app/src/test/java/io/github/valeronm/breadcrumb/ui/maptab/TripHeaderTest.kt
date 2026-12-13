package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.timeline.Clocks
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.timeline.TripFocus
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class TripHeaderTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val turned = mutableListOf<String>()

    private fun header(hasPrevious: Boolean, hasNext: Boolean, track: TrackSummary = TRACK, ofParts: Boolean = false) {
        compose.setContent {
            AppTestTheme {
                TripHeader(
                    TripFocus.Part(Trip(track), track),
                    Clocks.both(ZoneOffset.UTC),
                    onPrevious = { turned += "previous" }.takeIf { hasPrevious },
                    onNext = { turned += "next" }.takeIf { hasNext },
                    ofParts = ofParts,
                    onClose = {},
                )
            }
        }
    }

    private fun previous() = compose.onNodeWithContentDescription(context.getString(R.string.timeline_map_prev_trip))

    private fun next() = compose.onNodeWithContentDescription(context.getString(R.string.timeline_map_next_trip))

    @Test
    fun `the arrows turn to the trip before and the trip after`() {
        header(hasPrevious = true, hasNext = true)

        previous().performClick()
        next().performClick()

        assertEquals(listOf("previous", "next"), turned)
    }

    @Test
    fun `among a trip's parts the arrows turn to the part before and after`() {
        header(hasPrevious = true, hasNext = true, ofParts = true)

        compose.onNodeWithContentDescription(context.getString(R.string.timeline_map_prev_part)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.timeline_map_next_part)).performClick()

        assertEquals(listOf("previous", "next"), turned)
    }

    @Test
    fun `the first trip offers no trip before it`() {
        header(hasPrevious = false, hasNext = true)

        previous().assertIsNotEnabled()
        next().assertIsEnabled()
    }

    @Test
    fun `the last trip offers no trip after it`() {
        header(hasPrevious = true, hasNext = false)

        previous().assertIsEnabled()
        next().assertIsNotEnabled()
    }

    @Test
    fun `a trip still recording is marked as recording`() {
        compose.mainClock.autoAdvance = false
        header(hasPrevious = false, hasNext = false, track = TRACK.copy(endedAt = null))

        compose.onNodeWithContentDescription(context.getString(R.string.recorder_recording)).assertExists()
    }

    @Test
    fun `a finished trip carries no recording mark`() {
        header(hasPrevious = false, hasNext = false)

        compose.onNodeWithContentDescription(context.getString(R.string.recorder_recording)).assertDoesNotExist()
    }

    private companion object {
        val TRACK = TrackSummary(
            id = 1, activityType = "walking", startedAt = 600_000, endedAt = 660_000,
            distanceMeters = 0.0, pointCount = 2, ignoredCount = 0, source = "recorded",
            startPlaceId = null, endPlaceId = null, hidesStayBefore = false, hidesStayAfter = false,
        )
    }
}
