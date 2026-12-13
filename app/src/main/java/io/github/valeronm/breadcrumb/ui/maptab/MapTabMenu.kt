package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.HistoryToggleOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.map.CornerFab

/** What the other tabs carry in their top bar, which the Map tab gives to its map. */
@Composable
internal fun MapTabMenu(onOpenSettings: () -> Unit, onAddTrip: () -> Unit, onOpenMissing: (() -> Unit)?, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        CornerFab({ open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.maptab_menu)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val item = @Composable { label: String, icon: ImageVector, onClick: () -> Unit ->
                DropdownMenuItem(
                    text = { Text(label) },
                    leadingIcon = { Icon(icon, contentDescription = null) },
                    onClick = {
                        open = false
                        onClick()
                    },
                )
            }
            item(stringResource(R.string.action_add_missing_trip), Icons.Filled.Add, onAddTrip)
            onOpenMissing?.let { item(stringResource(R.string.missing_recordings_title), Icons.Filled.HistoryToggleOff, it) }
            item(stringResource(R.string.action_settings), Icons.Filled.Settings, onOpenSettings)
        }
    }
}
