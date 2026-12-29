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
package org.eu.nl.syu.yareader.ui.screens.settings.sync

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.EditField
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.ui.screens.settings.backup.folderName
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Reading the same books on several devices. */
@Composable
internal fun DeviceSyncSettings(
    viewModel: SettingsViewModel,
    showIncognitoStrip: Boolean,
    onShowQuestions: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by DeviceSync.current.state.collectAsState()
    val properties by viewModel.properties.collectAsState()
    val folder = properties.getProperty(PropNames.App.SYNC_DIR).orEmpty()
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.setSyncDirectory(it) }
    }
    var leaving by remember { mutableStateOf<DeviceSync.Device?>(null) }
    LaunchedEffect(Unit) { DeviceSync.current.load() }

    ChapterScreen(stringResource(Res.string.device_sync_title), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            Explanation(stringResource(Res.string.device_sync_description))
            if (folder.isEmpty()) {
                ClickablePreference(
                    title = stringResource(Res.string.select_sync_folder),
                    summary = stringResource(Res.string.device_sync_needs_folder),
                    onClick = { folderLauncher.launch(null) }
                )
            } else {
                SwitchPreference(
                    title = stringResource(Res.string.device_sync_switch),
                    summary = stringResource(Res.string.device_sync_switch_summary),
                    checked = state.isEnabled,
                    onCheckedChange = { DeviceSync.current.setEnabled(it) }
                )
            }
        }
        if (state.isEnabled && folder.isNotEmpty()) {
            if (state.questions.isNotEmpty()) item {
                ClickablePreference(
                    title = pluralStringResource(Res.plurals.sync_questions_waiting, state.questions.size, state.questions.size),
                    summary = stringResource(Res.string.sync_questions_open),
                    isHighlighted = true,
                    onClick = onShowQuestions
                )
            }
            item {
                ChapterSection(stringResource(Res.string.device_sync_this_device))
                DeviceName(state.name) { DeviceSync.current.setName(it) }
            }
            item { ChapterSection(stringResource(Res.string.device_sync_other_devices)) }
            if (state.devices.isEmpty()) item { Explanation(stringResource(Res.string.device_sync_no_devices)) }
            items(state.devices, key = { it.id }) { device -> OtherDevice(device, onRemove = { leaving = device }) }
            item {
                val problem = state.problem
                ClickablePreference(
                    title = stringResource(Res.string.device_sync_now),
                    summary = when {
                        state.isRunning -> stringResource(Res.string.device_sync_running)
                        problem != null -> stringResource(problemText(problem))
                        state.lastRun == 0L -> null
                        else -> stringResource(Res.string.device_sync_last_run, whenText(state.lastRun))
                    },
                    enabled = !state.isRunning,
                    onClick = { DeviceSync.current.runNow() }
                )
            }
        }
        item {
            ChapterSection(stringResource(Res.string.device_sync_setup))
            val shared = if (folder.isEmpty()) SyncFolder.BOOKS else "${folderName(folder)}/${SyncFolder.BOOKS}"
            Explanation(stringResource(Res.string.device_sync_setup_text, shared))
        }
    }

    leaving?.let { device ->
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text(stringResource(Res.string.device_sync_remove_title, device.name)) },
            text = { Text(stringResource(Res.string.device_sync_remove_text)) },
            confirmButton = {
                TextButton(onClick = {
                    leaving = null
                    DeviceSync.current.removeDevice(device.id)
                }) { Text(stringResource(Res.string.device_sync_remove)) }
            },
            dismissButton = { TextButton(onClick = { leaving = null }) { Text(stringResource(Res.string.cancel)) } }
        )
    }
}

@Composable
private fun Explanation(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun DeviceName(name: String, onChange: (String) -> Unit) {
    var text by rememberSaveable(name) { mutableStateOf(name) }
    val focus = LocalFocusManager.current
    EditField(
        label = stringResource(Res.string.device_sync_name),
        value = text,
        onValueChange = { text = it.take(DeviceSync.MAX_NAME_LENGTH) },
        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
        trailing = if (text.trim() == name) null else {
            {
                IconButton(onClick = {
                    focus.clearFocus()
                    onChange(text)
                }) { Icon(Icons.Filled.Check, contentDescription = stringResource(Res.string.save), tint = MaterialTheme.colorScheme.primary) }
            }
        }
    )
}

@Composable
private fun OtherDevice(device: DeviceSync.Device, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN - 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(text = device.name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (device.isTooNew) stringResource(Res.string.device_sync_too_new)
                else stringResource(Res.string.device_sync_last_change, whenText(device.updatedAt)),
                style = MaterialTheme.typography.bodyMedium,
                color = if (device.isTooNew) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(Res.string.device_sync_remove_title, device.name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun problemText(problem: DeviceSync.Problem) = when (problem) {
    DeviceSync.Problem.NoFolder -> Res.string.device_sync_problem_folder
    DeviceSync.Problem.CannotWrite -> Res.string.device_sync_problem_write
    DeviceSync.Problem.Database -> Res.string.device_sync_problem_database
}

/** "Today, 21:40" or a date. */
@Composable
internal fun whenText(time: Long): String {
    val context = LocalContext.current
    return remember(time) {
        DateUtils.getRelativeDateTimeString(context, time, DateUtils.DAY_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
    }
}
