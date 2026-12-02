package io.github.valeronm.breadcrumb.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.data.export.BackupExporter
import io.github.valeronm.breadcrumb.ui.ConfirmDialog
import io.github.valeronm.breadcrumb.ui.ImportExportController
import io.github.valeronm.breadcrumb.ui.OperationProgressBar
import io.github.valeronm.breadcrumb.ui.SectionHeading
import io.github.valeronm.breadcrumb.ui.TrackListViewModel
import io.github.valeronm.breadcrumb.ui.format.counted
import io.github.valeronm.breadcrumb.ui.icon
import io.github.valeronm.breadcrumb.ui.timeline.googleImportingCount
import io.github.valeronm.breadcrumb.ui.timeline.restoringCount
import io.github.valeronm.breadcrumb.util.WebLinks
import kotlinx.coroutines.launch

@Composable
internal fun DataSettingsScreen(onBack: () -> Unit, viewModel: TrackListViewModel) {
    val historyEmpty by viewModel.historyEmpty.collectAsStateWithLifecycle()
    val loadable by viewModel.historyLoadable.collectAsStateWithLifecycle()
    val historyBusy by viewModel.importExport.historyBusy.collectAsStateWithLifecycle()
    // A row whose own operation runs shows its progress whatever this says.
    val busy = if (historyBusy) stringResource(R.string.data_load_busy) else null
    val loadBlocked = busy ?: if (loadable) null else stringResource(R.string.data_only_when_empty)
    val exportBlocked = busy ?: if (historyEmpty == false) null else stringResource(R.string.data_nothing_to_export)
    SettingsSubScreen(stringResource(R.string.settings_group_data), onBack) {
        SectionHeading(stringResource(R.string.data_import_section))
        GroupedRows(
            { RestoreRow(viewModel, loadBlocked) },
            { GoogleTimelineRow(viewModel, busy) },
            { ImportTracksRow(viewModel, busy) },
        )
        SectionHeading(stringResource(R.string.data_export_section))
        GroupedRows(
            { ExportBackupRow(viewModel, exportBlocked) },
            {
                LinkRow(
                    stringResource(R.string.data_viewer),
                    WebLinks.VIEWER,
                    say = viewModel::say,
                    subtitle = stringResource(R.string.data_viewer_sub),
                )
            },
            { ExportTracksRow(viewModel, exportBlocked) },
        )
        Spacer(Modifier.height(24.dp))
        GroupedRows({ ClearHistoryRow(viewModel, busy) })
    }
}

@Composable
private fun GroupedRowScope.ImportTracksRow(viewModel: TrackListViewModel, blockedBy: String?) {
    val importProgress by viewModel.importExport.importProgress.collectAsStateWithLifecycle()
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importExport.importGpx(uris)
    }
    val progress = importProgress
    DataActionRow(
        stringResource(R.string.data_import_tracks),
        subtitle = if (progress == null) {
            stringResource(R.string.data_import_idle)
        } else {
            pluralStringResource(
                R.plurals.data_importing,
                progress.imported,
                (progress.filesDone + 1).coerceAtMost(progress.filesTotal),
                progress.filesTotal,
                progress.imported,
            )
        },
        done = progress?.filesDone,
        total = progress?.filesTotal,
        blockedBy = blockedBy,
    ) {
        importLauncher.launch(
            arrayOf(
                "application/gpx+xml", "application/octet-stream",
                "text/xml", "application/xml",
            ),
        )
    }
}

@Composable
private fun GroupedRowScope.DataActionRow(
    label: String,
    subtitle: String,
    done: Int?,
    total: Int?,
    blockedBy: String? = null,
    onClick: () -> Unit,
) {
    val shown = if (done == null && blockedBy != null) blockedBy else subtitle
    NavRow(label, shown, enabled = blockedBy == null && done == null, onClick = onClick)
    if (done != null) {
        Spacer(Modifier.height(8.dp))
        OperationProgressBar(done, total, Modifier.fillMaxWidth())
    }
}

/** Callers format full phrases so pluralization and grammatical agreement stay per-language. */
@Composable
private fun progressSubtitle(
    progress: ImportExportController.OpProgress?,
    idle: String,
    verb: @Composable (done: Int) -> String,
    busy: @Composable (done: Int, total: Int) -> String,
): String = when {
    progress == null -> idle
    progress.tracksTotal != null -> busy(progress.tracksDone, progress.tracksTotal)
    else -> verb(progress.tracksDone)
}

@Composable
private fun GroupedRowScope.ExportTracksRow(viewModel: TrackListViewModel, blockedBy: String?) {
    val progress by viewModel.importExport.gpxExportProgress.collectAsStateWithLifecycle()
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.importExport.exportAll(uri)
    }
    DataActionRow(
        stringResource(R.string.data_export_tracks),
        subtitle = progressSubtitle(
            progress,
            idle = stringResource(R.string.data_export_tracks_idle),
            verb = { stringResource(R.string.data_exporting) },
            busy = { done, total -> stringResource(R.string.data_exporting_progress, done, total) },
        ),
        done = progress?.tracksDone,
        total = progress?.tracksTotal,
        blockedBy = blockedBy,
    ) { exportLauncher.launch(null) }
}

@Composable
private fun rememberBackupLauncher(viewModel: TrackListViewModel): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BackupExporter.MIME_TYPE),
    ) { uri ->
        if (uri != null) viewModel.importExport.exportBackup(uri)
    }
    return { launcher.launch(BackupExporter.fileName(System.currentTimeMillis())) }
}

@Composable
private fun GroupedRowScope.ExportBackupRow(viewModel: TrackListViewModel, blockedBy: String?) {
    val progress by viewModel.importExport.exportProgress.collectAsStateWithLifecycle()
    val backUp = rememberBackupLauncher(viewModel)
    DataActionRow(
        stringResource(R.string.data_backup),
        subtitle = progressSubtitle(
            progress,
            idle = stringResource(R.string.data_backup_idle),
            verb = { stringResource(R.string.data_backup_verb) },
            busy = { done, total -> stringResource(R.string.data_backup_progress, done, total) },
        ),
        done = progress?.tracksDone,
        total = progress?.tracksTotal,
        blockedBy = blockedBy,
        onClick = backUp,
    )
}

@Composable
private fun GroupedRowScope.ClearHistoryRow(viewModel: TrackListViewModel, busyBlocked: String?) {
    val clearable by viewModel.historyClearable.collectAsStateWithLifecycle()
    val progress by viewModel.importExport.clearProgress.collectAsStateWithLifecycle()
    val backUp = rememberBackupLauncher(viewModel)
    var confirming by remember { mutableStateOf(false) }
    DataActionRow(
        stringResource(R.string.data_clear),
        subtitle = stringResource(if (progress == null) R.string.data_clear_idle else R.string.data_clearing),
        done = progress?.tracksDone,
        total = progress?.tracksTotal,
        blockedBy = busyBlocked ?: if (clearable) null else stringResource(R.string.data_nothing_to_clear),
    ) { confirming = true }
    if (!confirming) return
    // Read only while the dialog is up: nothing else on this page keeps the places query running.
    val trips by viewModel.tracks.collectAsStateWithLifecycle()
    val places by viewModel.storedPlaces.collectAsStateWithLifecycle()
    // A frame per case, so each language owns the word order and the verb's agreement; the counts
    // are whole plural phrases, subjects in every frame.
    val t = trips.size
    val p = places.size
    val tripPhrase = pluralStringResource(R.plurals.data_trip_count, t, t)
    val placePhrase = pluralStringResource(R.plurals.data_place_count, p, p)
    val counted = when {
        t > 0 && p > 0 -> stringResource(R.string.data_clear_both, tripPhrase, placePhrase)
        t > 0 -> pluralStringResource(R.plurals.data_clear_trips, t, t)
        p > 0 -> pluralStringResource(R.plurals.data_clear_places, p, p)
        else -> null
    }
    val text = listOfNotNull(counted, stringResource(R.string.data_clear_body)).joinToString(" ")
    ConfirmDialog(
        icon = Icons.Filled.DeleteForever,
        title = stringResource(R.string.data_clear_title),
        text = text,
        confirmLabel = stringResource(R.string.data_clear_confirm),
        onConfirm = {
            confirming = false
            viewModel.importExport.clearHistory()
        },
        onDismiss = { confirming = false },
        secondaryLabel = stringResource(R.string.data_clear_backup_first),
        onSecondary = {
            confirming = false
            backUp()
        },
    )
}

// Octet-stream is what a file manager hands over for an extension it does not recognize. Each
// importer rejects a file that isn't its format.
private val BACKUP_MIME_TYPES =
    arrayOf("application/gzip", "application/x-gzip", "application/octet-stream")

private val GOOGLE_TIMELINE_MIME_TYPES = arrayOf("application/json", "application/octet-stream")

@Composable
private fun GroupedRowScope.RestoreRow(viewModel: TrackListViewModel, blockedBy: String?) {
    val progress by viewModel.importExport.restoreProgress.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importExport.restoreBackup(uri)
    }
    DataActionRow(
        stringResource(R.string.data_restore),
        subtitle = progressSubtitle(
            progress,
            idle = stringResource(R.string.data_restore_idle),
            verb = { done -> restoringCount(done, total = null) },
            busy = { done, total -> restoringCount(done, total) },
        ),
        done = progress?.tracksDone,
        total = progress?.tracksTotal,
        blockedBy = blockedBy,
    ) { launcher.launch(BACKUP_MIME_TYPES) }
}

@Composable
private fun GroupedRowScope.GoogleTimelineRow(viewModel: TrackListViewModel, blockedBy: String?) {
    val progress by viewModel.importExport.googleTimelineImportProgress.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importExport.importGoogleTimeline(uri)
    }
    DataActionRow(
        stringResource(R.string.data_google_import),
        subtitle = progressSubtitle(
            progress,
            idle = stringResource(R.string.data_google_import_idle),
            verb = { stringResource(R.string.data_google_reading) },
            busy = { done, total -> googleImportingCount(done, total) },
        ),
        done = progress?.tracksDone,
        total = progress?.tracksTotal,
        blockedBy = blockedBy,
    ) { launcher.launch(GOOGLE_TIMELINE_MIME_TYPES) }
}
