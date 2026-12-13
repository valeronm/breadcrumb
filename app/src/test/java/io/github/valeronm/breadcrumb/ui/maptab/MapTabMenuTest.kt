package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MapTabMenuTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val opened = mutableListOf<String>()

    private fun menu(hasMissing: Boolean) {
        compose.setContent {
            AppTestTheme {
                MapTabMenu(
                    onOpenSettings = { opened += "settings" },
                    onAddTrip = { opened += "add" },
                    onOpenMissing = if (hasMissing) ({ opened += "missing" }) else null,
                )
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.maptab_menu)).performClick()
    }

    @Test fun `the menu opens settings`() {
        menu(hasMissing = false)
        compose.onNodeWithText(context.getString(R.string.action_settings)).performClick()
        assertEquals(listOf("settings"), opened)
    }

    @Test fun `the menu adds a missing trip`() {
        menu(hasMissing = false)
        compose.onNodeWithText(context.getString(R.string.action_add_missing_trip)).performClick()
        assertEquals(listOf("add"), opened)
    }

    @Test fun `missing recordings are offered only when there are some`() {
        menu(hasMissing = false)
        compose.onNodeWithText(context.getString(R.string.missing_recordings_title)).assertDoesNotExist()
    }

    @Test fun `the menu opens missing recordings when there are some`() {
        menu(hasMissing = true)
        compose.onNodeWithText(context.getString(R.string.missing_recordings_title)).performClick()
        assertEquals(listOf("missing"), opened)
    }
}
