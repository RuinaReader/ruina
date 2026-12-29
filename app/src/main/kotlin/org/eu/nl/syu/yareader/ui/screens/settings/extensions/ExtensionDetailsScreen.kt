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

package org.eu.nl.syu.yareader.ui.screens.settings.extensions

import android.content.ActivityNotFoundException
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.extensions.ExtensionActionInput
import org.eu.nl.syu.yareader.extensions.ExtensionFileTooBigException
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.extensions.ExtensionPlace
import org.eu.nl.syu.yareader.extensions.ExtensionSetting
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import org.eu.nl.syu.yareader.ui.screens.settings.PREFERENCE_MARGIN
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.ui.textOf
import org.jetbrains.compose.resources.stringResource

private val log = SRLog.create("ExtensionDetails")

private const val MAX_PREVIEW_TEXT_LENGTH = 120

@Composable
internal fun ExtensionDetailsScreen(
    extensionId: String,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val manager = remember(context) { ExtensionManager.get(context) }
    val extensions by manager.extensions.collectAsState()
    val extension = remember(extensions, extensionId) { extensions?.find { it.id == extensionId } }
    val currentOnBack by rememberUpdatedState(onBack)
    val scope = rememberCoroutineScope()

    // Not saved: the place of this screen is remembered, also for when the extension is installed again
    var didNavigateBack by remember(extensionId) { mutableStateOf(false) }
    var isRemoving by remember { mutableStateOf(false) }
    var showResetConfirm by rememberSaveable { mutableStateOf(false) }
    var showRemoveConfirm by rememberSaveable { mutableStateOf(false) }
    var lastTitle by rememberSaveable(extensionId) { mutableStateOf("") }

    extension?.let { lastTitle = it.manifest.name.get() }

    LaunchedEffect(extensions, extension) {
        if (extensions != null && extension == null && !didNavigateBack) {
            didNavigateBack = true
            currentOnBack()
        }
    }

    // The page closes by itself when the extension is gone
    BackHandler(enabled = isRemoving) {}

    if (extension == null) {
        ChapterScreen(
            title = lastTitle,
            onBack = currentOnBack,
            showIncognitoStrip = showIncognitoStrip
        ) {
            if (extensions == null) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
        return
    }

    val manifest = extension.manifest
    val name = manifest.name.get()
    val description = manifest.description?.get()?.takeIf { it.isNotBlank() }
    val settingsByKey = remember(manifest.settings) {
        manifest.settings.filterIsInstance<ExtensionSetting.Keyed>().associateBy { it.key }
    }
    val settingsActions = remember(manifest.actions) {
        manifest.actionsIn(ExtensionPlace.SETTINGS)
    }

    // The picker covers the page, which can be gone and back before a file has been chosen
    var pickingKey by rememberSaveable(extensionId) { mutableStateOf<String?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val key = pickingKey
        pickingKey = null
        if (uri != null && key != null) scope.launch {
            try {
                manager.setFile(extensionId, key, uri)
            } catch (e: ExtensionFileTooBigException) {
                val limit = Formatter.formatShortFileSize(context, e.maxBytes.toLong())
                Toast.makeText(context, textOf(Res.string.extension_file_too_big, limit), Toast.LENGTH_LONG).show()
            } catch (e: IOException) {
                log.error("Failed to set the file", e)
                Toast.makeText(context, textOf(Res.string.extension_file_error), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun pickFile(key: String) {
        if (pickingKey != null) return
        pickingKey = key
        try {
            filePicker.launch(arrayOf("*/*"))
        } catch (e: ActivityNotFoundException) {
            pickingKey = null
            log.warn("No file picker available", e)
            Toast.makeText(context, textOf(Res.string.extension_error_no_picker_message), Toast.LENGTH_LONG).show()
        }
    }

    fun clearFile(key: String) {
        scope.launch {
            try {
                manager.clearFile(extensionId, key)
            } catch (e: IOException) {
                log.error("Failed to clear the file", e)
                Toast.makeText(context, textOf(Res.string.extension_file_clear_error), Toast.LENGTH_LONG).show()
            }
        }
    }

    ChapterScreen(
        title = name,
        subtitle = manifest.versionAndAuthorText(),
        onBack = currentOnBack,
        showIncognitoStrip = showIncognitoStrip
    ) {
        if (description != null) {
            item(key = "description") {
                Text(
                    text = description,
                    modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "enabled") {
            SwitchPreference(
                title = stringResource(Res.string.extension_enabled),
                checked = extension.isEnabled,
                onCheckedChange = { manager.setEnabled(extension.id, it) }
            )
        }

        if (manifest.settings.isNotEmpty()) {
            if (manifest.settings.first() !is ExtensionSetting.Section) {
                item(key = "settings_header") {
                    ChapterSection(stringResource(Res.string.extension_section_settings))
                }
            }
            itemsIndexed(
                items = manifest.settings,
                key = { index, setting ->
                    when (setting) {
                        is ExtensionSetting.Section -> "section:$index"
                        is ExtensionSetting.Keyed -> "setting:${setting.key}"
                    }
                }
            ) { _, setting ->
                when (setting) {
                    is ExtensionSetting.Section -> ChapterSection(setting.title.get())
                    is ExtensionSetting.Value -> {
                        val isEnabled = isSettingEnabled(setting, settingsByKey, extension.values)
                        val currentValue = extension.values[setting.key] ?: setting.default
                        ExtensionSettingItem(
                            setting = setting,
                            currentValue = currentValue,
                            enabled = isEnabled,
                            onValueChange = { manager.setValue(extension.id, setting.key, it) }
                        )
                    }
                    is ExtensionSetting.File -> FileSettingPreference(
                        setting = setting,
                        fileName = extension.files[setting.key],
                        enabled = isSettingEnabled(setting, settingsByKey, extension.values),
                        onPick = { pickFile(setting.key) },
                        onClear = { clearFile(setting.key) }
                    )
                }
            }
        }

        if (settingsActions.isNotEmpty()) {
            item(key = "actions_header") {
                ChapterSection(stringResource(Res.string.extension_section_actions))
            }
            itemsIndexed(
                items = settingsActions,
                key = { _, action -> "action:${action.id}" }
            ) { _, action ->
                ClickablePreference(
                    title = action.title.get(),
                    summary = action.summary?.get(),
                    enabled = extension.isEnabled,
                    onClick = {
                        manager.runAction(
                            extension.id,
                            action.id,
                            ExtensionActionInput(ExtensionPlace.SETTINGS)
                        )
                    }
                )
            }
        }

        item(key = "abilities") {
            ChapterSection(stringResource(Res.string.extension_section_abilities))
            ExtensionAbilitiesList(
                manifest = manifest,
                previous = null,
                modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp)
            )
        }

        item(key = "manage") {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            if (settingsByKey.isNotEmpty()) {
                ClickablePreference(
                    title = stringResource(Res.string.extension_reset_settings),
                    summary = stringResource(Res.string.extension_reset_settings_summary),
                    onClick = { showResetConfirm = true }
                )
            }
            ClickablePreference(
                title = stringResource(Res.string.extension_remove),
                enabled = !isRemoving,
                onClick = { showRemoveConfirm = true }
            )
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(stringResource(Res.string.extension_reset_confirm_title)) },
            text = { Text(stringResource(Res.string.extension_reset_confirm_message, name)) },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    manager.resetValues(extension.id)
                }) {
                    Text(stringResource(Res.string.reset))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }

    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isRemoving) showRemoveConfirm = false },
            title = { Text(stringResource(Res.string.extension_remove_confirm_title)) },
            text = { Text(stringResource(Res.string.extension_remove_confirm_message, name)) },
            confirmButton = {
                TextButton(
                    enabled = !isRemoving,
                    onClick = {
                        if (isRemoving) return@TextButton
                        isRemoving = true
                        showRemoveConfirm = false
                        scope.launch {
                            try {
                                manager.remove(extension.id)
                                if (!didNavigateBack) {
                                    didNavigateBack = true
                                    currentOnBack()
                                }
                            } catch (e: IOException) {
                                log.error("Failed to remove extension", e)
                                Toast.makeText(context, textOf(Res.string.extension_error_remove), Toast.LENGTH_LONG).show()
                            } finally {
                                isRemoving = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(Res.string.extension_remove_button))
                }
            },
            dismissButton = {
                TextButton(enabled = !isRemoving, onClick = { showRemoveConfirm = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }
}

private fun isSettingEnabled(
    setting: ExtensionSetting.Keyed,
    settingsByKey: Map<String, ExtensionSetting.Keyed>,
    values: Map<String, String>,
    visited: MutableSet<String> = mutableSetOf()
): Boolean {
    val parentKey = setting.dependsOn ?: return true
    if (!visited.add(parentKey)) return false
    val parent = settingsByKey[parentKey] as? ExtensionSetting.Value ?: return true
    val parentValue = values[parentKey] ?: parent.default
    if (parentValue != "1") return false
    return isSettingEnabled(parent, settingsByKey, values, visited)
}

@Composable
private fun ExtensionSettingItem(
    setting: ExtensionSetting.Value,
    currentValue: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    val title = setting.title.get()
    val summary = setting.summary?.get()

    when (setting) {
        is ExtensionSetting.Switch -> {
            SwitchPreference(
                title = title,
                summary = summary,
                enabled = enabled,
                checked = currentValue == "1",
                onCheckedChange = { onValueChange(if (it) "1" else "0") }
            )
        }
        is ExtensionSetting.Choice -> {
            val entries = remember(setting.options) {
                setting.options.mapValues { (_, label) -> label.get() }
            }
            ListPreference(
                title = title,
                currentValue = currentValue,
                entries = entries,
                summary = summary,
                enabled = enabled,
                onValueChange = onValueChange
            )
        }
        is ExtensionSetting.Number -> {
            NumberSettingPreference(
                setting = setting,
                title = title,
                summary = summary,
                currentValue = currentValue,
                enabled = enabled,
                onValueChange = onValueChange
            )
        }
        is ExtensionSetting.Text -> {
            TextSettingPreference(
                setting = setting,
                title = title,
                summary = summary,
                currentValue = currentValue,
                enabled = enabled,
                onValueChange = onValueChange
            )
        }
    }
}

@Composable
private fun NumberSettingPreference(
    setting: ExtensionSetting.Number,
    title: String,
    summary: String?,
    currentValue: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }

    ValuePreferenceRow(
        title = title,
        summary = summary,
        value = currentValue,
        enabled = enabled,
        onClick = {
            isOpen = true
        }
    )

    if (isOpen) {
        // Only now: the state of all settings together has little room
        var input by rememberSaveable { mutableStateOf(currentValue) }
        var showError by rememberSaveable { mutableStateOf(false) }
        val trimmed = input.trim()
        val isValid = trimmed.toIntOrNull()?.let { setting.accepts(it.toString()) } == true
        val hasInputError = showError || (trimmed.isNotEmpty() && !isValid)

        AlertDialog(
            onDismissRequest = { isOpen = false },
            title = { Text(title) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!summary.isNullOrEmpty()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            showError = false
                        },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
                        singleLine = true,
                        isError = hasInputError,
                        // KeyboardType.Number omits the minus sign on some soft keyboards.
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (setting.min < 0) KeyboardType.Text else KeyboardType.Number
                        ),
                        supportingText = {
                            Text(
                                stringResource(
                                    if (hasInputError) Res.string.extension_number_invalid else Res.string.extension_number_range,
                                    setting.min,
                                    setting.max
                                )
                            )
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (isValid) {
                        onValueChange(trimmed.toInt().toString())
                        isOpen = false
                    } else {
                        showError = true
                    }
                }) {
                    Text(stringResource(Res.string.extension_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { isOpen = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun TextSettingPreference(
    setting: ExtensionSetting.Text,
    title: String,
    summary: String?,
    currentValue: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }

    val displayValue = remember(currentValue) {
        if (currentValue.isEmpty()) {
            null
        } else {
            val singleLine = currentValue.replace('\n', ' ').trim()
            if (singleLine.length > MAX_PREVIEW_TEXT_LENGTH) {
                singleLine.take(MAX_PREVIEW_TEXT_LENGTH) + "…"
            } else {
                singleLine
            }
        }
    }

    ValuePreferenceRow(
        title = title,
        summary = summary,
        value = displayValue ?: stringResource(Res.string.value_not_set),
        enabled = enabled,
        onClick = {
            isOpen = true
        }
    )

    if (isOpen) {
        // Only now: the state of all settings together has little room
        var input by rememberSaveable { mutableStateOf(currentValue) }
        var showError by rememberSaveable { mutableStateOf(false) }
        val isValid = setting.accepts(input)
        val hasInputError = showError || !isValid

        AlertDialog(
            onDismissRequest = { isOpen = false },
            title = { Text(title) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!summary.isNullOrEmpty()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            showError = false
                        },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
                        singleLine = !setting.isMultiline,
                        minLines = if (setting.isMultiline) 3 else 1,
                        maxLines = if (setting.isMultiline) 6 else 1,
                        isError = hasInputError,
                        supportingText = if (hasInputError) {
                            { Text(stringResource(Res.string.extension_text_too_long, ExtensionSetting.MAX_LENGTH)) }
                        } else {
                            null
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (isValid) {
                        onValueChange(input)
                        isOpen = false
                    } else {
                        showError = true
                    }
                }) {
                    Text(stringResource(Res.string.extension_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { isOpen = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun FileSettingPreference(
    setting: ExtensionSetting.File,
    fileName: String?,
    enabled: Boolean,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    val title = setting.title.get()
    Row(verticalAlignment = Alignment.CenterVertically) {
        ValuePreferenceRow(
            title = title,
            summary = setting.summary?.get(),
            value = fileName ?: stringResource(Res.string.value_not_set),
            enabled = enabled,
            onClick = onPick,
            modifier = Modifier.weight(1f)
        )
        // Also while the setting doesn't matter: the file may be secret
        if (fileName != null) {
            IconButton(onClick = onClear, modifier = Modifier.padding(end = 8.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(Res.string.extension_file_clear_cd, title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ValuePreferenceRow(
    title: String,
    summary: String?,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else .45f)
            .heightIn(min = 60.dp)
            .padding(horizontal = PREFERENCE_MARGIN, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        if (!summary.isNullOrEmpty()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
