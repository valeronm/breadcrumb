package io.github.valeronm.breadcrumb.ui.maptab

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MapTabActionsTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val opened = mutableListOf<String>()

    private fun panel(hasMissing: Boolean) {
        compose.setContent {
            AppTestTheme {
                MapTabActions(
                    onOpenSettings = { opened += "settings" },
                    onAddTrip = { opened += "add" },
                    onOpenMissing = if (hasMissing) ({ opened += "missing" }) else null,
                )
            }
        }
    }

    private fun tap(@StringRes label: Int) =
        compose.onNodeWithContentDescription(context.getString(label)).performClick()

    @Test fun `settings is one tap away`() {
        panel(hasMissing = false)
        tap(R.string.action_settings)
        assertEquals(listOf("settings"), opened)
    }

    @Test fun `adding a missing trip is one tap away`() {
        panel(hasMissing = false)
        tap(R.string.action_add_missing_trip)
        assertEquals(listOf("add"), opened)
    }

    @Test fun `missing recordings are offered only when there are some`() {
        panel(hasMissing = false)
        compose.onNodeWithContentDescription(context.getString(R.string.missing_recordings_title)).assertDoesNotExist()
    }

    @Test fun `missing recordings open when there are some`() {
        panel(hasMissing = true)
        tap(R.string.missing_recordings_title)
        assertEquals(listOf("missing"), opened)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun `the settings button sits where the top bar's gear does`() {
        compose.setContent {
            AppTestTheme {
                Box(Modifier.size(400.dp, 800.dp)) {
                    TopAppBar(
                        title = {},
                        actions = { IconButton({}) { Icon(Icons.Filled.Settings, contentDescription = "gear") } },
                    )
                }
                Box(Modifier.size(400.dp, 800.dp)) {
                    MapTabActions({}, {}, null, Modifier.align(Alignment.TopEnd))
                }
            }
        }

        val gear = compose.onNodeWithContentDescription("gear").getBoundsInRoot()
        val settings = compose.onNodeWithContentDescription(context.getString(R.string.action_settings)).getBoundsInRoot()
        assertEquals((gear.left + gear.right) / 2, (settings.left + settings.right) / 2)
        assertEquals((gear.top + gear.bottom) / 2, (settings.top + settings.bottom) / 2)
    }
}
