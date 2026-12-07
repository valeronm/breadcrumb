package io.github.valeronm.breadcrumb.ui.timeline

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.valeronm.breadcrumb.domain.ActivityType
import io.github.valeronm.breadcrumb.domain.MIN
import io.github.valeronm.breadcrumb.domain.timeline.Clocks
import io.github.valeronm.breadcrumb.domain.timeline.Trip
import io.github.valeronm.breadcrumb.domain.trackSummary
import io.github.valeronm.breadcrumb.domain.tracks.TrackOrigin
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.tracks.TripSpanText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TripSpanTextTest {

    @get:Rule
    val compose = createComposeRule()

    private val entered = trackSummary(1, ActivityType.DRIVING.name, 0, 10 * MIN, source = TrackOrigin.MANUAL.code)
    private val imported = trackSummary(2, ActivityType.DRIVING.name, 10 * MIN, 20 * MIN, source = TrackOrigin.IMPORTED.code)

    private fun span(trip: Trip) {
        compose.setContent {
            AppTestTheme { TripSpanText(trip, Clocks.both(timelineZone())) }
        }
    }

    @Test fun `a trip of several parts states its span without counting them`() {
        span(Trip(listOf(entered, imported)))

        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).assertCountEquals(1)
    }

    @Test fun `a single track's span names no writer`() {
        span(Trip(imported))

        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).assertCountEquals(1)
    }
}
