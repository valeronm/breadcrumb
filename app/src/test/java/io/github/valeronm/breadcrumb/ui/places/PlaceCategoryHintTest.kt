package io.github.valeronm.breadcrumb.ui.places

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.domain.places.PlaceCategory
import io.github.valeronm.breadcrumb.domain.places.PlaceCategorySuggester
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.theme.AppTheme
import io.github.valeronm.breadcrumb.ui.timeline.GapFixtures
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaceCategoryHintTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val sports get() = context.getString(PlaceCategory.SPORTS.labelRes)

    private fun section(category: String?, hint: PlaceCategory?, onPick: (PlaceCategory?) -> Unit = {}) {
        compose.setContent {
            AppTheme {
                PlaceCategorySection(
                    place = GapFixtures.place(1, label = "Climbing Wall").copy(category = category),
                    suggester = PlaceCategorySuggester.Untrained,
                    hint = hint,
                    onPick = onPick,
                )
            }
        }
    }

    @Test fun `an untagged place offers the hinted category as a chip, and a tap tags it`() {
        var picked: PlaceCategory? = null
        section(category = null, hint = PlaceCategory.SPORTS) { picked = it }

        compose.onNodeWithText(sports).performClick()

        assertEquals(PlaceCategory.SPORTS, picked)
    }

    @Test fun `a tagged place is not offered the hint over its own category`() {
        section(category = PlaceCategory.FOOD.code, hint = PlaceCategory.SPORTS)

        compose.onAllNodesWithText(sports).assertCountEquals(0)
    }
}
