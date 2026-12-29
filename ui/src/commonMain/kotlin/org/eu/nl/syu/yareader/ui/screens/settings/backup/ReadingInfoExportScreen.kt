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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.backup.ReadingInfoExportOptions
import org.eu.nl.syu.yareader.ui.components.ChapterActions
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.platform.rememberSavePicker
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.viewmodel.BackupTransfer
import org.jetbrains.compose.resources.stringResource

@Composable
fun ReadingInfoExportScreen(backups: BackupTransfer, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val state by backups.exportState.collectAsState()
    var destination by remember { mutableStateOf<String?>(null) }
    var options by remember { mutableStateOf(ReadingInfoExportOptions()) }
    val label = remember(destination) { destination?.let(backups.files::nameOf) ?: backups.files.defaultDestination }
    val pickDestination = rememberSavePicker { destination = it }
    LaunchedEffect(Unit) { backups.resetExport() }

    val subtitle = when {
        state.inProgress -> Res.string.exporting_reading_info
        state.success -> Res.string.successfully_exported
        else -> Res.string.export_reading_info_summary
    }
    ChapterScreen(
        title = stringResource(Res.string.export_reading_info),
        subtitle = stringResource(subtitle),
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip,
        bar = if (state.inProgress) null else {
            {
                ChapterActions(
                    action = stringResource(if (state.success) Res.string.done else Res.string.export),
                    onAction = { if (state.success) onBack() else backups.export(destination, options) },
                    onCancel = onBack.takeUnless { state.success }
                )
            }
        }
    ) {
        if (state.inProgress) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 20.dp)) }
        } else if (state.success) {
            item {
                Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.export_destination), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = state.destinationLabel ?: label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            state.errorMessage?.let { message ->
                item {
                    Text(
                        text = message,
                        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            item {
                ChapterSection(stringResource(Res.string.what_to_export))
                SwitchPreference(
                    title = stringResource(Res.string.export_book_information),
                    checked = options.bookInformation,
                    onCheckedChange = { options = options.copy(bookInformation = it) }
                )
                SwitchPreference(
                    title = stringResource(Res.string.export_reading_history),
                    checked = options.readingHistory,
                    onCheckedChange = { options = options.copy(readingHistory = it) }
                )
                SwitchPreference(
                    title = stringResource(Res.string.export_app_settings),
                    checked = options.appSettings,
                    onCheckedChange = { options = options.copy(appSettings = it) }
                )
            }
            item {
                ChapterSection(stringResource(Res.string.export_file))
                ClickablePreference(
                    title = stringResource(Res.string.export_destination),
                    summary = label,
                    onClick = { pickDestination(backups.exportFileName(options.compressionEnabled)) }
                )
                SwitchPreference(
                    title = stringResource(Res.string.export_compression),
                    checked = options.compressionEnabled,
                    onCheckedChange = { options = options.copy(compressionEnabled = it) }
                )
            }
        }
    }
}
