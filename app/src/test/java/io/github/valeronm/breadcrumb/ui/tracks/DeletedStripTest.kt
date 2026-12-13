package io.github.valeronm.breadcrumb.ui.tracks

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.DISCARDED_RETENTION_DAYS
import io.github.valeronm.breadcrumb.data.db.DiscardedSummary
import io.github.valeronm.breadcrumb.data.db.TrackSummary
import io.github.valeronm.breadcrumb.domain.tracks.DiscardReason
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeletedStripTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private var restored = 0

    private fun strip(reason: DiscardReason) {
        compose.setContent { AppTestTheme { DeletedStrip(row(reason), nowMs = DAY * 2, onRestore = { restored++ }) } }
    }

    @Test fun `the strip says the track is deleted, why, and for how long it stays`() {
        strip(DiscardReason.FILTERED)

        compose.onNodeWithText(context.getString(R.string.discarded_title)).assertIsDisplayed()
        val why = context.getString(R.string.discarded_reason_filtered)
        val left = context.resources.getQuantityString(R.plurals.discarded_days_left, DISCARDED_RETENTION_DAYS - 2, DISCARDED_RETENTION_DAYS - 2)
        compose.onNodeWithText("$why · $left").assertIsDisplayed()
    }

    @Test fun `the strip restores the track`() {
        strip(DiscardReason.DELETED)

        compose.onNodeWithContentDescription(context.getString(R.string.discarded_restore)).performClick()

        assertEquals(1, restored)
    }

    private companion object {
        const val DAY = 24 * 60 * 60_000L

        fun row(reason: DiscardReason) = DiscardedSummary(
            TrackSummary(
                id = 1, activityType = "walking", startedAt = 0, endedAt = 60_000,
                distanceMeters = 0.0, pointCount = 2, ignoredCount = 0, source = "recorded",
                startPlaceId = null, endPlaceId = null, hidesStayBefore = false, hidesStayAfter = false,
            ),
            discardedAt = 0,
            discardReason = reason.code,
        )
    }
}
