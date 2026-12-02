package io.github.valeronm.breadcrumb.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.util.SliderStops
import io.github.valeronm.breadcrumb.data.Settings as AppSettings

@Composable
internal fun TripsSettingsScreen(onBack: () -> Unit) {
    SettingsSubScreen(stringResource(R.string.settings_trips), onBack) {
        DepartureGroup()
        Spacer(Modifier.height(24.dp))
        ContinuationGroup()
        Spacer(Modifier.height(24.dp))
        TripFilteringGroup()
    }
}

/** Departure triggers are separate switches because each has different battery costs, blind spots, and device reliability. */
@Composable
private fun DepartureGroup() {
    val context = LocalContext.current
    val fence = rememberPref(
        true,
        { AppSettings.departureFence(context) },
    ) { AppSettings.setDepartureFence(context, it) }
    val motion = rememberPref(
        true,
        { AppSettings.departureMotion(context) },
    ) { AppSettings.setDepartureMotion(context, it) }
    val wifi = rememberPref(
        true,
        { AppSettings.departureWifi(context) },
    ) { AppSettings.setDepartureWifi(context, it) }
    val continuous = rememberPref(
        false,
        { AppSettings.departureContinuous(context) },
    ) { AppSettings.setDepartureContinuous(context, it) }
    SettingsGroup(
        stringResource(R.string.settings_departure_triggers),
        stringResource(R.string.departure_description),
        listOf(fence, motion, wifi, continuous),
    ) {
        GroupedRows(
            {
                FixedSettingRow(
                    title = stringResource(R.string.departure_activity),
                    subtitle = stringResource(R.string.departure_activity_sub),
                    value = stringResource(R.string.departure_activity_always_on),
                )
            },
            {
                SwitchSettingRow(
                    title = stringResource(R.string.departure_fence),
                    subtitle = stringResource(R.string.departure_fence_sub),
                    checked = fence.value,
                    onCheckedChange = { fence.set(it) },
                )
            },
            {
                SwitchSettingRow(
                    title = stringResource(R.string.departure_motion),
                    subtitle = stringResource(R.string.departure_motion_sub),
                    checked = motion.value,
                    onCheckedChange = { motion.set(it) },
                )
            },
            {
                SwitchSettingRow(
                    title = stringResource(R.string.departure_wifi),
                    subtitle = stringResource(R.string.departure_wifi_sub),
                    checked = wifi.value,
                    onCheckedChange = { wifi.set(it) },
                )
            },
            {
                SwitchSettingRow(
                    title = stringResource(R.string.departure_continuous),
                    subtitle = stringResource(R.string.departure_continuous_sub),
                    checked = continuous.value,
                    onCheckedChange = { continuous.set(it) },
                )
            },
        )
    }
}

@Composable
internal fun ContinuationGroup() {
    val context = LocalContext.current
    val stitchWindowSec = rememberPref(
        AppSettings.DEFAULT_STITCH_WINDOW_SEC,
        { AppSettings.stitchWindowSec(context) },
    ) { AppSettings.setStitchWindowSec(context, it) }
    val waitOutWalkPauses = rememberPref(
        AppSettings.DEFAULT_WAIT_OUT_WALK_PAUSES,
        { AppSettings.waitOutWalkPauses(context) },
    ) { AppSettings.setWaitOutWalkPauses(context, it) }
    SettingsGroup(
        stringResource(R.string.settings_trip_continuation),
        stringResource(R.string.continuation_description),
        listOf(stitchWindowSec, waitOutWalkPauses),
    ) {
        GroupedRows(
            {
                SliderSetting(
                    stringResource(R.string.continuation_window),
                    stitchWindowSec.value.toFloat(),
                    0f..600f,
                    60,
                    { durationSettingLabel(it.toInt()) },
                ) {
                    stitchWindowSec.set(it.toInt())
                }
            },
            {
                val continuing = stitchWindowSec.value > 0
                SwitchSettingRow(
                    title = stringResource(R.string.continuation_walk_pauses),
                    subtitle = if (continuing) {
                        stringResource(R.string.continuation_walk_pauses_sub)
                    } else {
                        stringResource(
                            R.string.continuation_walk_pauses_needs_window,
                            stringResource(R.string.continuation_window),
                        )
                    },
                    checked = waitOutWalkPauses.value,
                    enabled = continuing,
                    onCheckedChange = { waitOutWalkPauses.set(it) },
                )
            },
        )
    }
}

@Composable
private fun TripFilteringGroup() {
    val context = LocalContext.current
    val minDurationSec = rememberPref(
        AppSettings.DEFAULT_TRACK_MIN_DURATION_SEC,
        { AppSettings.minTrackDurationSec(context) },
    ) { AppSettings.setMinTrackDurationSec(context, it) }
    val minLengthM = rememberPref(
        AppSettings.DEFAULT_TRACK_MIN_LENGTH_M,
        { AppSettings.minTrackLengthM(context) },
    ) { AppSettings.setMinTrackLengthM(context, it) }
    val minExtentM = rememberPref(
        AppSettings.DEFAULT_TRACK_MIN_EXTENT_M,
        { AppSettings.minTrackExtentM(context) },
    ) { AppSettings.setMinTrackExtentM(context, it) }
    val lengthScale =
        rememberDistanceScale(SliderStops(0, 500, 50), SliderStops(0, 1650, 150), zeroIsOff = true)
    SettingsGroup(
        stringResource(R.string.settings_track_filtering),
        stringResource(R.string.filter_description),
        listOf(minDurationSec, minLengthM, minExtentM),
    ) {
        GroupedRows(
            {
                SliderSetting(
                    stringResource(R.string.filter_min_duration),
                    minDurationSec.value.toFloat(),
                    0f..300f,
                    30,
                    { durationSettingLabel(it.toInt()) },
                ) {
                    minDurationSec.set(it.toInt())
                }
            },
            {
                SliderSetting(stringResource(R.string.filter_min_length), minLengthM.value, lengthScale) {
                    minLengthM.set(it)
                }
            },
            {
                SettingCaption(stringResource(R.string.filter_extent_description))
                SliderSetting(stringResource(R.string.filter_min_extent), minExtentM.value, lengthScale) {
                    minExtentM.set(it)
                }
            },
        )
    }
}
