/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import org.eu.nl.syu.yareader.ui.screens.settings.sync.DeletedBooksScreen
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BackupRestoreSettings(
    viewModel: SettingsViewModel,
    showIncognitoStrip: Boolean,
    onExportReadingInfo: () -> Unit,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importReadingInfo(it) }
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.setSyncDirectory(it) }
    }

    var isInTrash by rememberSaveable { mutableStateOf(false) }
    if (isInTrash) return DeletedBooksScreen(viewModel, showIncognitoStrip) { isInTrash = false }
    ChapterScreen(stringResource(Res.string.category_backup_restore), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ChapterSection(stringResource(Res.string.backup_section_folder))
            val folder = properties.getProperty(PropNames.App.SYNC_DIR).orEmpty()
            ClickablePreference(
                title = stringResource(Res.string.sync_dir),
                summary = if (folder.isEmpty()) stringResource(Res.string.sync_dir_summary) else folderName(folder),
                onClick = { folderLauncher.launch(null) }
            )
            if (folder.isNotEmpty()) ClickablePreference(
                title = stringResource(Res.string.deleted_books),
                summary = stringResource(Res.string.deleted_books_summary),
                onClick = { isInTrash = true }
            )
            ListPreference(
                title = stringResource(Res.string.backup_frequency),
                currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_FREQUENCY),
                entries = mapOf(
                    "0" to stringResource(Res.string.backup_manual),
                    "1" to stringResource(Res.string.backup_6h),
                    "2" to stringResource(Res.string.backup_12h),
                    "3" to stringResource(Res.string.backup_daily),
                    "4" to stringResource(Res.string.backup_2d),
                    "5" to stringResource(Res.string.backup_weekly)
                ),
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_FREQUENCY, it) }
            )
            ListPreference(
                title = stringResource(Res.string.backup_count),
                currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_COUNT),
                entries = (1..20).associate { it.toString() to it.toString() },
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_COUNT, it) }
            )
        }
        item {
            ChapterSection(stringResource(Res.string.backup_section_file))
            ClickablePreference(
                title = stringResource(Res.string.export_reading_info),
                summary = stringResource(Res.string.export_reading_info_summary),
                onClick = onExportReadingInfo
            )
            ClickablePreference(
                title = stringResource(Res.string.import_reading_info),
                summary = stringResource(Res.string.import_reading_info_summary),
                // Exports are compressed (.json.gz), and every file manager has another name for that type
                onClick = { importLauncher.launch(arrayOf("*/*")) }
            )
        }
    }
}

/** What the user called the folder: the address of it says more than anybody wants to know. */
internal fun folderName(address: String): String =
    Uri.decode(Uri.parse(address).lastPathSegment ?: address).substringAfter(':').trim('/').ifEmpty { Uri.decode(address) }
