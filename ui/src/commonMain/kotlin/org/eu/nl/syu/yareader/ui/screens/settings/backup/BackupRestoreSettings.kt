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

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.eu.nl.syu.yareader.backup.ReadingInfoImportPreview
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.platform.rememberBackupPicker
import org.eu.nl.syu.yareader.ui.platform.rememberFolderPicker
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsModel
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsSubScreen
import org.eu.nl.syu.yareader.ui.screens.settings.sync.DeletedBooksScreen
import org.eu.nl.syu.yareader.viewmodel.BackupTransfer
import org.jetbrains.compose.resources.stringResource

/** Backups, or what the one that was just chosen would change. */
@Composable
fun BackupPage(viewModel: SettingsModel, backups: BackupTransfer, showIncognitoStrip: Boolean, onExportReadingInfo: () -> Unit, onBack: () -> Unit) {
    val preview by backups.importPreview.collectAsState()
    if (preview.isReviewing) ReadingInfoImportReviewScreen(backups, showIncognitoStrip, onBack)
    else BackupRestoreSettings(viewModel, backups, showIncognitoStrip, onExportReadingInfo, onBack)
}

private val ReadingInfoImportPreview.isReviewing get() = loading || committing || conflicts.isNotEmpty() || errorMessage != null

/** @return true if the way back from [screen] ended something there, or can't be gone now */
fun BackupTransfer.staysOn(screen: SettingsSubScreen): Boolean {
    when {
        screen is SettingsSubScreen.BackupRestore && importPreview.value.isReviewing -> cancelImport()
        screen is SettingsSubScreen.ExportReadingInfo && exportState.value.inProgress -> Unit
        else -> return false
    }
    return true
}

/** What there is to say after an import. */
@Composable
fun ImportSummary(backups: BackupTransfer) {
    val message = backups.summary.collectAsState().value ?: return
    AlertDialog(
        onDismissRequest = backups::dismissSummary,
        title = { Text(stringResource(Res.string.import_summary_dialog_title)) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = backups::dismissSummary) { Text(stringResource(Res.string.close)) } }
    )
}

@Composable
private fun BackupRestoreSettings(
    viewModel: SettingsModel,
    backups: BackupTransfer,
    showIncognitoStrip: Boolean,
    onExportReadingInfo: () -> Unit,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()
    val pickBackup = rememberBackupPicker(backups::import)
    val pickFolder = rememberFolderPicker(viewModel::chooseFolder)

    var isInTrash by rememberSaveable { mutableStateOf(false) }
    if (isInTrash) return DeletedBooksScreen(viewModel, showIncognitoStrip) { isInTrash = false }
    ChapterScreen(stringResource(Res.string.category_backup_restore), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ChapterSection(stringResource(Res.string.backup_section_folder))
            val folder = properties.getProperty(PropNames.App.SYNC_DIR).orEmpty()
            ClickablePreference(
                title = stringResource(Res.string.sync_dir),
                summary = if (folder.isEmpty()) stringResource(Res.string.sync_dir_summary) else viewModel.nameOfFolder(folder),
                onClick = pickFolder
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
                onClick = pickBackup
            )
        }
    }
}
