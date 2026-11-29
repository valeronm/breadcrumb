package io.github.valeronm.breadcrumb.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.valeronm.breadcrumb.R

internal enum class HomeTab(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    /**
     * What the top bar calls the tab. Defaulted to the tab's own name, which is what every tab but
     * one wants — two resources per tab is two places a translator can rename half of it.
     */
    @StringRes val titleRes: Int = labelRes,
) {
    // The Record tab heads the app rather than itself, so its title is the product's name.
    RECORD(R.string.nav_record, Icons.Filled.MyLocation, titleRes = R.string.app_brand),
    TIMELINE(R.string.nav_timeline, Icons.Filled.Route),
    PLACES(R.string.nav_places, Icons.Filled.Place),
    INSIGHTS(R.string.nav_insights, Icons.Filled.Insights),
    MAP(R.string.nav_map_trial, Icons.Filled.Map),
}

internal fun homeTabs(debugTools: Boolean): List<HomeTab> = HomeTab.entries.filter { it != HomeTab.MAP || debugTools }

internal fun shownTab(chosen: HomeTab, debugTools: Boolean): HomeTab =
    if (chosen in homeTabs(debugTools)) chosen else HomeTab.TIMELINE
