package io.github.valeronm.breadcrumb.ui.settings

import android.content.Context
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import io.github.valeronm.breadcrumb.ui.MapLayout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MapLayoutSwitchTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After fun tearDown() = MapLayout.setEnabled(context, false)

    @Test fun `the settings switch turns the map layout on and off`() {
        MapLayout.setEnabled(context, false)
        compose.setContent { AppTestTheme { SettingsScreen(say = {}, onBack = {}, onOpenPage = {}) } }
        val row = compose.onNode(isToggleable() and hasAnySibling(hasText(context.getString(R.string.settings_map_layout))))

        row.performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(MapLayout.enabled)

        row.performClick()
        compose.waitForIdle()
        assertFalse(MapLayout.enabled)
    }
}
