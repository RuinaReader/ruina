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

package org.eu.nl.syu.yareader.ui.screens.settings

import android.content.res.Configuration
import android.graphics.Color
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import org.eu.nl.syu.yareader.ui.screens.reader.ChoiceButtons
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.backup.ReadingInfoImportPreview
import org.eu.nl.syu.yareader.dictionary.ExtDictionaryRegistry
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.extensions.ExtensionSetting
import org.eu.nl.syu.yareader.reader.ReaderActionRegistry
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.ui.components.SearchField
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.SettingChoices
import org.eu.nl.syu.yareader.ui.names
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.reader.ProgressState
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderProgressOverlay
import org.eu.nl.syu.yareader.ui.screens.reader.nameResId
import org.eu.nl.syu.yareader.ui.screens.settings.backup.BackupRestoreSettings
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ReadingInfoExportScreen
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ReadingInfoImportReviewScreen
import org.eu.nl.syu.yareader.ui.screens.settings.extensions.ExtensionDetailsScreen
import org.eu.nl.syu.yareader.ui.screens.settings.extensions.ExtensionsScreen
import org.eu.nl.syu.yareader.ui.screens.settings.sync.ConnectDeviceScreen
import org.eu.nl.syu.yareader.ui.screens.settings.sync.DeviceSyncSettings
import org.eu.nl.syu.yareader.ui.screens.settings.sync.SyncQuestionsScreen
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** The settings that only make sense on a phone or tablet, or that need parts of the program that Linux doesn't have yet. */
class AndroidSettingsParts(private val viewModel: SettingsViewModel) : SettingsParts {
    override val version = BuildConfig.VERSION_NAME

    override fun page(screen: SettingsSubScreen, showIncognitoStrip: Boolean, onNavigate: (SettingsSubScreen) -> Unit, onBack: () -> Unit): (@Composable () -> Unit)? = when (screen) {
        is SettingsSubScreen.BackupRestore -> ({
            val importPreview by viewModel.importPreview.collectAsState()
            if (importPreview.isReviewing) {
                ReadingInfoImportReviewScreen(viewModel, showIncognitoStrip, onBack)
            } else {
                BackupRestoreSettings(viewModel, showIncognitoStrip, { onNavigate(SettingsSubScreen.ExportReadingInfo) }, onBack)
            }
        })
        is SettingsSubScreen.ExportReadingInfo -> ({ ReadingInfoExportScreen(viewModel, showIncognitoStrip, onBack) })
        is SettingsSubScreen.DeviceSync -> ({
            DeviceSyncSettings(viewModel, showIncognitoStrip, { onNavigate(SettingsSubScreen.SyncQuestions) }, { onNavigate(SettingsSubScreen.ConnectDevice) }, onBack)
        })
        is SettingsSubScreen.ConnectDevice -> ({ ConnectDeviceScreen(showIncognitoStrip, onBack) })
        is SettingsSubScreen.KeyActions -> ({ KeyActionsSettings(viewModel, showIncognitoStrip, onBack) })
        is SettingsSubScreen.TTS -> ({ TTSSettings(viewModel, showIncognitoStrip, onBack) })
        is SettingsSubScreen.Extensions -> ({ ExtensionsScreen(showIncognitoStrip, { onNavigate(SettingsSubScreen.ExtensionDetails(it)) }, onBack) })
        is SettingsSubScreen.ExtensionDetails -> ({ ExtensionDetailsScreen(screen.id, showIncognitoStrip, onBack) })
        else -> null
    }

    override fun staysOn(screen: SettingsSubScreen): Boolean {
        when {
            screen is SettingsSubScreen.BackupRestore && viewModel.importPreview.value.isReviewing -> viewModel.cancelReadingInfoImport()
            screen is SettingsSubScreen.ExportReadingInfo && viewModel.readingInfoExportState.value.inProgress -> Unit
            else -> return false
        }
        return true
    }

    override val rescanAudiobooks = viewModel::rescanAudiobooks
    override val dictionaries = with(ExtDictionaryRegistry.DEFAULT) { mapOf(id to name) }

    @Composable
    override fun findableExtensions(path: String): List<SettingsSearchEntry> {
        val app = stringResource(Res.string.action_settings)
        val installed by ExtensionManager.get(LocalContext.current).extensions.collectAsState()
        return installed.orEmpty().flatMap { extension ->
            val name = extension.manifest.name.get()
            val target = SettingsSubScreen.ExtensionDetails(extension.id)
            listOf(SettingsSearchEntry(name, extension.manifest.description?.get(), listOf(app, path, name), target)) +
                extension.manifest.settings.filterIsInstance<ExtensionSetting.Keyed>()
                    .map { SettingsSearchEntry(it.title.get(), it.summary?.get(), listOf(app, path, name), target) }
        }
    }

    @Composable
    override fun Dialogs() {
        val importInfoDialogMessage by viewModel.importInfoDialogMessage.collectAsState()
        val audioRescanInProgress by viewModel.audioRescanInProgress.collectAsState()
        importInfoDialogMessage?.let { message ->
            AlertDialog(
                onDismissRequest = { viewModel.dismissImportInfoDialog() },
                title = { Text(stringResource(Res.string.import_summary_dialog_title)) },
                text = { Text(message) },
                confirmButton = {
                    TextButton(onClick = { viewModel.dismissImportInfoDialog() }) { Text(stringResource(Res.string.close)) }
                }
            )
        }

        if (audioRescanInProgress) {
            // It doesn't say how far it is
            val state = ProgressState(taskName = stringResource(Res.string.debug_rescan_audiobooks), progress = 0, isIndeterminate = true)
            Dialog(
                onDismissRequest = {},
                properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
            ) {
                ReaderProgressOverlay(state = state, showBanner = true)
            }
        }
    }
}

private val ReadingInfoImportPreview.isReviewing get() = loading || committing || conflicts.isNotEmpty() || errorMessage != null

private fun getKeyActionPropName(keyCode: Int, type: SettingsManager.PressOrTapType): String {
    val prefix = PropNames.App.KEY_ACTIONS_PRESS_BASE
    return when (type) {
        SettingsManager.PressOrTapType.NORMAL -> "$prefix$keyCode"
        SettingsManager.PressOrTapType.LONG -> "${prefix}long.$keyCode"
        else -> "$prefix$keyCode" // DOUBLE not used for key actions
    }
}

@Composable
private fun KeyActionsSettings(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()
    val context = LocalContext.current
    val configuration = context.resources.configuration

    val actionNames = Array(ReaderActionRegistry.AVAILABLE_ACTIONS.size) { i ->
        stringResource(ReaderActionRegistry.AVAILABLE_ACTIONS[i].nameResId)
    }
    val actionIds = Array(ReaderActionRegistry.AVAILABLE_ACTIONS.size) { i ->
        ReaderActionRegistry.AVAILABLE_ACTIONS[i].id
    }
    val actionsMap = actionIds.zip(actionNames).toMap()

    val allowVolumeKeys = properties.getBool(PropNames.App.KEY_ACTIONS_ENABLE_VOLUME_KEYS, true)
    val handleLongPress = properties.getBool(PropNames.App.KEY_ACTIONS_HANDLE_LONG_PRESS, true)

    val hasPermanentMenuKey = ViewConfiguration.get(context).hasPermanentMenuKey()
    val hasHardwareKeyboard = when (configuration.keyboard) {
        Configuration.KEYBOARD_QWERTY, Configuration.KEYBOARD_12KEY -> true
        else -> false
    }
    val haveDpadKeys = Configuration.NAVIGATION_DPAD == configuration.navigation

    ChapterScreen(stringResource(Res.string.keys_actions), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            SwitchPreference(
                title = stringResource(Res.string.allow_volume_keys),
                checked = allowVolumeKeys,
                onCheckedChange = { viewModel.setSetting(PropNames.App.KEY_ACTIONS_ENABLE_VOLUME_KEYS, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(Res.string.handle_long_key_press),
                checked = handleLongPress,
                onCheckedChange = { viewModel.setSetting(PropNames.App.KEY_ACTIONS_HANDLE_LONG_PRESS, if (it) "1" else "0") }
            )
        }

        item { ChapterSection(title = stringResource(Res.string.keys_actions)) }
        item {
            Column {
                if (hasPermanentMenuKey && KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_MENU)) {
                    val menuProp = getKeyActionPropName(KeyEvent.KEYCODE_MENU, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(Res.string.key_menu),
                        currentValue = properties.getProperty(menuProp),
                        entries = actionsMap,
                        onValueChange = { viewModel.setSetting(menuProp, it) }
                    )
                }
                if (haveDpadKeys) {
                    val dpadKeys = listOf(
                        KeyEvent.KEYCODE_DPAD_LEFT to Res.string.key_left,
                        KeyEvent.KEYCODE_DPAD_RIGHT to Res.string.key_right,
                        KeyEvent.KEYCODE_DPAD_UP to Res.string.key_up,
                        KeyEvent.KEYCODE_DPAD_DOWN to Res.string.key_down
                    )
                    dpadKeys.forEach { (keyCode, stringRes) ->
                        if (KeyCharacterMap.deviceHasKey(keyCode)) {
                            val prop = getKeyActionPropName(keyCode, SettingsManager.PressOrTapType.NORMAL)
                            ListPreference(
                                title = stringResource(stringRes),
                                currentValue = properties.getProperty(prop),
                                entries = actionsMap,
                                onValueChange = { viewModel.setSetting(prop, it) }
                            )
                        }
                    }
                }
                if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_SEARCH)) {
                    val searchProp = getKeyActionPropName(KeyEvent.KEYCODE_SEARCH, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(Res.string.key_search),
                        currentValue = properties.getProperty(searchProp),
                        entries = actionsMap,
                        onValueChange = { viewModel.setSetting(searchProp, it) }
                    )
                }
                if (hasHardwareKeyboard) {
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_PAGE_UP)) {
                        val pageUpProp = getKeyActionPropName(KeyEvent.KEYCODE_PAGE_UP, SettingsManager.PressOrTapType.NORMAL)
                        ListPreference(
                            title = stringResource(Res.string.key_page_up),
                            currentValue = properties.getProperty(pageUpProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(pageUpProp, it) }
                        )
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_PAGE_DOWN)) {
                        val pageDownProp = getKeyActionPropName(KeyEvent.KEYCODE_PAGE_DOWN, SettingsManager.PressOrTapType.NORMAL)
                        ListPreference(
                            title = stringResource(Res.string.key_page_down),
                            currentValue = properties.getProperty(pageDownProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(pageDownProp, it) }
                        )
                    }
                }
                if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_VOLUME_UP)) {
                    val volUpProp = getKeyActionPropName(KeyEvent.KEYCODE_VOLUME_UP, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(Res.string.key_volume_up),
                        currentValue = properties.getProperty(volUpProp),
                        entries = actionsMap,
                        enabled = allowVolumeKeys,
                        onValueChange = { viewModel.setSetting(volUpProp, it) }
                    )
                }
                if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_VOLUME_DOWN)) {
                    val volDownProp = getKeyActionPropName(KeyEvent.KEYCODE_VOLUME_DOWN, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(Res.string.key_volume_down),
                        currentValue = properties.getProperty(volDownProp),
                        entries = actionsMap,
                        enabled = allowVolumeKeys,
                        onValueChange = { viewModel.setSetting(volDownProp, it) }
                    )
                }
                if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_CAMERA)) {
                    val cameraProp = getKeyActionPropName(KeyEvent.KEYCODE_CAMERA, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(Res.string.key_camera),
                        currentValue = properties.getProperty(cameraProp),
                        entries = actionsMap,
                        onValueChange = { viewModel.setSetting(cameraProp, it) }
                    )
                }
            }
        }

        if (handleLongPress) {
            item { ChapterSection(title = stringResource(Res.string.keys_actions_long_press)) }
            item {
                Column {
                    if (hasPermanentMenuKey && KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_MENU)) {
                        val menuProp = getKeyActionPropName(KeyEvent.KEYCODE_MENU, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(Res.string.key_menu),
                            currentValue = properties.getProperty(menuProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(menuProp, it) }
                        )
                    }
                    if (haveDpadKeys) {
                        val dpadKeys = listOf(
                            KeyEvent.KEYCODE_DPAD_LEFT to Res.string.key_left,
                            KeyEvent.KEYCODE_DPAD_RIGHT to Res.string.key_right,
                            KeyEvent.KEYCODE_DPAD_UP to Res.string.key_up,
                            KeyEvent.KEYCODE_DPAD_DOWN to Res.string.key_down
                        )
                        dpadKeys.forEach { (keyCode, stringRes) ->
                            if (KeyCharacterMap.deviceHasKey(keyCode)) {
                                val prop = getKeyActionPropName(keyCode, SettingsManager.PressOrTapType.LONG)
                                ListPreference(
                                    title = stringResource(stringRes),
                                    currentValue = properties.getProperty(prop),
                                    entries = actionsMap,
                                    onValueChange = { viewModel.setSetting(prop, it) }
                                )
                            }
                        }
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_SEARCH)) {
                        val searchProp = getKeyActionPropName(KeyEvent.KEYCODE_SEARCH, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(Res.string.key_search),
                            currentValue = properties.getProperty(searchProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(searchProp, it) }
                        )
                    }
                    if (hasHardwareKeyboard) {
                        if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_PAGE_UP)) {
                            val pageUpProp = getKeyActionPropName(KeyEvent.KEYCODE_PAGE_UP, SettingsManager.PressOrTapType.LONG)
                            ListPreference(
                                title = stringResource(Res.string.key_page_up),
                                currentValue = properties.getProperty(pageUpProp),
                                entries = actionsMap,
                                onValueChange = { viewModel.setSetting(pageUpProp, it) }
                            )
                        }
                        if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_PAGE_DOWN)) {
                            val pageDownProp = getKeyActionPropName(KeyEvent.KEYCODE_PAGE_DOWN, SettingsManager.PressOrTapType.LONG)
                            ListPreference(
                                title = stringResource(Res.string.key_page_down),
                                currentValue = properties.getProperty(pageDownProp),
                                entries = actionsMap,
                                onValueChange = { viewModel.setSetting(pageDownProp, it) }
                            )
                        }
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_VOLUME_UP)) {
                        val volUpProp = getKeyActionPropName(KeyEvent.KEYCODE_VOLUME_UP, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(Res.string.key_volume_up),
                            currentValue = properties.getProperty(volUpProp),
                            entries = actionsMap,
                            enabled = allowVolumeKeys,
                            onValueChange = { viewModel.setSetting(volUpProp, it) }
                        )
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_VOLUME_DOWN)) {
                        val volDownProp = getKeyActionPropName(KeyEvent.KEYCODE_VOLUME_DOWN, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(Res.string.key_volume_down),
                            currentValue = properties.getProperty(volDownProp),
                            entries = actionsMap,
                            enabled = allowVolumeKeys,
                            onValueChange = { viewModel.setSetting(volDownProp, it) }
                        )
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_CAMERA)) {
                        val cameraProp = getKeyActionPropName(KeyEvent.KEYCODE_CAMERA, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(Res.string.key_camera),
                            currentValue = properties.getProperty(cameraProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(cameraProp, it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TTSSettings(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()
    val engines by viewModel.ttsEngines.collectAsState()
    val languages by viewModel.ttsLanguages.collectAsState()
    val voices by viewModel.ttsVoices.collectAsState()

    val importDictLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importTTSDictionary(it) }
    }

    ChapterScreen(stringResource(Res.string.read_aloud), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ListPreference(
                title = stringResource(Res.string.options_tts_engine),
                currentValue = properties.getProperty(PropNames.App.TTS_ENGINE),
                entries = engines,
                onValueChange = { viewModel.updateTTSEngine(it) }
            )
            SwitchPreference(
                title = stringResource(Res.string.options_tts_autoset_language),
                checked = properties.getBool(PropNames.App.TTS_USE_DOC_LANG, true),
                onCheckedChange = { viewModel.setSetting(PropNames.App.TTS_USE_DOC_LANG, if (it) "1" else "0") }
            )
            ListPreference(
                title = stringResource(Res.string.options_tts_language),
                currentValue = properties.getProperty(PropNames.App.TTS_FORCE_LANGUAGE),
                entries = languages,
                onValueChange = { viewModel.updateTTSLanguage(it) }
            )
            ListPreference(
                title = stringResource(Res.string.options_tts_voice),
                currentValue = properties.getProperty(PropNames.App.TTS_VOICE),
                entries = voices,
                onValueChange = { viewModel.updateTTSVoice(it) }
            )
            ChapterSection(title = stringResource(Res.string.dictionaries))
            SwitchPreference(
                title = stringResource(Res.string.options_tts_use_dictionary),
                checked = properties.getBool(PropNames.App.TTS_USE_DICTIONARY, true),
                onCheckedChange = { viewModel.setSetting(PropNames.App.TTS_USE_DICTIONARY, if (it) "1" else "0") }
            )
            ClickablePreference(
                title = stringResource(Res.string.import_dictionary),
                summary = stringResource(Res.string.tap_to_import_dictionary),
                onClick = { importDictLauncher.launch(arrayOf("application/json", "text/plain")) }
            )
        }
    }
}
