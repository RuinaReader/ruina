package org.eu.nl.syu.yareader.ui.screens.settings.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.PropNames
import org.eu.nl.syu.yareader.backup.BackupFileNames
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun BackupRestoreSettings(viewModel: SettingsViewModel) {
    val properties by viewModel.properties.collectAsState()
    var showImportModeDialog by remember { mutableStateOf(false) }
    var pendingMergeMode by remember { mutableStateOf(true) }

    val exportReadingInfoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { viewModel.exportReadingInfo(it) }
    }

    val importReadingInfoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importReadingInfo(it, pendingMergeMode) }
    }

    val syncDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { viewModel.setSyncDirectory(it) }
    }

    if (showImportModeDialog) {
        AlertDialog(
            onDismissRequest = { showImportModeDialog = false },
            title = { Text(stringResource(R.string.import_mode_title)) },
            text = {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                pendingMergeMode = true
                                showImportModeDialog = false
                                importReadingInfoLauncher.launch(arrayOf("application/json", "application/octet-stream"))
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(
                            selected = true,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.import_mode_merge),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.import_mode_merge_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                pendingMergeMode = false
                                showImportModeDialog = false
                                importReadingInfoLauncher.launch(arrayOf("application/json", "application/octet-stream"))
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(
                            selected = false,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.import_mode_overwrite),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.import_mode_overwrite_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }

    LazyColumn {
        item {
            ClickablePreference(
                title = stringResource(R.string.sync_dir),
                summary = (properties.getProperty(PropNames.App.SYNC_DIR) ?: "").ifEmpty { stringResource(R.string.sync_dir_summary) },
                onClick = { syncDirLauncher.launch(null) }
            )
            ListPreference(
                title = stringResource(R.string.backup_frequency),
                currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_FREQUENCY),
                entries = mapOf(
                    "0" to stringResource(R.string.backup_manual),
                    "1" to stringResource(R.string.backup_6h),
                    "2" to stringResource(R.string.backup_12h),
                    "3" to stringResource(R.string.backup_daily),
                    "4" to stringResource(R.string.backup_2d),
                    "5" to stringResource(R.string.backup_weekly)
                ),
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_FREQUENCY, it) }
            )
            ListPreference(
                title = stringResource(R.string.backup_count),
                currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_COUNT),
                entries = (1..20).associate { it.toString() to it.toString() },
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_COUNT, it) }
            )
            ClickablePreference(
                title = stringResource(R.string.export_reading_info),
                onClick = {
                    val fileName = BackupFileNames.fileName(false)
                    exportReadingInfoLauncher.launch(fileName)
                }
            )
            ClickablePreference(
                title = stringResource(R.string.import_reading_info),
                onClick = {
                    showImportModeDialog = true
                }
            )
        }
    }
}
