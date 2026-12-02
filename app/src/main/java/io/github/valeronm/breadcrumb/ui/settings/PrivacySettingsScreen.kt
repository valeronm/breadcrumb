package io.github.valeronm.breadcrumb.ui.settings

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.ui.FilterToggleChip
import io.github.valeronm.breadcrumb.util.canAuthenticate
import io.github.valeronm.breadcrumb.data.Settings as AppSettings

/** Discrete choices rather than a slider because each represents a distinct lock policy, not a continuous range. */
private val LOCK_GRACE_CHOICES = listOf(0, 30, 60, 300)

@Composable
internal fun PrivacySettingsScreen(onBack: () -> Unit) {
    SettingsSubScreen(stringResource(R.string.settings_group_privacy), onBack) {
        AppLockGroup()
        Spacer(Modifier.height(24.dp))
        OnlineServicesGroup()
    }
}

@Composable
private fun AppLockGroup() {
    val context = LocalContext.current
    val graceSec = rememberPref(
        AppSettings.DEFAULT_APP_LOCK_GRACE_SEC,
        { AppSettings.appLockGraceSec(context) },
    ) { AppSettings.setAppLockGraceSec(context, it) }
    // Re-checked on recomposition so returning after enabling a system screen lock updates immediately.
    val lockable = context.canAuthenticate()
    val trustsKeyguard = rememberPref(
        false,
        { AppSettings.appLockTrustsKeyguard(context) },
    ) { AppSettings.setAppLockTrustsKeyguard(context, it) }
    SettingsGroup(
        stringResource(R.string.settings_app_lock),
        stringResource(R.string.privacy_description),
        listOf(graceSec, trustsKeyguard),
    ) {
        GroupedRows(
            { RequireUnlockRow(context, lockable, graceSec, trustsKeyguard) },
            {
                SwitchSettingRow(
                    title = stringResource(R.string.privacy_block_screenshots),
                    checked = Privacy.blockScreenshots,
                    onCheckedChange = { Privacy.setBlockScreenshots(context, it) },
                )
            },
        )
    }
}

@Composable
private fun OnlineServicesGroup() {
    val context = LocalContext.current
    val onlineSearch = rememberPref(
        true,
        { AppSettings.isOnlinePlaceSearch(context) },
    ) { AppSettings.setOnlinePlaceSearch(context, it) }
    val onlineRouting = rememberPref(
        true,
        { AppSettings.isOnlineRouting(context) },
    ) { AppSettings.setOnlineRouting(context, it) }
    SettingsGroup(
        stringResource(R.string.settings_online_services),
        stringResource(R.string.online_services_description),
        listOf(onlineSearch, onlineRouting),
    ) {
        GroupedRows(
            {
                FixedSettingRow(
                    title = stringResource(R.string.privacy_online_maps),
                    subtitle = stringResource(R.string.privacy_online_maps_sub),
                    value = stringResource(R.string.privacy_online_maps_always_on),
                )
            },
            {
                SwitchSettingRow(
                    title = stringResource(R.string.privacy_online_search),
                    subtitle = stringResource(R.string.privacy_online_search_sub),
                    checked = onlineSearch.value,
                    onCheckedChange = { onlineSearch.set(it) },
                )
            },
            {
                SwitchSettingRow(
                    title = stringResource(R.string.privacy_online_routing),
                    subtitle = stringResource(R.string.privacy_online_routing_sub),
                    checked = onlineRouting.value,
                    onCheckedChange = { onlineRouting.set(it) },
                )
            },
        )
    }
}

@Composable
private fun RequireUnlockRow(
    context: Context,
    lockable: Boolean,
    graceSec: Pref<Int>,
    trustsKeyguard: Pref<Boolean>,
) {
    SwitchSettingRow(
        title = stringResource(R.string.lock_require_unlock),
        subtitle = stringResource(
            if (lockable) R.string.lock_require_unlock_sub else R.string.lock_no_screen_lock,
        ),
        checked = Privacy.lockEnabled,
        // A lock this device can't open would be a lockout with no way back to the history.
        enabled = lockable,
        onCheckedChange = { Privacy.setLockEnabled(context, it) },
    )
    if (lockable && Privacy.lockEnabled) {
        LockGraceChips(graceSec)
        Spacer(Modifier.height(12.dp))
        SwitchSettingRow(
            title = stringResource(R.string.lock_trust_keyguard),
            subtitle = stringResource(R.string.lock_trust_keyguard_sub),
            checked = trustsKeyguard.value,
            onCheckedChange = { trustsKeyguard.set(it) },
        )
    }
}

@Composable
private fun LockGraceChips(graceSec: Pref<Int>) {
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.lock_again), style = MaterialTheme.typography.bodyMedium)
    SettingCaption(stringResource(R.string.lock_again_sub))
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (seconds in LOCK_GRACE_CHOICES) {
            FilterToggleChip(
                selected = seconds == graceSec.value,
                label = lockGraceLabel(seconds),
                onClick = { graceSec.set(seconds) },
            )
        }
    }
}

// Zero is the one choice the duration ladder can't spell: it renders as "Off", which here would
// read as "never lock again" rather than "lock the moment you leave".
@Composable
private fun lockGraceLabel(sec: Int): String =
    if (sec == 0) {
        stringResource(R.string.lock_immediately)
    } else {
        stringResource(R.string.lock_after, durationSettingLabel(sec))
    }
