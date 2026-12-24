/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.ui.screens.settings.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.ui.res.stringResource
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

@Composable
fun BackupRestoreSettings(
    viewModel: SettingsViewModel,
    onExportReadingInfo: () -> Unit,
) {
    val properties by viewModel.properties.collectAsState()

    val importReadingInfoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importReadingInfo(it) }
    }

    val syncDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { viewModel.setSyncDirectory(it) }
    }

    LazyColumn {
        item {
            ClickablePreference(
                title = stringResource(R.string.sync_dir),
                summary = (properties.getProperty(PropNames.App.SYNC_DIR) ?: "").ifEmpty { stringResource(R.string.sync_dir_summary) },
                icon = Icons.Outlined.FolderOpen,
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
                icon = Icons.Outlined.Schedule,
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_FREQUENCY, it) }
            )
            ListPreference(
                title = stringResource(R.string.backup_count),
                currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_COUNT),
                entries = (1..20).associate { it.toString() to it.toString() },
                icon = Icons.Outlined.Storage,
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_COUNT, it) }
            )
            ClickablePreference(
                title = stringResource(R.string.export_reading_info),
                summary = stringResource(R.string.tap_to_export_reading_info),
                icon = Icons.Outlined.UploadFile,
                onClick = onExportReadingInfo
            )
            ClickablePreference(
                title = stringResource(R.string.import_reading_info),
                icon = Icons.Outlined.CloudDownload,
                // Exports are compressed (.json.gz), and every file manager has another name for that type
                onClick = { importReadingInfoLauncher.launch(arrayOf("*/*")) }
            )
        }
    }
}
