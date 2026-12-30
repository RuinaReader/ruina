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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.BookMode
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.direct.DirectSync
import org.eu.nl.syu.yareader.ui.components.Choice
import org.eu.nl.syu.yareader.ui.components.ChoiceBlock
import org.eu.nl.syu.yareader.ui.components.ChoiceLine
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.platform.dayAndTime
import org.eu.nl.syu.yareader.ui.platform.rememberFolderPicker
import org.eu.nl.syu.yareader.ui.platform.dayAndTime
import org.eu.nl.syu.yareader.ui.platform.rememberFolderPicker
import org.eu.nl.syu.yareader.ui.platform.shortTime
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.components.EditField
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsModel
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Reading the same books on several devices: who they are, and whether they all have the same. */
@Composable
fun DeviceSyncSettings(
    viewModel: SettingsModel,
    showIncognitoStrip: Boolean,
    onShowQuestions: () -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit
) {
    val state by DeviceSync.current.state.collectAsState()
    val direct by DeviceSync.current.direct.state.collectAsState()
    val properties by viewModel.properties.collectAsState()
    val folder = properties.getProperty(PropNames.App.SYNC_DIR).orEmpty()
    val pickFolder = rememberFolderPicker(viewModel::chooseFolder)
    var isInOptions by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var booksOf by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { DeviceSync.current.load() }
    if (isInOptions) {
        BackHandler { isInOptions = false }
        DeviceOptions(viewModel, state, direct, folder, showIncognitoStrip) { isInOptions = false }
        return
    }

    val others = otherDevices(state, direct)
    others.firstOrNull { it.id == booksOf }?.let {
        return OtherBooksScreen(it.name, it.books.onlyThere, showIncognitoStrip) { booksOf = null }
    }
    ChapterScreen(
        stringResource(Res.string.device_sync_title), onBack, showIncognitoStrip = showIncognitoStrip
    ) {
        if (folder.isEmpty()) item {
            Column(Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                for (text in listOf(Res.string.device_sync_description, Res.string.device_sync_needs_folder)) {
                    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ChoiceBlock(Choice(stringResource(Res.string.select_sync_folder), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, icon = Icons.Outlined.FolderOpen, onClick = pickFolder))
            }
        } else item {
            val options = Choice(stringResource(Res.string.device_sync_options), MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, icon = Icons.Outlined.Tune) { isInOptions = true }
            Column(Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (others.isEmpty()) {
                    Text(stringResource(Res.string.device_sync_description), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val add = Choice(stringResource(Res.string.direct_add), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, icon = Icons.Outlined.QrCodeScanner, onClick = onConnect)
                    ChoiceBlock(*listOfNotNull(add.takeIf { DeviceSync.current.direct.isPossible }, options).toTypedArray())
                } else {
                    val here = MappedDevice(state.id, state.name, stringResource(Res.string.device_sync_this_device), DeviceKind.of(DeviceSync.current.kind), LocalAppIcon.current)
                    DeviceMap(
                        listOf(here) + others.map { MappedDevice(it.id, it.name, it.note(), it.kind, it.icon, isAway = it.link == DirectSync.Link.Away) },
                        tie = { a, b -> tieOf(state, a, b) },
                        onOpen = { opened = it }
                    )
                    StatusCard(state, others, BookMode.of(properties.getProperty(PropNames.App.SYNC_BOOKS)), onShowQuestions)
                    val add = Choice(stringResource(Res.string.direct_add_another), MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface, icon = Icons.Outlined.QrCodeScanner, onClick = onConnect)
                    ChoiceLine(*listOfNotNull(add.takeIf { DeviceSync.current.direct.isPossible }, options).toTypedArray())
                }
            }
        }
    }

    opened?.let { id ->
        if (id == state.id) {
            opened = null
            isInOptions = true
        } else others.firstOrNull { it.id == id }?.let { DeviceDetails(it, tieOf(state, state.id, id), { opened = null; booksOf = id }) { opened = null } }
    }
}

/** A device however it is connected. */
private class OtherDevice(val id: String, val name: String, val kind: DeviceKind, val icon: AppIcon, val books: DeviceSync.Shares, val link: DirectSync.Link?, val lastMet: Long, val updatedAt: Long, val isTooNew: Boolean, val isShared: Boolean)

private fun otherDevices(state: DeviceSync.State, direct: DirectSync.State): List<OtherDevice> {
    val known = state.devices.associateBy { it.id }
    val peers = if (direct.isOn) direct.devices.associateBy { it.id } else emptyMap()
    return (peers.keys + known.keys.takeIf { state.isEnabled }.orEmpty()).map { id ->
        val file = known[id]
        val peer = peers[id]
        OtherDevice(id, file?.name ?: peer!!.name, DeviceKind.of(file?.kind), AppIcon.of(file?.icon), file?.books ?: DeviceSync.Shares(), peer?.link, peer?.lastMet ?: 0L, file?.updatedAt ?: 0L, file?.isTooNew == true, file?.isShared == true)
    }.sortedBy { it.name.lowercase() }
}

private fun tieOf(state: DeviceSync.State, a: String, b: String): Tie {
    val here = state.id
    val other = if (a == here) b else if (b == here) a else null
    if (other != null && state.questions.any { question -> question.versions.any { it.deviceId == other } }) return Tie.Disagree
    val device = state.devices.firstOrNull { it.id == (other ?: a) } ?: return Tie.Behind
    return if ((if (other != null) here else b) in device.same) Tie.Same else Tie.Behind
}

/** How it is connected, in a few words. */
@Composable
private fun OtherDevice.note(): String = when (link) {
    DirectSync.Link.Direct, DirectSync.Link.Relayed -> stringResource(Res.string.direct_link_direct)
    DirectSync.Link.Connecting -> stringResource(Res.string.direct_link_connecting)
    DirectSync.Link.Away -> if (lastMet == 0L) stringResource(Res.string.direct_link_never) else stringResource(Res.string.direct_link_away, shortTime(lastMet))
    null -> stringResource(if (isShared) Res.string.device_sync_by_syncthing else Res.string.device_sync_by_other)
}

/** Behind what needs an answer. Undiluted, it would shout in the dark. */
@Composable
internal fun wrongGround(): Color = MaterialTheme.colorScheme.run { if (LocalIsDarkTheme.current) lerp(surfaceContainerHigh, errorContainer, .4f) else errorContainer }

/** Whether all have the same, and if not, what to do about it. */
@Composable
private fun StatusCard(state: DeviceSync.State, others: List<OtherDevice>, mode: BookMode, onShowQuestions: () -> Unit) {
    val problem = state.problem
    val questions = state.questions
    val behind = others.filter { tieOf(state, state.id, it.id) == Tie.Behind }
    val tooNew = others.firstOrNull { it.isTooNew }
    val coming by DeviceSync.current.direct.coming.collectAsState()
    // As after a new device was connected: they agree about every book, but one of them has none
    val withBooks = others.firstOrNull { it.link != null && it.books.both == 0 && it.books.onlyHere == 0 && it.books.onlyThere.isNotEmpty() }
    val withoutBooks = others.firstOrNull { it.link != null && it.books.both == 0 && it.books.onlyHere > 0 && it.books.onlyThere.isEmpty() }
    val (title, text) = when {
        problem != null -> stringResource(Res.string.sync_status_problem) to stringResource(problemText(problem))
        questions.size == 1 -> (questions[0].title ?: stringResource(Res.string.untitled)) to differenceText(questions[0])
        questions.isNotEmpty() -> questionsText(questions)
        coming != null -> coming!!.let { book ->
            stringResource(Res.string.sync_books_coming, book.name) to listOfNotNull(
                stringResource(Res.string.sync_percent, (book.share * 100).toInt()),
                (book.left - 1).takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.sync_books_left, it, it) }
            ).joinToString(" · ")
        }
        tooNew != null -> tooNew.name to stringResource(Res.string.device_sync_too_new)
        behind.isNotEmpty() -> pluralStringResource(Res.plurals.device_sync_behind, behind.size, behind.size, behind[0].name) to
            stringResource(
                when {
                    behind.any { it.link != null } -> Res.string.device_sync_behind_direct
                    behind.any { it.isShared } -> Res.string.device_sync_behind_syncthing
                    else -> Res.string.device_sync_behind_other
                }
            )
        withBooks != null || withoutBooks != null ->
            (if (withBooks != null) stringResource(Res.string.device_sync_none_here) else stringResource(Res.string.device_sync_none_there, withoutBooks!!.name)) to
                stringResource(
                    when (mode) {
                        BookMode.Always -> Res.string.device_sync_none_always
                        BookMode.OnWifi -> Res.string.device_sync_none_wifi
                        BookMode.Chosen -> Res.string.device_sync_none_chosen
                    }
                )
        else -> others.minOf { it.books.both }.let {
            stringResource(Res.string.device_sync_same) to
                pluralStringResource(if (others.size == 1) Res.plurals.device_sync_same_books else Res.plurals.device_sync_same_books_all, it, it)
        }
    }
    val colors = MaterialTheme.colorScheme
    val isWrong = problem != null || questions.isNotEmpty()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isWrong) wrongGround() else colors.surfaceContainerHigh,
        contentColor = if (isWrong) colors.onErrorContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isWrong && (tooNew == null || coming != null)) Icon(
                if (coming != null) Icons.Outlined.Download else if (behind.isEmpty()) Icons.Filled.Check else Icons.Outlined.Schedule, contentDescription = null, tint = colors.primary
            )
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontFamily = Literata, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = if (isWrong) colors.onErrorContainer else colors.onSurfaceVariant, maxLines = if (questions.size > 1) 1 else 4, overflow = TextOverflow.Ellipsis)
            }
            if (problem == null && questions.isNotEmpty()) Button(onShowQuestions, Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.device_sync_decide)) }
        }
    }
}

@Composable
private fun DeviceDetails(device: OtherDevice, tie: Tie, onShowBooks: () -> Unit, onClose: () -> Unit) {
    var isLeaving by remember { mutableStateOf(false) }
    val lines = if (isLeaving) listOf(stringResource(if (device.link != null) Res.string.direct_remove_text else Res.string.device_sync_remove_text))
    else listOfNotNull(
        when (device.link) {
            DirectSync.Link.Relayed -> stringResource(Res.string.direct_link_relayed)
            null -> stringResource(if (device.isShared) Res.string.device_sync_by_syncthing_long else Res.string.device_sync_by_other_long)
            else -> device.note()
        },
        stringResource(if (tie == Tie.Same) Res.string.device_sync_has_same else if (tie == Tie.Behind) Res.string.device_sync_has_not_latest else Res.string.device_sync_has_other),
        if (device.updatedAt == 0L) null else listOfNotNull(
            pluralStringResource(Res.plurals.device_sync_books_both, device.books.both, device.books.both),
            if (device.books.onlyHere == 0) null else stringResource(Res.string.device_sync_books_here, device.books.onlyHere),
            if (device.books.onlyThere.isEmpty()) null else stringResource(Res.string.device_sync_books_there, device.books.onlyThere.size)
        ).joinToString(" "),
        if (device.updatedAt > 0) stringResource(Res.string.device_sync_last_change, dayAndTime(device.updatedAt)) else null
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (isLeaving) stringResource(Res.string.device_sync_remove_title, device.name) else device.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                lines.forEach { Text(it) }
                if (!isLeaving && device.link != null && device.books.onlyThere.isNotEmpty())
                    FilledTonalButton(onShowBooks, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(Res.string.other_books_show, device.name)) }
            }
        },
        confirmButton = {
            if (!isLeaving) TextButton(onClose) { Text(stringResource(Res.string.done)) }
            else TextButton({
                if (device.link != null) DeviceSync.current.direct.remove(device.id) else DeviceSync.current.removeDevice(device.id)
                onClose()
            }) { Text(stringResource(Res.string.device_sync_remove), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            if (isLeaving) TextButton(onClose) { Text(stringResource(Res.string.cancel)) }
            else TextButton({ isLeaving = true }) { Text(stringResource(Res.string.device_sync_remove), color = MaterialTheme.colorScheme.error) }
        }
    )
}

@Composable
private fun DeviceOptions(viewModel: SettingsModel, state: DeviceSync.State, direct: DirectSync.State, folder: String, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()
    var isInTrash by rememberSaveable { mutableStateOf(false) }
    if (isInTrash) return DeletedBooksScreen(viewModel, showIncognitoStrip) { isInTrash = false }
    ChapterScreen(stringResource(Res.string.device_sync_options), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ChapterSection(stringResource(Res.string.device_sync_this_device))
            DeviceName(state.name) { DeviceSync.current.setName(it) }
            SwitchPreference(
                title = stringResource(Res.string.device_sync_switch),
                summary = stringResource(Res.string.device_sync_switch_summary),
                checked = state.isEnabled,
                onCheckedChange = { DeviceSync.current.setEnabled(it) }
            )
            if (state.isEnabled) ClickablePreference(
                title = stringResource(Res.string.device_sync_now),
                summary = when {
                    state.isRunning -> stringResource(Res.string.device_sync_running)
                    state.lastRun == 0L -> null
                    else -> stringResource(Res.string.device_sync_last_run, dayAndTime(state.lastRun))
                },
                enabled = !state.isRunning,
                onClick = { DeviceSync.current.runNow() }
            )
        }
        if (direct.devices.isNotEmpty()) item {
            ChapterSection(stringResource(Res.string.direct_section))
            SwitchPreference(
                title = stringResource(Res.string.direct_switch),
                summary = stringResource(Res.string.direct_switch_summary),
                enabled = state.isEnabled,
                checked = direct.isOn,
                onCheckedChange = { DeviceSync.current.direct.setOn(it) }
            )
            SwitchPreference(
                title = stringResource(Res.string.direct_only_nearby),
                summary = stringResource(Res.string.direct_only_nearby_summary),
                enabled = state.isEnabled && direct.isOn,
                checked = direct.onlyNearby,
                onCheckedChange = { DeviceSync.current.direct.setOnlyNearby(it) }
            )
        }
        item {
            ChapterSection(stringResource(Res.string.tab_ebooks))
            if (direct.devices.isNotEmpty()) ListPreference(
                title = stringResource(Res.string.sync_books),
                summary = stringResource(Res.string.sync_books_summary),
                currentValue = BookMode.of(properties.getProperty(PropNames.App.SYNC_BOOKS)).key,
                entries = mapOf(
                    BookMode.Always.key to stringResource(Res.string.sync_books_always),
                    BookMode.OnWifi.key to stringResource(Res.string.sync_books_wifi),
                    BookMode.Chosen.key to stringResource(Res.string.sync_books_chosen)
                ),
                enabled = state.isEnabled && direct.isOn,
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BOOKS, it) }
            )
            ClickablePreference(
                title = stringResource(Res.string.deleted_books),
                summary = stringResource(Res.string.deleted_books_summary),
                onClick = { isInTrash = true }
            )
        }
        item {
            ChapterSection(stringResource(Res.string.device_sync_setup))
            Explanation(stringResource(Res.string.device_sync_setup_text, "${viewModel.nameOfFolder(folder)}/${SyncFolder.BOOKS}"))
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

private fun problemText(problem: DeviceSync.Problem) = when (problem) {
    DeviceSync.Problem.NoFolder -> Res.string.device_sync_problem_folder
    DeviceSync.Problem.CannotWrite -> Res.string.device_sync_problem_write
    DeviceSync.Problem.Database -> Res.string.device_sync_problem_database
}
