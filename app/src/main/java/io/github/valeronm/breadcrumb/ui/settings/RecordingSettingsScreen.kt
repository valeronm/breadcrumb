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
internal fun RecordingSettingsScreen(armed: Boolean, onToggleAuto: (Boolean) -> Unit, onBack: () -> Unit) {
    SettingsSubScreen(stringResource(R.string.settings_group_recording), onBack) {
        GroupedRows(
            {
                SwitchSettingRow(title = stringResource(R.string.record_auto_recording), checked = armed, onCheckedChange = onToggleAuto)
            },
        )
        Spacer(Modifier.height(24.dp))
        SamplingGroup()
        Spacer(Modifier.height(24.dp))
        PointFilterGroup()
        Spacer(Modifier.height(24.dp))
        PositioningGroup()
    }
}

@Composable
private fun SamplingGroup() {
    val context = LocalContext.current
    val intervalSec = rememberPref(
        AppSettings.DEFAULT_SAMPLING_MIN_INTERVAL_SEC,
        { AppSettings.minIntervalSec(context) },
    ) { AppSettings.setMinIntervalSec(context, it) }
    val distanceM = rememberPref(
        AppSettings.DEFAULT_SAMPLING_MIN_DISTANCE_M,
        { AppSettings.minDistanceM(context) },
    ) { AppSettings.setMinDistanceM(context, it) }
    SettingsGroup(
        stringResource(R.string.settings_sampling),
        stringResource(R.string.sampling_description),
        listOf(intervalSec, distanceM),
    ) {
        GroupedRows(
            {
                SliderSetting(
                    stringResource(R.string.sampling_time_between),
                    intervalSec.value.toFloat(),
                    1f..30f,
                    1,
                    { stringResource(R.string.duration_seconds_step, it.toInt()) },
                ) {
                    intervalSec.set(it.toInt())
                }
            },
            {
                val scale = rememberDistanceScale(SliderStops(0, 50, 1), SliderStops(0, 165, 5), zeroIsOff = true)
                SliderSetting(stringResource(R.string.sampling_distance_between), distanceM.value, scale) {
                    distanceM.set(it)
                }
            },
        )
    }
}

@Composable
private fun PointFilterGroup() {
    val context = LocalContext.current
    val accuracyGateM = rememberPref(
        AppSettings.DEFAULT_ACCURACY_GATE_M,
        { AppSettings.accuracyGateM(context) },
    ) { AppSettings.setAccuracyGateM(context, it) }
    val requireGnssFix = rememberPref(
        AppSettings.DEFAULT_REQUIRE_GNSS_FIX,
        { AppSettings.requireGnssFix(context) },
    ) { AppSettings.setRequireGnssFix(context, it) }
    SettingsGroup(
        stringResource(R.string.settings_point_quality),
        stringResource(R.string.quality_description),
        listOf(accuracyGateM, requireGnssFix),
    ) {
        GroupedRows(
            {
                SwitchSettingRow(
                    title = stringResource(R.string.quality_require_fix),
                    subtitle = stringResource(R.string.quality_require_fix_sub),
                    checked = requireGnssFix.value,
                    onCheckedChange = { requireGnssFix.set(it) },
                )
            },
            {
                SettingCaption(stringResource(R.string.quality_accuracy_description))
                val scale = rememberDistanceScale(SliderStops(10, 150, 10), SliderStops(25, 500, 25))
                SliderSetting(stringResource(R.string.quality_max_accuracy), accuracyGateM.value, scale) {
                    accuracyGateM.set(it)
                }
            },
        )
    }
}

@Composable
private fun PositioningGroup() {
    val context = LocalContext.current
    val gpsGiveUpSec = rememberPref(
        AppSettings.DEFAULT_GPS_GIVE_UP_SEC,
        { AppSettings.gpsGiveUpSec(context) },
    ) { AppSettings.setGpsGiveUpSec(context, it) }
    SettingsGroup(
        stringResource(R.string.settings_gps_search),
        stringResource(R.string.gps_description),
        listOf(gpsGiveUpSec),
    ) {
        GroupedRows(
            {
                SliderSetting(
                    stringResource(R.string.gps_give_up_after),
                    gpsGiveUpSec.value.toFloat(),
                    0f..600f,
                    60,
                    { durationSettingLabel(it.toInt()) },
                ) {
                    gpsGiveUpSec.set(it.toInt())
                }
            },
        )
    }
}
