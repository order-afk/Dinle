package app.dinle.ui.backup

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.R
import app.dinle.backup.RestorePreview
import app.dinle.backup.RestoreSummary
import app.dinle.ui.common.SectionTitle
import app.dinle.ui.common.SettingsGroup
import app.dinle.ui.common.screenMargin
import app.dinle.ui.settings.SettingsSupporting
import app.dinle.ui.settings.SettingsSwitchRow
import app.dinle.ui.theme.TABULAR_NUMS
import java.text.DateFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/**
 * Settings → Backup and restore (spec §8.1). Navigator is frozen, so Settings hosts this page itself; [onBack] returns
 * there. Leaving drops a preview that was never confirmed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: BackupViewModel = viewModel(
        factory = viewModelFactory { initializer { BackupViewModel(container.backupService, container.appScope) } },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val leave = {
        vm.leave()
        onBack()
    }
    BackHandler(enabled = true, onBack = leave)

    // One launcher per format: CreateDocument fixes its MIME type when it is built, and the launcher that returned
    // decides what is written (the toggle may have been reset if the process died while the picker was open).
    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_JSON_MIME)) { uri ->
        uri?.let { vm.export(it, includeEpubs = false) }
    }
    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_ZIP_MIME)) { uri ->
        uri?.let { vm.export(it, includeEpubs = true) }
    }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::prepareRestore) }
    val resources = LocalResources.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = screenMargin())
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 24.dp),
        ) {
            SectionTitle(stringResource(R.string.backup_export_heading))
            SettingsGroup(
                listOf(
                    { BodyText(stringResource(R.string.backup_export_body)) },
                    {
                        SettingsSwitchRow(
                            title = stringResource(R.string.backup_include_epubs),
                            detail = includeEpubsDetail(
                                sizeText = state.epubBytes?.takeIf { state.includeEpubs }?.let { bytes ->
                                    stringResource(R.string.backup_include_epubs_size, Formatter.formatShortFileSize(LocalContext.current, bytes))
                                },
                                fontsHint = stringResource(R.string.backup_export_fonts),
                            ),
                            checked = state.includeEpubs,
                            onChange = vm::setIncludeEpubs,
                            enabled = state.canExport,
                        )
                    },
                    {
                        ExportAction(
                            phase = state.export,
                            enabled = state.canExport,
                            onExport = {
                                val name = resources.getString(backupFileNameRes(state.includeEpubs), backupFileDate(LocalDate.now()))
                                if (state.includeEpubs) saveZip.launch(name) else saveJson.launch(name)
                            },
                        )
                    },
                ),
            )

            SectionTitle(stringResource(R.string.backup_restore_heading))
            SettingsGroup(
                listOf(
                    {
                        RestoreAction(
                            phase = state.restore,
                            enabled = state.canPickRestore,
                            onPick = { pickBackup.launch(RESTORE_MIME_TYPES) },
                            onDismissError = vm::acknowledgeRestore,
                        )
                    },
                ),
            )

            when (val phase = state.restore) {
                is RestorePhase.Preview -> PreviewCard(
                    preview = phase.preview,
                    restorePrefs = phase.restorePrefs,
                    onRestorePrefs = vm::setRestorePrefs,
                    onCancel = vm::cancelPreview,
                    onConfirm = vm::confirmRestore,
                )
                is RestorePhase.Result -> ResultCard(phase.summary, onDone = vm::acknowledgeRestore)
                else -> Unit
            }
        }
    }
}

@Composable
private fun BodyText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    )
}

@Composable
private fun ExportAction(phase: ExportPhase, enabled: Boolean, onExport: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        ProgressButton(
            label = stringResource(if (phase == ExportPhase.Busy) R.string.backup_exporting else R.string.backup_export_action),
            busy = phase == ExportPhase.Busy,
            enabled = enabled,
            onClick = onExport,
        )
        when (phase) {
            is ExportPhase.Done -> StatusLine(stringResource(R.string.backup_export_done), isError = false)
            is ExportPhase.Failed -> StatusLine(stringResource(backupErrorText(phase.error)), isError = true)
            else -> Unit
        }
    }
}

@Composable
private fun RestoreAction(phase: RestorePhase, enabled: Boolean, onPick: () -> Unit, onDismissError: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            stringResource(R.string.backup_restore_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        val busyLabel = when (phase) {
            RestorePhase.Reading -> R.string.backup_reading
            RestorePhase.Restoring -> R.string.backup_restoring
            else -> null
        }
        ProgressButton(
            label = stringResource(busyLabel ?: R.string.backup_restore_action),
            busy = busyLabel != null,
            enabled = enabled,
            onClick = onPick,
        )
        if (phase is RestorePhase.Failed) {
            StatusLine(stringResource(backupErrorText(phase.error)), isError = true)
            TextButton(onClick = onDismissError, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_ok))
            }
        }
    }
}

/** A full-width filled button that shows a spinner and its busy label while work runs. */
@Composable
private fun ProgressButton(label: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        if (busy) {
            CircularProgressIndicator(
                Modifier.padding(end = 12.dp).size(18.dp),
                strokeWidth = 2.dp,
                color = LocalContentColor.current,
            )
        }
        Text(label)
    }
}

/** Announced by TalkBack when it appears: the outcome of work the user started and is waiting on. */
@Composable
private fun StatusLine(text: String, isError: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun PreviewCard(
    preview: RestorePreview,
    restorePrefs: Boolean,
    onRestorePrefs: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val locale = currentLocale()
    val date = remember(preview.exportedAtEpochMs, locale) {
        DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(preview.exportedAtEpochMs))
    }
    val rows = buildList<@Composable () -> Unit> {
        add { CardTitle(stringResource(R.string.backup_preview_title, date)) }
        add { CountRow(stringResource(R.string.backup_preview_books), preview.books) }
        if (preview.showsEpubs()) add { CountRow(stringResource(R.string.backup_preview_epubs), preview.epubs) }
        if (preview.showsFonts()) add { CountRow(stringResource(R.string.backup_preview_fonts), preview.fonts) }
        add { CountRow(stringResource(R.string.backup_preview_quotes), preview.bookmarks) }
        add { CountRow(stringResource(R.string.backup_preview_sessions), preview.sessions) }
        add { CountRow(stringResource(R.string.backup_preview_rules), preview.rules) }
        if (preview.hasPreferences) {
            add { CheckRow(stringResource(R.string.backup_preview_restore_prefs), restorePrefs, onRestorePrefs) }
        }
        add {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                SettingsSupporting(stringResource(R.string.backup_preview_note))
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.backup_preview_cancel)) }
                    Button(onClick = onConfirm) { Text(stringResource(R.string.backup_preview_confirm)) }
                }
            }
        }
    }
    SettingsGroup(rows, Modifier.padding(top = 16.dp))
}

@Composable
private fun ResultCard(summary: RestoreSummary, onDone: () -> Unit) {
    val rows = buildList<@Composable () -> Unit> {
        add { CardTitle(stringResource(R.string.backup_result_title), live = true) }
        add { CountRow(stringResource(R.string.backup_result_linked), summary.booksLinked) }
        add { CountRow(stringResource(R.string.backup_result_pending), summary.booksPending) }
        add { CountRow(stringResource(R.string.backup_result_quotes), summary.bookmarksAdded) }
        add { CountRow(stringResource(R.string.backup_result_sessions), summary.sessionsAdded) }
        add { CountRow(stringResource(R.string.backup_result_rules), summary.rulesAdded) }
        if (summary.showsFonts()) add { CountRow(stringResource(R.string.backup_result_fonts), summary.fontsAdded) }
        add {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
                Button(onClick = onDone) { Text(stringResource(R.string.backup_result_done)) }
            }
        }
    }
    SettingsGroup(rows, Modifier.padding(top = 16.dp))
}

@Composable
private fun CardTitle(text: String, live: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .semantics {
                heading()
                if (live) liveRegion = LiveRegionMode.Polite
            },
    )
}

/** Label on the left, the count on the right in tabular figures, grouped for the current locale. */
@Composable
private fun CountRow(label: String, count: Int) {
    val locale = currentLocale()
    val number = remember(count, locale) { NumberFormat.getIntegerInstance(locale).format(count) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 16.dp))
        Text(number, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS))
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun currentLocale(): Locale = LocalResources.current.configuration.locales[0]
