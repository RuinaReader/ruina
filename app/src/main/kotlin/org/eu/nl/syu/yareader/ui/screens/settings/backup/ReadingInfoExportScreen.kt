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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import org.eu.nl.syu.yareader.backup.ReadingInfoExportOptions
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReadingInfoExportScreen(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by viewModel.readingInfoExportState.collectAsState()
    var destination by remember { mutableStateOf<Uri?>(null) }
    var options by remember { mutableStateOf(ReadingInfoExportOptions()) }
    val label = remember(destination) {
        destination?.let { DocumentFile.fromSingleUri(context, it)?.name ?: it.toString() } ?: viewModel.defaultReadingInfoExportPath()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) destination = uri
    }
    LaunchedEffect(Unit) { viewModel.resetReadingInfoExportState() }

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
                    onAction = { if (state.success) onBack() else viewModel.exportReadingInfo(destination = destination, options = options) },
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
                    onClick = { launcher.launch(viewModel.exportReadingInfoFileName(options.compressionEnabled)) }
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

/** The buttons at the bottom of a screen on which something is prepared and then done. */
@Composable
internal fun ChapterActions(action: String, onAction: () -> Unit, onCancel: (() -> Unit)?, enabled: Boolean = true) {
    Row(
        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onCancel != null) TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) }
        Button(onClick = onAction, enabled = enabled, shape = MaterialTheme.shapes.small) {
            Text(text = action, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium)
        }
    }
}
