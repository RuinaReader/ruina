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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.direct.DirectSync
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.screens.library.EditField
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.ui.screens.settings.backup.folderName
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

/** Reading the same books on several devices. */
@Composable
internal fun DeviceSyncSettings(
    viewModel: SettingsViewModel,
    showIncognitoStrip: Boolean,
    onShowQuestions: () -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by DeviceSync.state.collectAsState()
    val properties by viewModel.properties.collectAsState()
    val folder = properties.getProperty(PropNames.App.SYNC_DIR).orEmpty()
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.setSyncDirectory(it) }
    }
    val direct by DirectSync.state.collectAsState()
    var leaving by remember { mutableStateOf<DeviceSync.Device?>(null) }
    var parting by remember { mutableStateOf<DirectSync.Device?>(null) }
    LaunchedEffect(Unit) { DeviceSync.load(context) }

    ChapterScreen(stringResource(R.string.device_sync_title), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            Explanation(stringResource(R.string.device_sync_description))
            if (folder.isEmpty()) {
                ClickablePreference(
                    title = stringResource(R.string.select_sync_folder),
                    summary = stringResource(R.string.device_sync_needs_folder),
                    onClick = { folderLauncher.launch(null) }
                )
            } else {
                SwitchPreference(
                    title = stringResource(R.string.device_sync_switch),
                    summary = stringResource(R.string.device_sync_switch_summary),
                    checked = state.isEnabled,
                    onCheckedChange = { DeviceSync.setEnabled(context, it) }
                )
            }
        }
        if (state.isEnabled && folder.isNotEmpty()) {
            if (state.questions.isNotEmpty()) item {
                ClickablePreference(
                    title = pluralStringResource(R.plurals.sync_questions_waiting, state.questions.size, state.questions.size),
                    summary = stringResource(R.string.sync_questions_open),
                    isHighlighted = true,
                    onClick = onShowQuestions
                )
            }
            item {
                ChapterSection(stringResource(R.string.device_sync_this_device))
                DeviceName(state.name) { DeviceSync.setName(context, it) }
            }
            item { ChapterSection(stringResource(R.string.device_sync_other_devices)) }
            if (state.devices.isEmpty()) item { Explanation(stringResource(R.string.device_sync_no_devices)) }
            items(state.devices, key = { it.id }) { device -> OtherDevice(device, onRemove = { leaving = device }) }
            item {
                val problem = state.problem
                ClickablePreference(
                    title = stringResource(R.string.device_sync_now),
                    summary = when {
                        state.isRunning -> stringResource(R.string.device_sync_running)
                        problem != null -> stringResource(problemText(problem))
                        state.lastRun == 0L -> null
                        else -> stringResource(R.string.device_sync_last_run, whenText(state.lastRun))
                    },
                    enabled = !state.isRunning,
                    onClick = { DeviceSync.runNow(context) }
                )
            }
        }
        if (DirectSync.isPossible && folder.isNotEmpty()) {
            item {
                ChapterSection(stringResource(R.string.direct_title))
                Explanation(stringResource(R.string.direct_description))
            }
            items(direct.devices, key = { "direct." + it.id }) { device -> DirectDevice(device, onRemove = { parting = device }) }
            item {
                ClickablePreference(
                    title = stringResource(R.string.direct_add),
                    summary = stringResource(R.string.direct_add_summary),
                    onClick = onConnect
                )
                if (direct.devices.isNotEmpty()) {
                    SwitchPreference(
                        title = stringResource(R.string.direct_switch),
                        summary = stringResource(R.string.direct_switch_summary),
                        checked = direct.isOn,
                        onCheckedChange = { DirectSync.setOn(context, it) }
                    )
                    SwitchPreference(
                        title = stringResource(R.string.direct_only_nearby),
                        summary = stringResource(R.string.direct_only_nearby_summary),
                        checked = direct.onlyNearby,
                        onCheckedChange = { DirectSync.setOnlyNearby(context, it) }
                    )
                }
            }
        }
        item {
            ChapterSection(stringResource(R.string.device_sync_setup))
            val shared = if (folder.isEmpty()) SyncFolder.BOOKS else "${folderName(folder)}/${SyncFolder.BOOKS}"
            Explanation(stringResource(R.string.device_sync_setup_text, shared))
        }
    }

    parting?.let { device ->
        AlertDialog(
            onDismissRequest = { parting = null },
            title = { Text(stringResource(R.string.device_sync_remove_title, device.name)) },
            text = { Text(stringResource(R.string.direct_remove_text)) },
            confirmButton = {
                TextButton(onClick = {
                    parting = null
                    DirectSync.remove(context, device.id)
                }) { Text(stringResource(R.string.device_sync_remove)) }
            },
            dismissButton = { TextButton(onClick = { parting = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    leaving?.let { device ->
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text(stringResource(R.string.device_sync_remove_title, device.name)) },
            text = { Text(stringResource(R.string.device_sync_remove_text)) },
            confirmButton = {
                TextButton(onClick = {
                    leaving = null
                    DeviceSync.removeDevice(context, device.id)
                }) { Text(stringResource(R.string.device_sync_remove)) }
            },
            dismissButton = { TextButton(onClick = { leaving = null }) { Text(stringResource(R.string.cancel)) } }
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
        label = stringResource(R.string.device_sync_name),
        value = text,
        onValueChange = { text = it.take(DeviceSync.MAX_NAME_LENGTH) },
        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
        trailing = if (text.trim() == name) null else {
            {
                IconButton(onClick = {
                    focus.clearFocus()
                    onChange(text)
                }) { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.save), tint = MaterialTheme.colorScheme.primary) }
            }
        }
    )
}

@Composable
private fun OtherDevice(device: DeviceSync.Device, onRemove: () -> Unit) = DeviceRow(
    name = device.name,
    text = if (device.isTooNew) stringResource(R.string.device_sync_too_new) else stringResource(R.string.device_sync_last_change, whenText(device.updatedAt)),
    isProblem = device.isTooNew,
    onRemove = onRemove
)

@Composable
private fun DirectDevice(device: DirectSync.Device, onRemove: () -> Unit) = DeviceRow(
    name = device.name,
    text = when (device.link) {
        DirectSync.Link.Direct -> stringResource(R.string.direct_link_direct)
        DirectSync.Link.Relayed -> stringResource(R.string.direct_link_relayed)
        DirectSync.Link.Connecting -> stringResource(R.string.direct_link_connecting)
        DirectSync.Link.Away -> if (device.lastMet == 0L) stringResource(R.string.direct_link_never) else stringResource(R.string.direct_link_away, whenText(device.lastMet))
    },
    isProblem = false,
    onRemove = onRemove
)

@Composable
private fun DeviceRow(name: String, text: String, isProblem: Boolean, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN - 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(text = name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.device_sync_remove_title, name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun problemText(problem: DeviceSync.Problem) = when (problem) {
    DeviceSync.Problem.NoFolder -> R.string.device_sync_problem_folder
    DeviceSync.Problem.CannotWrite -> R.string.device_sync_problem_write
    DeviceSync.Problem.Database -> R.string.device_sync_problem_database
}

/** "Today, 21:40" or a date. */
@Composable
internal fun whenText(time: Long): String {
    val context = LocalContext.current
    return remember(time) {
        DateUtils.getRelativeDateTimeString(context, time, DateUtils.DAY_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
    }
}
