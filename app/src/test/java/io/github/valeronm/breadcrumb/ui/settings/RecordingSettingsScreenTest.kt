package io.github.valeronm.breadcrumb.ui.settings

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import io.github.valeronm.breadcrumb.ui.AppTestTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecordingSettingsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val toggled = mutableListOf<Boolean>()

    @Test fun `an armed recorder's switch reads on and turns recording off`() {
        screen(armed = true)

        autoSwitch().assertIsOn().performClick()

        assertEquals(listOf(false), toggled)
    }

    @Test fun `a recorder not armed reads off and its switch turns recording on`() {
        screen(armed = false)

        autoSwitch().assertIsOff().performClick()

        assertEquals(listOf(true), toggled)
    }

    private fun autoSwitch() = compose.onAllNodes(isToggleable()).onFirst()

    private fun screen(armed: Boolean) {
        compose.setContent { AppTestTheme { RecordingSettingsScreen(armed, onToggleAuto = { toggled += it }, onBack = {}) } }
    }
}
