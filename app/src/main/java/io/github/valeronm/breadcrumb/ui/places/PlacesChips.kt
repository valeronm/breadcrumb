package io.github.valeronm.breadcrumb.ui.places

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.MapFilterChip
import io.github.valeronm.breadcrumb.data.Settings as AppSettings

/** The place maps' chips, over the one stored setting they share. */
internal class PlacesChips(private val context: Context) {
    var showRareStops by mutableStateOf(AppSettings.placesShowRareStops(context))
        private set
    var showLongAgo by mutableStateOf(AppSettings.placesShowLongAgo(context))
        private set

    fun toggleRareStops() {
        showRareStops = !showRareStops
        AppSettings.setPlacesShowRareStops(context, showRareStops)
    }

    fun toggleLongAgo() {
        showLongAgo = !showLongAgo
        AppSettings.setPlacesShowLongAgo(context, showLongAgo)
    }
}

@Composable
internal fun rememberPlacesChips(): PlacesChips {
    val context = LocalContext.current
    return remember { PlacesChips(context) }
}

@Composable
internal fun PlacesFilterChips(chips: PlacesChips) {
    MapFilterChip(
        selected = chips.showRareStops,
        label = stringResource(R.string.places_rare_stops),
        onClick = chips::toggleRareStops,
    )
    MapFilterChip(
        selected = chips.showLongAgo,
        label = stringResource(R.string.places_long_ago),
        onClick = chips::toggleLongAgo,
    )
}
