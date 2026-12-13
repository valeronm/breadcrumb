package io.github.valeronm.breadcrumb.ui.settings

import android.content.Intent
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.App
import io.github.valeronm.breadcrumb.BuildConfig
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.DISCARDED_RETENTION_DAYS
import io.github.valeronm.breadcrumb.data.export.LogExporter
import io.github.valeronm.breadcrumb.ui.CollapsingBarScaffold
import io.github.valeronm.breadcrumb.ui.DebugTools
import io.github.valeronm.breadcrumb.ui.EmptyState
import io.github.valeronm.breadcrumb.ui.FilterToggleChip
import io.github.valeronm.breadcrumb.ui.MapLayout
import io.github.valeronm.breadcrumb.ui.creditLinks
import io.github.valeronm.breadcrumb.ui.format.labelRes
import io.github.valeronm.breadcrumb.ui.icon
import io.github.valeronm.breadcrumb.ui.map.LocalMapShade
import io.github.valeronm.breadcrumb.ui.map.LocalSmoothTracks
import io.github.valeronm.breadcrumb.ui.map.MapShade
import io.github.valeronm.breadcrumb.ui.timeline.annotatedStringResource
import io.github.valeronm.breadcrumb.util.BuildIdentity
import io.github.valeronm.breadcrumb.util.DebugLog
import io.github.valeronm.breadcrumb.util.UnitChoice
import io.github.valeronm.breadcrumb.util.WebLinks
import io.github.valeronm.breadcrumb.util.copyToClipboard
import io.github.valeronm.breadcrumb.util.openNotificationSettings
import io.github.valeronm.breadcrumb.util.showsNotifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsScreen(say: (String) -> Unit, onBack: () -> Unit, onOpenPage: (SettingsPage) -> Unit) {
    SettingsSubScreen(
        stringResource(R.string.settings_title),
        onBack,
        actions = {
            IconButton(onClick = { onOpenPage(SettingsPage.About) }) {
                Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.settings_about))
            }
        },
    ) {
        GroupedRows(
            { NavRow(stringResource(R.string.settings_group_recording), icon = Icons.Filled.MyLocation) { onOpenPage(SettingsPage.Recording) } },
            { NavRow(stringResource(R.string.settings_trips), icon = Icons.Filled.Route) { onOpenPage(SettingsPage.Trips) } },
            { NavRow(stringResource(R.string.settings_group_display), icon = Icons.Filled.Tune) { onOpenPage(SettingsPage.Display) } },
            {
                NavRow(stringResource(R.string.settings_group_notifications), icon = Icons.Filled.Notifications) {
                    onOpenPage(SettingsPage.Notifications)
                }
            },
            { NavRow(stringResource(R.string.settings_group_privacy), icon = Icons.Filled.Lock) { onOpenPage(SettingsPage.Privacy) } },
        )
        Spacer(Modifier.height(24.dp))
        GroupedRows(
            { NavRow(stringResource(R.string.settings_group_data), icon = Icons.Filled.ImportExport) { onOpenPage(SettingsPage.Data) } },
            { NavRow(stringResource(R.string.settings_logs), icon = Icons.AutoMirrored.Filled.ReceiptLong) { onOpenPage(SettingsPage.Logs) } },
        )
        Spacer(Modifier.height(24.dp))
        GroupedRows(
            {
                NavRow(
                    stringResource(R.string.discarded_title),
                    subtitle = pluralStringResource(
                        R.plurals.settings_recently_deleted_sub,
                        DISCARDED_RETENTION_DAYS,
                        DISCARDED_RETENTION_DAYS,
                    ),
                    icon = Icons.Filled.Delete,
                ) { onOpenPage(SettingsPage.RecentlyDeleted) }
            },
        )
        if (BuildConfig.DEBUG_SETTINGS) {
            Spacer(Modifier.height(24.dp))
            val context = LocalContext.current
            GroupedRows(
                {
                    SwitchSettingRow(
                        title = stringResource(R.string.settings_debug),
                        checked = DebugTools.enabled,
                        onCheckedChange = { DebugTools.setEnabled(context, it) },
                    )
                },
                {
                    SwitchSettingRow(
                        title = stringResource(R.string.settings_map_layout),
                        checked = MapLayout.enabled,
                        onCheckedChange = { MapLayout.setEnabled(context, it) },
                    )
                },
            )
        }
        Spacer(Modifier.height(32.dp))
        VersionText(MaterialTheme.typography.bodySmall, say)
    }
}

@Composable
internal fun SettingsSubScreen(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    CollapsingBarScaffold(title, onBack, actions = actions) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            content = content,
        )
    }
}

@Composable
internal fun SettingsGroup(
    title: String,
    description: String,
    resetPrefs: List<Pref<*>>,
    rows: @Composable () -> Unit,
) {
    Row(Modifier.minimumInteractiveComponentSize(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (resetPrefs.any { !it.isDefault }) {
            TextButton(onClick = { resetPrefs.forEach { it.reset() } }) {
                Text(stringResource(R.string.settings_reset))
            }
        }
    }
    Text(
        description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    rows()
}

@Composable
internal fun LogsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val entries by DebugLog.entries.collectAsStateWithLifecycle(initialValue = emptyList())
    CollapsingBarScaffold(
        title = stringResource(R.string.logs_title),
        onBack = onBack,
        actions = {
            // The chooser title is chrome and translates; the log body it carries does not.
            val shareLogs = stringResource(R.string.logs_share)
            val scope = rememberCoroutineScope()
            IconButton(onClick = {
                // A stream, not EXTRA_TEXT: the persisted log runs to megabytes, past the binder
                // transaction limit an intent extra is sent under.
                scope.launch(Dispatchers.IO) {
                    val uri = LogExporter.export(context)
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    withContext(Dispatchers.Main) {
                        context.startActivity(Intent.createChooser(share, shareLogs))
                    }
                }
            }) { Icon(Icons.Filled.Share, contentDescription = shareLogs) }
            IconButton(onClick = { DebugLog.clear() }) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.logs_clear),
                )
            }
        },
    ) { inner ->
        if (entries.isEmpty()) {
            EmptyState(
                stringResource(R.string.logs_empty),
                Modifier.padding(inner).fillMaxSize(),
            )
        } else {
            // Newest first so the latest events are visible without scrolling.
            LazyColumn(modifier = Modifier.padding(inner).fillMaxSize().padding(horizontal = 12.dp)) {
                items(entries.asReversed()) { e ->
                    val color = when (e.level) {
                        'E' -> MaterialTheme.colorScheme.error
                        'W' -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Text(
                        "${DebugLog.formatTime(e.timeMillis)}  ${e.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = color,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}

internal enum class SettingsPage { Recording, Trips, Display, Notifications, Privacy, Data, RecentlyDeleted, Logs, About }

@Composable
internal fun NotificationsSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var ongoingShown by remember { mutableStateOf(context.showsNotifications(App.CHANNEL_ID)) }
    var alertShown by remember { mutableStateOf(context.showsNotifications(App.ALERT_CHANNEL_ID)) }
    // Android's settings are the only place either changes.
    LifecycleResumeEffect(context) {
        ongoingShown = context.showsNotifications(App.CHANNEL_ID)
        alertShown = context.showsNotifications(App.ALERT_CHANNEL_ID)
        onPauseOrDispose {}
    }
    NotificationsSettings(ongoingShown, alertShown, context::openNotificationSettings, onBack)
}

@Composable
internal fun NotificationsSettings(
    ongoingShown: Boolean,
    alertShown: Boolean,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsSubScreen(stringResource(R.string.settings_group_notifications), onBack) {
        GroupedRows(
            { OutsideRow(stringResource(R.string.notifications_android_settings), onClick = onOpenSettings) },
        )
        Spacer(Modifier.height(24.dp))
        GroupedRows(
            { FixedSettingRow(stringResource(R.string.channel_tracking), subtitle = null, onOrOff(ongoingShown)) },
            { FixedSettingRow(stringResource(R.string.channel_alerts), subtitle = null, onOrOff(alertShown)) },
        )
    }
}

@Composable
private fun onOrOff(on: Boolean): String = stringResource(if (on) R.string.common_on else R.string.common_off)

@Composable
internal fun DisplaySettingsScreen(
    onBack: () -> Unit,
    unitChoice: UnitChoice,
    onUnitChoice: (UnitChoice) -> Unit,
    onMapShade: (MapShade) -> Unit,
    onSmoothTracks: (Boolean) -> Unit,
) {
    SettingsSubScreen(stringResource(R.string.settings_group_display), onBack) {
        GroupedRows(
            { ChoiceChipsRow(stringResource(R.string.settings_units), UnitChoice.entries, unitChoice, { it.labelRes }, onUnitChoice) },
            {
                ChoiceChipsRow(
                    stringResource(R.string.settings_map_shade),
                    MapShade.entries,
                    LocalMapShade.current,
                    { it.labelRes },
                    onMapShade,
                )
            },
            {
                SwitchSettingRow(
                    title = stringResource(R.string.settings_smooth_tracks),
                    subtitle = stringResource(R.string.settings_smooth_tracks_sub),
                    checked = LocalSmoothTracks.current,
                    onCheckedChange = onSmoothTracks,
                )
            },
        )
    }
}

@Composable
private fun <T> ChoiceChipsRow(
    title: String,
    choices: List<T>,
    selected: T,
    labelRes: (T) -> Int,
    onPick: (T) -> Unit,
) {
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (choice in choices) {
                FilterToggleChip(
                    selected = choice == selected,
                    label = stringResource(labelRes(choice)),
                    onClick = { onPick(choice) },
                )
            }
        }
    }
}

@Composable
internal fun AboutSettingsScreen(say: (String) -> Unit, onBack: () -> Unit) {
    SettingsSubScreen(stringResource(R.string.settings_about), onBack) {
        AppIcon(Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.app_brand),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge,
        )
        VersionText(MaterialTheme.typography.bodyMedium, say)
        Spacer(Modifier.height(24.dp))
        GroupedRows(
            { LinkRow(stringResource(R.string.about_google_play), WebLinks.PLAY, say) },
            { LinkRow(stringResource(R.string.about_privacy_policy), WebLinks.PRIVACY_POLICY, say) },
            { LinkRow(stringResource(R.string.about_website), WebLinks.SITE, say) },
            { LinkRow(stringResource(R.string.about_source_code), WebLinks.SOURCE, say) },
        )
        Spacer(Modifier.height(24.dp))
        AboutCredits()
    }
}

/** Without the map credit's report-an-error link: there is no map here to report on, and every map carries one. */
@Composable
private fun AboutCredits() {
    val link = creditLinks()
    // CC BY 4.0 asks for the credit wherever the work is used, and the timeline's place names are
    // that use.
    CreditLine(annotatedStringResource(R.string.credit_geonames, link(WebLinks.GEONAMES, "GeoNames"), link(WebLinks.CC_BY_4, "CC BY 4.0")))
    CreditLine(annotatedStringResource(R.string.about_credit_map, link(WebLinks.PROTOMAPS, "Protomaps")))
    // ODbL asks for the credit wherever OSM-derived results show: the map, the routes, the search, and
    // the country a place is named in.
    CreditLine(
        annotatedStringResource(
            R.string.about_credit_data,
            link(WebLinks.OSM_COPYRIGHT, "OpenStreetMap"),
            link(WebLinks.ODBL, "ODbL"),
        ),
    )
    CreditLine(annotatedStringResource(R.string.about_credit_routing, link(WebLinks.FOSSGIS_ROUTING, "FOSSGIS")))
    CreditLine(annotatedStringResource(R.string.about_credit_search, link(WebLinks.PHOTON, "Photon")))
}

@Composable
private fun CreditLine(text: AnnotatedString) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun VersionText(style: TextStyle, say: (String) -> Unit) {
    val context = LocalContext.current
    val copied = stringResource(R.string.about_version_copied)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.about_version, BuildIdentity.shown),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    context.copyToClipboard(BuildIdentity.shown) { say(copied) }
                }
                .padding(horizontal = 8.dp, vertical = 2.dp),
            textAlign = TextAlign.Center,
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SettingCaption(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

/** `painterResource` cannot draw an adaptive icon. */
@Composable
private fun AppIcon(modifier: Modifier) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { APP_ICON_SIZE.roundToPx() }
    val icon = remember(sizePx) {
        AppCompatResources.getDrawable(context, R.mipmap.ic_launcher)!!.toBitmap(sizePx, sizePx).asImageBitmap()
    }
    Image(icon, contentDescription = null, modifier = modifier.size(APP_ICON_SIZE))
}

private val APP_ICON_SIZE = 72.dp
