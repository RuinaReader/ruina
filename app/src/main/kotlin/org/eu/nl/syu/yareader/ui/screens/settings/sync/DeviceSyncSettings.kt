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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import java.text.DateFormat

/** Reading the same books on several devices: who they are, and whether they all have the same. */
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
    val direct by DirectSync.state.collectAsState()
    val properties by viewModel.properties.collectAsState()
    val folder = properties.getProperty(PropNames.App.SYNC_DIR).orEmpty()
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.setSyncDirectory(it) }
    }
    var isInOptions by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { DeviceSync.load(context) }
    if (isInOptions) {
        BackHandler { isInOptions = false }
        DeviceOptions(state, direct, folder, showIncognitoStrip) { isInOptions = false }
        return
    }

    val others = otherDevices(state, direct)
    ChapterScreen(stringResource(R.string.device_sync_title), onBack, showIncognitoStrip = showIncognitoStrip) {
        if (folder.isEmpty()) item {
            Explanation(stringResource(R.string.device_sync_description))
            ClickablePreference(
                title = stringResource(R.string.select_sync_folder),
                summary = stringResource(R.string.device_sync_needs_folder),
                onClick = { folderLauncher.launch(null) }
            )
        } else {
            item {
                if (others.isEmpty()) Explanation(stringResource(R.string.device_sync_description))
                else {
                    val here = MappedDevice(state.id, state.name, stringResource(R.string.device_sync_this_device), isTablet())
                    DeviceMap(
                        listOf(here) + others.map { MappedDevice(it.id, it.name, it.note(), it.isTablet) },
                        tie = { a, b -> tieOf(state, a, b) },
                        onOpen = { opened = it },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                    Verdict(state, others, onShowQuestions)
                }
            }
            item {
                Column(Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp)) {
                    if (DirectSync.isPossible) {
                        if (others.isEmpty()) Button(onConnect, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.direct_add)) }
                        else OutlinedButton(onConnect, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.direct_add_another)) }
                    }
                    TextButton({ isInOptions = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.device_sync_options)) }
                }
            }
        }
    }

    opened?.let { id ->
        if (id == state.id) {
            opened = null
            isInOptions = true
        } else others.firstOrNull { it.id == id }?.let { DeviceDetails(it, tieOf(state, state.id, id)) { opened = null } }
    }
}

/** A device however it is connected. */
private class OtherDevice(val id: String, val name: String, val isTablet: Boolean, val link: DirectSync.Link?, val lastMet: Long, val updatedAt: Long, val isTooNew: Boolean)

private fun otherDevices(state: DeviceSync.State, direct: DirectSync.State): List<OtherDevice> {
    val known = state.devices.associateBy { it.id }
    val peers = if (direct.isOn) direct.devices.associateBy { it.id } else emptyMap()
    return (peers.keys + known.keys.takeIf { state.isEnabled }.orEmpty()).map { id ->
        val file = known[id]
        val peer = peers[id]
        OtherDevice(id, peer?.name ?: file!!.name, file?.kind == "tablet", peer?.link, peer?.lastMet ?: 0L, file?.updatedAt ?: 0L, file?.isTooNew == true)
    }.sortedBy { it.name.lowercase() }
}

private fun tieOf(state: DeviceSync.State, a: String, b: String): Tie {
    val here = state.id
    val other = if (a == here) b else if (b == here) a else null
    if (other != null && state.questions.any { question -> question.versions.any { it.deviceId == other } }) return Tie.Disagree
    val device = state.devices.firstOrNull { it.id == (other ?: a) } ?: return Tie.Behind
    return if ((if (other != null) here else b) in device.same) Tie.Same else Tie.Behind
}

@Composable
private fun isTablet() = LocalConfiguration.current.smallestScreenWidthDp >= 600

/** How it is connected, in a few words. */
@Composable
private fun OtherDevice.note(): String = when (link) {
    DirectSync.Link.Direct, DirectSync.Link.Relayed -> stringResource(R.string.direct_link_direct)
    DirectSync.Link.Connecting -> stringResource(R.string.direct_link_connecting)
    DirectSync.Link.Away -> if (lastMet == 0L) stringResource(R.string.direct_link_never) else stringResource(R.string.direct_link_away, shortTime(lastMet))
    null -> stringResource(R.string.device_sync_by_syncthing)
}

/** The picture in one sentence. */
@Composable
private fun Verdict(state: DeviceSync.State, others: List<OtherDevice>, onShowQuestions: () -> Unit) {
    val problem = state.problem
    val behind = others.filter { tieOf(state, state.id, it.id) == Tie.Behind }
    val tooNew = others.firstOrNull { it.isTooNew }
    val (title, text) = when {
        problem != null -> stringResource(R.string.sync_status_problem) to stringResource(problemText(problem))
        state.questions.isNotEmpty() ->
            pluralStringResource(R.plurals.sync_questions_waiting, state.questions.size, state.questions.size) to stringResource(R.string.sync_questions_open)
        tooNew != null -> tooNew.name to stringResource(R.string.device_sync_too_new)
        behind.isNotEmpty() -> stringResource(R.string.device_sync_behind, behind.joinToString { it.name }) to
            stringResource(if (behind.any { it.link != null }) R.string.device_sync_behind_direct else R.string.device_sync_behind_syncthing)
        else -> stringResource(R.string.device_sync_same) to pluralStringResource(R.plurals.device_sync_same_books, state.books, state.books)
    }
    val needsAnswer = problem == null && state.questions.isNotEmpty()
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = if (needsAnswer) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (needsAnswer) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        enabled = needsAnswer,
        onClick = onShowQuestions
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontFamily = Literata, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = .8f))
        }
    }
}

@Composable
private fun DeviceDetails(device: OtherDevice, tie: Tie, onClose: () -> Unit) {
    val context = LocalContext.current
    var isLeaving by remember { mutableStateOf(false) }
    val lines = if (isLeaving) listOf(stringResource(if (device.link != null) R.string.direct_remove_text else R.string.device_sync_remove_text))
    else listOfNotNull(
        when (device.link) {
            DirectSync.Link.Relayed -> stringResource(R.string.direct_link_relayed)
            null -> stringResource(R.string.device_sync_by_syncthing_long)
            else -> device.note()
        },
        stringResource(if (tie == Tie.Same) R.string.device_sync_has_same else if (tie == Tie.Behind) R.string.device_sync_has_not_latest else R.string.sync_questions_open),
        if (device.updatedAt > 0) stringResource(R.string.device_sync_last_change, whenText(device.updatedAt)) else null
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (isLeaving) stringResource(R.string.device_sync_remove_title, device.name) else device.name) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { lines.forEach { Text(it) } } },
        confirmButton = {
            if (!isLeaving) TextButton(onClose) { Text(stringResource(R.string.done)) }
            else TextButton({
                if (device.link != null) DirectSync.remove(context, device.id) else DeviceSync.removeDevice(context, device.id)
                onClose()
            }) { Text(stringResource(R.string.device_sync_remove)) }
        },
        dismissButton = {
            if (isLeaving) TextButton(onClose) { Text(stringResource(R.string.cancel)) }
            else TextButton({ isLeaving = true }) { Text(stringResource(R.string.device_sync_remove)) }
        }
    )
}

@Composable
private fun DeviceOptions(state: DeviceSync.State, direct: DirectSync.State, folder: String, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    ChapterScreen(stringResource(R.string.device_sync_options), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            DeviceName(state.name) { DeviceSync.setName(context, it) }
            SwitchPreference(
                title = stringResource(R.string.device_sync_switch),
                summary = stringResource(R.string.device_sync_switch_summary),
                checked = state.isEnabled,
                onCheckedChange = { DeviceSync.setEnabled(context, it) }
            )
            if (state.isEnabled) ClickablePreference(
                title = stringResource(R.string.device_sync_now),
                summary = when {
                    state.isRunning -> stringResource(R.string.device_sync_running)
                    state.lastRun == 0L -> null
                    else -> stringResource(R.string.device_sync_last_run, whenText(state.lastRun))
                },
                enabled = !state.isRunning,
                onClick = { DeviceSync.runNow(context) }
            )
        }
        if (direct.devices.isNotEmpty()) item {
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
        item {
            ChapterSection(stringResource(R.string.device_sync_setup))
            Explanation(stringResource(R.string.device_sync_setup_text, "${folderName(folder)}/${SyncFolder.BOOKS}"))
        }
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

private fun problemText(problem: DeviceSync.Problem) = when (problem) {
    DeviceSync.Problem.NoFolder -> R.string.device_sync_problem_folder
    DeviceSync.Problem.CannotWrite -> R.string.device_sync_problem_write
    DeviceSync.Problem.Database -> R.string.device_sync_problem_database
}

/** The time if it was today, or else the date. */
@Composable
private fun shortTime(time: Long): String = remember(time) {
    DateUtils.formatSameDayTime(time, System.currentTimeMillis(), DateFormat.MEDIUM, DateFormat.SHORT).toString()
}

/** "Today, 21:40" or a date. */
@Composable
internal fun whenText(time: Long): String {
    val context = LocalContext.current
    return remember(time) {
        DateUtils.getRelativeDateTimeString(context, time, DateUtils.DAY_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
    }
}
