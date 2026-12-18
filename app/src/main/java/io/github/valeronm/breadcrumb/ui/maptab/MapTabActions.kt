package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.HistoryToggleOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R

private val MapTabActionSlot = 48.dp

// A top bar is 64 dp tall with 4 dp at its end, so these put the first slot's center where the other
// tabs draw their gear.
private val MapTabActionsTop = 8.dp
private val MapTabActionsEnd = 4.dp

/** What the panel's first button covers from the map's top end, with a gap for what sits beside it. */
internal val MapTabActionsReserve = DpSize(MapTabActionSlot + MapTabActionsEnd + 4.dp, MapTabActionSlot + MapTabActionsTop)

/** What the other tabs carry in their top bar, which the Map tab gives to its map. */
@Composable
internal fun MapTabActions(onOpenSettings: () -> Unit, onAddTrip: () -> Unit, onOpenMissing: (() -> Unit)?, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(top = MapTabActionsTop, end = MapTabActionsEnd),
        shape = FloatingActionButtonDefaults.smallShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
    ) {
        Column {
            IconButton(onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.action_settings)) }
            IconButton(onAddTrip) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_add_missing_trip)) }
            onOpenMissing?.let {
                IconButton(it) { Icon(Icons.Filled.HistoryToggleOff, contentDescription = stringResource(R.string.missing_recordings_title)) }
            }
        }
    }
}
