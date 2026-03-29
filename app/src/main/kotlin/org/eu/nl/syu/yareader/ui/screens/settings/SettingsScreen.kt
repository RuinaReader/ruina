/*
 * book reader based on crengine-ng
 * Copyright (C) 2024,2025 by Aleksey Chernov <valexlin@gmail.com>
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

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.*
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import java.text.SimpleDateFormat
import java.util.*

sealed class SettingsSubScreen {
    object Main : SettingsSubScreen()
    object General : SettingsSubScreen()
    object Appearance : SettingsSubScreen()
    object Controls : SettingsSubScreen()
    object BackupRestore : SettingsSubScreen()
    object Debug : SettingsSubScreen()
    object GenericFonts : SettingsSubScreen()
    data class TapActions(val type: SettingsManager.PressOrTapType) : SettingsSubScreen()
    object KeyActions : SettingsSubScreen()
    object Rendering : SettingsSubScreen()
    object TTS : SettingsSubScreen()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    var currentScreen by remember { mutableStateOf<SettingsSubScreen>(SettingsSubScreen.Main) }
    val navStack = remember { mutableListOf<SettingsSubScreen>() }
    val properties by viewModel.properties.collectAsState()
    val importInfoDialogMessage by viewModel.importInfoDialogMessage.collectAsState()

    fun navigateTo(screen: SettingsSubScreen) {
        navStack.add(currentScreen)
        currentScreen = screen
    }

    fun goBack(): Boolean {
        if (navStack.isNotEmpty()) {
            currentScreen = navStack.removeAt(navStack.lastIndex)
            return true
        }
        return false
    }

    BackHandler {
        if (!goBack()) {
            onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (val screen = currentScreen) {
                            is SettingsSubScreen.Main -> stringResource(R.string.action_settings)
                            is SettingsSubScreen.General -> stringResource(R.string.general)
                            is SettingsSubScreen.Appearance -> stringResource(R.string.appearance)
                            is SettingsSubScreen.Controls -> stringResource(R.string.control)
                            is SettingsSubScreen.BackupRestore -> stringResource(R.string.category_backup_restore)
                            is SettingsSubScreen.Debug -> stringResource(R.string.title_debug)
                            is SettingsSubScreen.GenericFonts -> stringResource(R.string.generic_font_families)
                            is SettingsSubScreen.TapActions -> {
                                when (screen.type) {
                                    SettingsManager.PressOrTapType.NORMAL -> stringResource(R.string.touch_screen_actions_single_tap)
                                    SettingsManager.PressOrTapType.LONG -> stringResource(R.string.touch_screen_actions_long_tap)
                                    SettingsManager.PressOrTapType.DOUBLE -> stringResource(R.string.touch_screen_actions_double_tap)
                                }
                            }
                            is SettingsSubScreen.KeyActions -> stringResource(R.string.keys_actions)
                            is SettingsSubScreen.Rendering -> stringResource(R.string.rendering)
                            is SettingsSubScreen.TTS -> stringResource(R.string.read_aloud_settings)
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (!goBack()) onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (val screen = currentScreen) {
                is SettingsSubScreen.Main -> MainSettings(viewModel, ::navigateTo)
                is SettingsSubScreen.General -> GeneralSettings(viewModel)
                is SettingsSubScreen.Appearance -> AppearanceSettings(viewModel)
                is SettingsSubScreen.Controls -> ControlsSettings(viewModel, ::navigateTo)
                is SettingsSubScreen.BackupRestore -> BackupRestoreSettings(viewModel)
                is SettingsSubScreen.Debug -> DebugSettings(viewModel)
                is SettingsSubScreen.GenericFonts -> GenericFontsSettings(viewModel)
                is SettingsSubScreen.TapActions -> TapActionsSettings(viewModel, screen.type)
                is SettingsSubScreen.KeyActions -> KeyActionsSettings(viewModel)
                is SettingsSubScreen.Rendering -> RenderingSettings(viewModel, ::navigateTo)
                is SettingsSubScreen.TTS -> TTSSettings(viewModel)
            }

            if (importInfoDialogMessage != null) {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissImportInfoDialog() },
                    title = { Text(stringResource(R.string.import_summary_dialog_title)) },
                    text = { Text(importInfoDialogMessage ?: "") },
                    confirmButton = {
                        TextButton(onClick = { viewModel.dismissImportInfoDialog() }) {
                            Text(stringResource(R.string.close))
                        }
                    }
                )
            }
        }
    }
}

// --- Category Tile ---

@Composable
fun CategoryTile(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable { onClick() },
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

// --- Main Settings (Category Tiles) ---

@Composable
fun MainSettings(
    viewModel: SettingsViewModel,
    onNavigate: (SettingsSubScreen) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item {
            CategoryTile(
                icon = Icons.Filled.Settings,
                title = stringResource(R.string.general),
                onClick = { onNavigate(SettingsSubScreen.General) }
            )
        }
        item {
            CategoryTile(
                icon = Icons.Filled.Palette,
                title = stringResource(R.string.appearance),
                onClick = { onNavigate(SettingsSubScreen.Appearance) }
            )
        }
        item {
            CategoryTile(
                icon = Icons.Filled.AutoFixHigh,
                title = stringResource(R.string.rendering),
                onClick = { onNavigate(SettingsSubScreen.Rendering) }
            )
        }
        item {
            CategoryTile(
                icon = Icons.Filled.TouchApp,
                title = stringResource(R.string.control),
                onClick = { onNavigate(SettingsSubScreen.Controls) }
            )
        }
        item {
            CategoryTile(
                icon = Icons.Filled.Headphones,
                title = stringResource(R.string.read_aloud),
                onClick = { onNavigate(SettingsSubScreen.TTS) }
            )
        }
        item {
            CategoryTile(
                icon = Icons.Filled.Sync,
                title = stringResource(R.string.category_backup_restore),
                onClick = { onNavigate(SettingsSubScreen.BackupRestore) }
            )
        }
        item {
            CategoryTile(
                icon = Icons.Filled.BugReport,
                title = stringResource(R.string.title_debug),
                onClick = { onNavigate(SettingsSubScreen.Debug) }
            )
        }
    }
}

// --- General Settings ---

@Composable
fun GeneralSettings(viewModel: SettingsViewModel) {
    val properties by viewModel.properties.collectAsState()

    LazyColumn {
        item {
            SwitchPreference(
                title = stringResource(R.string.fullscreen_mode),
                checked = properties.getBool(PropNames.App.FULLSCREEN, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.FULLSCREEN, if (it) "1" else "0") }
            )
            if (properties.getBool(PropNames.App.FULLSCREEN, false)) {
                SwitchPreference(
                    title = stringResource(R.string.reader_fullscreen_allow_cutout_overlap),
                    summary = stringResource(R.string.reader_fullscreen_allow_cutout_overlap_summary),
                    checked = properties.getBool(PropNames.App.READER_FULLSCREEN_CUTOUT_OVERLAP, false),
                    onCheckedChange = {
                        viewModel.setSetting(
                            PropNames.App.READER_FULLSCREEN_CUTOUT_OVERLAP,
                            if (it) "1" else "0"
                        )
                    }
                )
            }
            ListPreference(
                title = stringResource(R.string.screen_orientation),
                currentValue = properties.getProperty(PropNames.App.SCREEN_ORIENTATION),
                entries = SettingsManager.SUPPORTED_ORIENTATIONS.indices.associate { it.toString() to stringResource(SettingsManager.SUPPORTED_ORIENTATIONS[it].nameResId) },
                onValueChange = { viewModel.setSetting(PropNames.App.SCREEN_ORIENTATION, it) }
            )
            ListPreference(
                title = stringResource(R.string.pages_in_landscape),
                currentValue = properties.getProperty(PropNames.Engine.PROP_LANDSCAPE_PAGES),
                entries = stringArrayResource(R.array.pages_in_landscape_titles).zip(stringArrayResource(R.array.pages_in_landscape_values)).associate { it.second to it.first },
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_LANDSCAPE_PAGES, it) }
            )
            ListPreference(
                title = stringResource(R.string.leave_screen_on_for_up_to),
                currentValue = properties.getProperty(PropNames.App.SCREEN_BACKLIGHT_LOCK),
                entries = stringArrayResource(R.array.screen_lock_titles).zip(stringArrayResource(R.array.screen_lock_values)).associate { it.second to it.first },
                onValueChange = { viewModel.setSetting(PropNames.App.SCREEN_BACKLIGHT_LOCK, it) }
            )
            ListPreference(
                title = stringResource(R.string.action_on_startup),
                currentValue = properties.getProperty(PropNames.App.STARTUP_ACTION),
                entries = stringArrayResource(R.array.action_on_startup_titles).zip(stringArrayResource(R.array.action_on_startup_values)).associate { it.second to it.first },
                onValueChange = { viewModel.setSetting(PropNames.App.STARTUP_ACTION, it) }
            )
            SwitchPreference(
                title = stringResource(R.string.ignore_reading_time_when_finished),
                summary = stringResource(R.string.ignore_reading_time_when_finished_summary),
                checked = properties.getBool(PropNames.App.IGNORE_READING_TIME_WHEN_FINISHED, true),
                onCheckedChange = {
                    viewModel.setSetting(
                        PropNames.App.IGNORE_READING_TIME_WHEN_FINISHED,
                        if (it) "1" else "0"
                    )
                }
            )
        }
    }
}

// --- Appearance Settings ---

@Composable
fun AppearanceSettings(viewModel: SettingsViewModel) {
    val properties by viewModel.properties.collectAsState()

    LazyColumn {
        item {
            ListPreference(
                title = stringResource(R.string.interface_theme),
                currentValue = properties.getProperty(PropNames.App.THEME),
                entries = SettingsManager.SUPPORTED_THEMES.associate { it.name to stringResource(it.nameResId) },
                onValueChange = { viewModel.setSetting(PropNames.App.THEME, it) }
            )
            ListPreference(
                title = stringResource(R.string.interface_language),
                currentValue = properties.getProperty(PropNames.App.LOCALE),
                entries = SettingsManager.SUPPORTED_LANGUAGES.associate { it.name to stringResource(it.nameResId) },
                onValueChange = { viewModel.setSetting(PropNames.App.LOCALE, it) }
            )
            SwitchPreference(
                title = stringResource(R.string.night_mode),
                checked = properties.getBool(PropNames.App.NIGHT_MODE, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.NIGHT_MODE, if (it) "1" else "0") }
            )
            if (!properties.getBool(PropNames.App.FULLSCREEN, false)) {
                ListPreference(
                    title = stringResource(R.string.toolbar_position),
                    currentValue = properties.getProperty(PropNames.App.TOOLBAR_LOCATION),
                    entries = stringArrayResource(R.array.toolbar_pos_titles).zip(stringArrayResource(R.array.toolbar_pos_values)).associate { it.second to it.first },
                    onValueChange = { viewModel.setSetting(PropNames.App.TOOLBAR_LOCATION, it) }
                )
            }
        }
    }
}

// --- Controls Settings ---

@Composable
fun ControlsSettings(
    viewModel: SettingsViewModel,
    onNavigate: (SettingsSubScreen) -> Unit
) {
    val properties by viewModel.properties.collectAsState()

    LazyColumn {
        item {
            PreferenceCategory(title = stringResource(R.string.control))
            // Double tap mode: 0=disabled, 1=select text, 2=run action
            // Maps to two boolean flags: DOUBLE_TAP_ACTIONS and DOUBLE_TAP_SELECTION
            val doubleTapActions = properties.getBool(PropNames.App.DOUBLE_TAP_ACTIONS, false)
            val doubleTapSelection = properties.getBool(PropNames.App.DOUBLE_TAP_SELECTION, false)
            val doubleTapMode = when {
                doubleTapActions -> "2"  // Run action
                doubleTapSelection -> "1"  // Select text
                else -> "0"  // Disabled
            }
            ListPreference(
                title = stringResource(R.string.double_tap_mode),
                currentValue = doubleTapMode,
                entries = stringArrayResource(R.array.dbltap_titles).zip(stringArrayResource(R.array.dbltap_values)).associate { it.second to it.first },
                onValueChange = { value ->
                    val (actions, selection) = when (value) {
                        "2" -> "1" to "0"  // Run action
                        "1" -> "0" to "1"  // Select text
                        else -> "0" to "0"  // Disabled
                    }
                    viewModel.setSetting(PropNames.App.DOUBLE_TAP_ACTIONS, actions)
                    viewModel.setSetting(PropNames.App.DOUBLE_TAP_SELECTION, selection)
                }
            )
            // Long tap mode: 0=disabled, 1=select text, 2=run action
            // Maps to two boolean flags: LONG_TAP_ACTIONS and LONG_TAP_SELECTION
            val longTapActions = properties.getBool(PropNames.App.LONG_TAP_ACTIONS, false)
            val longTapSelection = properties.getBool(PropNames.App.LONG_TAP_SELECTION, false)
            val longTapMode = when {
                longTapActions -> "2"  // Run action
                longTapSelection -> "1"  // Select text
                else -> "0"  // Disabled
            }
            ListPreference(
                title = stringResource(R.string.long_tap_mode),
                currentValue = longTapMode,
                entries = stringArrayResource(R.array.longtap_titles).zip(stringArrayResource(R.array.longtap_values)).associate { it.second to it.first },
                onValueChange = { value ->
                    val (actions, selection) = when (value) {
                        "2" -> "1" to "0"  // Run action
                        "1" -> "0" to "1"  // Select text
                        else -> "0" to "0"  // Disabled
                    }
                    viewModel.setSetting(PropNames.App.LONG_TAP_ACTIONS, actions)
                    viewModel.setSetting(PropNames.App.LONG_TAP_SELECTION, selection)
                }
            )
            ListPreference(
                title = stringResource(R.string.library_item_single_tap_action),
                currentValue = properties.getProperty(PropNames.App.LIBRARY_ITEM_TAP_ACTION, "1"),
                entries = stringArrayResource(R.array.library_item_tap_action_titles)
                    .zip(stringArrayResource(R.array.library_item_tap_action_values))
                    .associate { it.second to it.first },
                onValueChange = { viewModel.setSetting(PropNames.App.LIBRARY_ITEM_TAP_ACTION, it) }
            )
            ListPreference(
                title = stringResource(R.string.adjust_screen_brightness_by_sliding_along_the_edge_of_the_screen),
                currentValue = properties.getProperty(PropNames.App.FLICK_BACKLIGHT_CONTROL),
                entries = stringArrayResource(R.array.brightness_control_titles).zip(stringArrayResource(R.array.brightness_control_values)).associate { it.second to it.first },
                onValueChange = { viewModel.setSetting(PropNames.App.FLICK_BACKLIGHT_CONTROL, it) }
            )

            val actionOptions = ReaderActionRegistry.AVAILABLE_ACTIONS.associate { it.id to stringResource(it.nameResId) }
            ListPreference(
                title = stringResource(R.string.selection_action),
                currentValue = properties.getProperty(PropNames.App.SELECTION_ACTION),
                entries = actionOptions,
                onValueChange = { viewModel.setSetting(PropNames.App.SELECTION_ACTION, it) }
            )
            ListPreference(
                title = stringResource(R.string.dictionary),
                currentValue = properties.getProperty(PropNames.App.DICTIONARY),
                entries = mapOf(
                    ExtDictionaryRegistry.DEFAULT.id to ExtDictionaryRegistry.DEFAULT.name,
                ),
                onValueChange = { viewModel.setSetting(PropNames.App.DICTIONARY, it) }
            )
            if (properties.getBool(PropNames.App.DOUBLE_TAP_ACTIONS, false)) {
                ClickablePreference(
                    title = stringResource(R.string.touch_screen_actions_double_tap),
                    onClick = { onNavigate(SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.DOUBLE)) }
                )
            }
            ClickablePreference(
                title = stringResource(R.string.touch_screen_actions_single_tap),
                onClick = { onNavigate(SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.NORMAL)) }
            )
            ClickablePreference(
                title = stringResource(R.string.touch_screen_actions_long_tap),
                onClick = { onNavigate(SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.LONG)) }
            )
            SwitchPreference(
                title = stringResource(R.string.show_tap_zones_on_open),
                checked = properties.getBool(PropNames.App.SHOW_TAP_ZONES_ON_OPEN, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.SHOW_TAP_ZONES_ON_OPEN, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(R.string.tap_zones_keep_until_tapped),
                summary = stringResource(R.string.tap_zones_keep_until_tapped_summary),
                checked = properties.getBool(PropNames.App.TAP_ZONES_KEEP_UNTIL_TAPPED, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.TAP_ZONES_KEEP_UNTIL_TAPPED, if (it) "1" else "0") }
            )
            ClickablePreference(
                title = stringResource(R.string.keys_actions),
                onClick = { onNavigate(SettingsSubScreen.KeyActions) }
            )
        }
    }
}

// --- Backup & Restore Settings ---

@Composable
fun BackupRestoreSettings(viewModel: SettingsViewModel) {
    val properties by viewModel.properties.collectAsState()
    var showImportModeDialog by remember { mutableStateOf(false) }
    var pendingMergeMode by remember { mutableStateOf(true) }

    val exportReadingInfoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { viewModel.exportReadingInfo(it) }
    }

    val importReadingInfoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importReadingInfo(it, pendingMergeMode) }
    }

    val syncDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { viewModel.setSyncDirectory(it) }
    }

    if (showImportModeDialog) {
        AlertDialog(
            onDismissRequest = { showImportModeDialog = false },
            title = { Text(stringResource(R.string.import_mode_title)) },
            text = {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                pendingMergeMode = true
                                showImportModeDialog = false
                                importReadingInfoLauncher.launch(arrayOf("application/json", "application/octet-stream"))
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(
                            selected = true,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.import_mode_merge),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.import_mode_merge_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                pendingMergeMode = false
                                showImportModeDialog = false
                                importReadingInfoLauncher.launch(arrayOf("application/json", "application/octet-stream"))
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(
                            selected = false,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.import_mode_overwrite),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.import_mode_overwrite_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }

    LazyColumn {
        item {
            ClickablePreference(
                title = stringResource(R.string.sync_dir),
                summary = (properties.getProperty(PropNames.App.SYNC_DIR) ?: "").ifEmpty { stringResource(R.string.sync_dir_summary) },
                onClick = { syncDirLauncher.launch(null) }
            )
            ListPreference(
                title = stringResource(R.string.backup_frequency),
                currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_FREQUENCY),
                entries = mapOf(
                    "0" to stringResource(R.string.backup_manual),
                    "1" to stringResource(R.string.backup_6h),
                    "2" to stringResource(R.string.backup_12h),
                    "3" to stringResource(R.string.backup_daily),
                    "4" to stringResource(R.string.backup_2d),
                    "5" to stringResource(R.string.backup_weekly)
                ),
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_FREQUENCY, it) }
            )
            ListPreference(
                title = stringResource(R.string.backup_count),
                currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_COUNT),
                entries = (1..20).associate { it.toString() to it.toString() },
                onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_COUNT, it) }
            )
            ClickablePreference(
                title = stringResource(R.string.export_reading_info),
                onClick = {
                    val fileName = "lxreader-backup-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.json"
                    exportReadingInfoLauncher.launch(fileName)
                }
            )
            ClickablePreference(
                title = stringResource(R.string.import_reading_info),
                onClick = {
                    showImportModeDialog = true
                }
            )
        }
    }
}

// --- Debug Settings ---

@Composable
fun DebugSettings(viewModel: SettingsViewModel) {
    val properties by viewModel.properties.collectAsState()

    LazyColumn {
        item {
            SwitchPreference(
                title = stringResource(R.string.enable_program_logging),
                checked = properties.getBool(PropNames.App.LOGGING_ALWAYS, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.LOGGING_ALWAYS, if (it) "1" else "0") }
            )
            ClickablePreference(
                title = stringResource(R.string.pref_clear_cover_cache_title),
                summary = stringResource(R.string.pref_clear_cover_cache_summary),
                onClick = {
                    viewModel.clearCoverCache {
                        // Success handling already shows toast in VM
                    }
                }
            )
        }
    }
}

// --- Generic Fonts Settings ---

@Composable
fun GenericFontsSettings(viewModel: SettingsViewModel) {
    val properties by viewModel.properties.collectAsState()
    val fontFamilies by viewModel.fontFamilies.collectAsState()
    val monoFontFamilies by viewModel.monospaceFontFamilies.collectAsState()
    val fonts = fontFamilies.associate { it to it }
    val monoFonts = monoFontFamilies.associate { it to it }

    LazyColumn {
        item {
            ListPreference(
                title = stringResource(R.string.serif_font),
                currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_SERIF_FONT_FACE),
                entries = fonts,
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_SERIF_FONT_FACE, it) }
            )
            ListPreference(
                title = stringResource(R.string.sans_serif_font),
                currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_SANS_SERIF_FONT_FACE),
                entries = fonts,
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_SANS_SERIF_FONT_FACE, it) }
            )
            ListPreference(
                title = stringResource(R.string.cursive_font),
                currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_CURSIVE_FONT_FACE),
                entries = fonts,
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_CURSIVE_FONT_FACE, it) }
            )
            ListPreference(
                title = stringResource(R.string.fantasy_font),
                currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_FANTASY_FONT_FACE),
                entries = fonts,
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_FANTASY_FONT_FACE, it) }
            )
            ListPreference(
                title = stringResource(R.string.monospace_font),
                currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_MONOSPACE_FONT_FACE),
                entries = monoFonts,
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_MONOSPACE_FONT_FACE, it) }
            )
        }
    }
}

// --- Rendering Settings ---

@Composable
fun RenderingSettings(viewModel: SettingsViewModel, onNavigate: (SettingsSubScreen) -> Unit) {
    val properties by viewModel.properties.collectAsState()

    LazyColumn {
        item {
            PreferenceCategory(title = stringResource(R.string.category_rendering_title))
            ClickablePreference(
                title = stringResource(R.string.generic_font_families),
                summary = stringResource(R.string.tap_to_customize),
                onClick = { onNavigate(SettingsSubScreen.GenericFonts) }
            )
            ListPreference(
                title = stringResource(R.string.view_mode),
                currentValue = properties.getProperty(PropNames.Engine.PROP_PAGE_VIEW_MODE),
                entries = stringArrayResource(R.array.viewMode_titles).zip(stringArrayResource(R.array.viewMode_values)).associate { it.second to it.first },
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_PAGE_VIEW_MODE, it) }
            )
            if (properties.getInt(PropNames.Engine.PROP_PAGE_VIEW_MODE, 1) == 1) {
                ListPreference(
                    title = stringResource(R.string.page_flip_animation),
                    currentValue = properties.getProperty(PropNames.App.PAGE_ANIM_TYPE),
                    entries = stringArrayResource(R.array.page_flip_anim_titles).zip(stringArrayResource(R.array.page_flip_anim_values)).associate { it.second to it.first },
                    onValueChange = { viewModel.setSetting(PropNames.App.PAGE_ANIM_TYPE, it) }
                )
            }

            PreferenceCategory(title = stringResource(R.string.rendering_options))
            SwitchPreference(
                title = stringResource(R.string.show_footnotes_at_bottom_of_page),
                checked = properties.getBool(PropNames.Engine.PROP_FOOTNOTES, true),
                onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_FOOTNOTES, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(R.string.allow_embedded_document_styles),
                checked = properties.getBool(PropNames.Engine.PROP_EMBEDDED_STYLES, true),
                onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_EMBEDDED_STYLES, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(R.string.allow_embedded_document_fonts),
                checked = properties.getBool(PropNames.Engine.PROP_EMBEDDED_FONTS, true),
                onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_EMBEDDED_FONTS, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(R.string.allow_hyphenations),
                checked = properties.getBool(PropNames.Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, true),
                onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(R.string.hanging_punctuation),
                checked = properties.getBool(PropNames.Engine.PROP_FLOATING_PUNCTUATION, true),
                onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_FLOATING_PUNCTUATION, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(R.string.kerning),
                checked = properties.getBool(PropNames.Engine.PROP_FONT_KERNING_ENABLED, true),
                onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_KERNING_ENABLED, if (it) "1" else "0") }
            )
            ListPreference(
                title = stringResource(R.string.font_hinting),
                currentValue = properties.getProperty(PropNames.Engine.PROP_FONT_HINTING),
                entries = stringArrayResource(R.array.font_hinting).indices.associate { it.toString() to stringArrayResource(R.array.font_hinting)[it] },
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_HINTING, it) }
            )
            ListPreference(
                title = stringResource(R.string.text_shaping),
                currentValue = properties.getProperty(PropNames.Engine.PROP_FONT_SHAPING),
                entries = stringArrayResource(R.array.text_shaping).indices.associate { it.toString() to stringArrayResource(R.array.text_shaping)[it] },
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_SHAPING, it) }
            )
            ListPreference(
                title = stringResource(R.string.font_antialiasing),
                currentValue = properties.getProperty(PropNames.Engine.PROP_FONT_ANTIALIASING),
                entries = mapOf(
                    "0" to stringResource(R.string.disabled),
                    "2" to "Gray",
                    "4" to "LCD RGB",
                    "5" to "LCD BGR"
                ),
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_ANTIALIASING, it) }
            )

            PreferenceCategory(title = stringResource(R.string.bookmarks_title))
            ListPreference(
                title = stringResource(R.string.show_bookmarks),
                currentValue = properties.getProperty(PropNames.Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS),
                entries = stringArrayResource(R.array.show_bookmarks_titles).zip(stringArrayResource(R.array.show_bookmarks_values)).associate { it.second to it.first },
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS, it) }
            )
        }
    }
}

// --- Tap Actions Settings ---

@Composable
fun TapActionsSettings(viewModel: SettingsViewModel, type: SettingsManager.PressOrTapType) {
    val properties by viewModel.properties.collectAsState()
    val actionOptions = ReaderActionRegistry.AVAILABLE_ACTIONS.associate { it.id to stringResource(it.nameResId) }
    var selectedZone by remember { mutableStateOf(-1) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.tap_to_customize),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        TapZoneGrid(
            properties = properties,
            type = type,
            actionOptions = actionOptions,
            onZoneClick = { selectedZone = it }
        )
    }

    if (selectedZone in 0..8) {
        val propName = getTapZonePropName(selectedZone, type)
        val currentAction = properties.getProperty(propName) ?: "NONE"
        ActionPickerDialog(
            zoneNumber = selectedZone + 1,
            currentActionId = currentAction,
            actionOptions = actionOptions,
            onActionSelected = { actionId ->
                viewModel.setSetting(propName, actionId)
                selectedZone = -1
            },
            onDismiss = { selectedZone = -1 }
        )
    }
}

@Composable
private fun TapZoneGrid(
    properties: SRProperties,
    type: SettingsManager.PressOrTapType,
    actionOptions: Map<String, String>,
    onZoneClick: (Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            for (row in 0..2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (col in 0..2) {
                        val zone = row * 3 + col
                        val propName = getTapZonePropName(zone, type)
                        val actionId = properties.getProperty(propName) ?: "NONE"
                        val actionName = actionOptions[actionId] ?: actionId

                        TapZoneCell(
                            zoneNumber = zone + 1,
                            actionName = actionName,
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.2f),
                            onClick = { onZoneClick(zone) }
                        )
                    }
                }
                if (row < 2) {
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

private fun getKeyActionPropName(keyCode: Int, type: SettingsManager.PressOrTapType): String {
    val prefix = PropNames.App.KEY_ACTIONS_PRESS_BASE
    return when (type) {
        SettingsManager.PressOrTapType.NORMAL -> "$prefix$keyCode"
        SettingsManager.PressOrTapType.LONG -> "${prefix}long.$keyCode"
        else -> "$prefix$keyCode" // DOUBLE not used for key actions
    }
}

@Composable
private fun TapZoneCell(
    zoneNumber: Int,
    actionName: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "$zoneNumber",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = actionName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ActionPickerDialog(
    zoneNumber: Int,
    currentActionId: String,
    actionOptions: Map<String, String>,
    onActionSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tap_zone_select_action, zoneNumber)) },
        text = {
            LazyColumn {
                items(actionOptions.toList()) { (actionId, actionLabel) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onActionSelected(actionId) }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = actionId == currentActionId,
                            onClick = { onActionSelected(actionId) }
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private fun getTapZonePropName(zone: Int, type: SettingsManager.PressOrTapType): String {
    val prefix = PropNames.App.TAP_ZONE_ACTIONS_TAP_BASE
    return when (type) {
        SettingsManager.PressOrTapType.NORMAL -> "$prefix$zone"
        SettingsManager.PressOrTapType.LONG -> "${prefix}long.$zone"
        SettingsManager.PressOrTapType.DOUBLE -> "${prefix}double.$zone"
    }
}

private fun getTapZoneNameResId(zone: Int): Int {
    return when (zone) {
        0 -> R.string._1_upper_left
        1 -> R.string._2_middle_top
        2 -> R.string._3_upper_right
        3 -> R.string._4_middle_left
        4 -> R.string._5_screen_center
        5 -> R.string._6_middle_right
        6 -> R.string._7_lower_left
        7 -> R.string._8_middle_bottom
        8 -> R.string._9_lower_right
        else -> R.string.stub
    }
}

// --- Key Actions Settings ---

@Composable
fun KeyActionsSettings(viewModel: SettingsViewModel) {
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

    LazyColumn {
        item {
            PreferenceCategory(title = stringResource(R.string.keys_actions))
            SwitchPreference(
                title = stringResource(R.string.allow_volume_keys),
                checked = allowVolumeKeys,
                onCheckedChange = { viewModel.setSetting(PropNames.App.KEY_ACTIONS_ENABLE_VOLUME_KEYS, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(R.string.handle_long_key_press),
                checked = handleLongPress,
                onCheckedChange = { viewModel.setSetting(PropNames.App.KEY_ACTIONS_HANDLE_LONG_PRESS, if (it) "1" else "0") }
            )
        }

        item { PreferenceCategory(title = stringResource(R.string.keys_actions)) }
        item {
            Column {
                if (hasPermanentMenuKey && KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_MENU)) {
                    val menuProp = getKeyActionPropName(KeyEvent.KEYCODE_MENU, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(R.string.key_menu),
                        currentValue = properties.getProperty(menuProp),
                        entries = actionsMap,
                        onValueChange = { viewModel.setSetting(menuProp, it) }
                    )
                }
                if (haveDpadKeys) {
                    val dpadKeys = listOf(
                        KeyEvent.KEYCODE_DPAD_LEFT to R.string.key_left,
                        KeyEvent.KEYCODE_DPAD_RIGHT to R.string.key_right,
                        KeyEvent.KEYCODE_DPAD_UP to R.string.key_up,
                        KeyEvent.KEYCODE_DPAD_DOWN to R.string.key_down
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
                        title = stringResource(R.string.key_search),
                        currentValue = properties.getProperty(searchProp),
                        entries = actionsMap,
                        onValueChange = { viewModel.setSetting(searchProp, it) }
                    )
                }
                if (hasHardwareKeyboard) {
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_PAGE_UP)) {
                        val pageUpProp = getKeyActionPropName(KeyEvent.KEYCODE_PAGE_UP, SettingsManager.PressOrTapType.NORMAL)
                        ListPreference(
                            title = stringResource(R.string.key_page_up),
                            currentValue = properties.getProperty(pageUpProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(pageUpProp, it) }
                        )
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_PAGE_DOWN)) {
                        val pageDownProp = getKeyActionPropName(KeyEvent.KEYCODE_PAGE_DOWN, SettingsManager.PressOrTapType.NORMAL)
                        ListPreference(
                            title = stringResource(R.string.key_page_down),
                            currentValue = properties.getProperty(pageDownProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(pageDownProp, it) }
                        )
                    }
                }
                if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_VOLUME_UP)) {
                    val volUpProp = getKeyActionPropName(KeyEvent.KEYCODE_VOLUME_UP, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(R.string.key_volume_up),
                        currentValue = properties.getProperty(volUpProp),
                        entries = actionsMap,
                        enabled = allowVolumeKeys,
                        onValueChange = { viewModel.setSetting(volUpProp, it) }
                    )
                }
                if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_VOLUME_DOWN)) {
                    val volDownProp = getKeyActionPropName(KeyEvent.KEYCODE_VOLUME_DOWN, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(R.string.key_volume_down),
                        currentValue = properties.getProperty(volDownProp),
                        entries = actionsMap,
                        enabled = allowVolumeKeys,
                        onValueChange = { viewModel.setSetting(volDownProp, it) }
                    )
                }
                if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_CAMERA)) {
                    val cameraProp = getKeyActionPropName(KeyEvent.KEYCODE_CAMERA, SettingsManager.PressOrTapType.NORMAL)
                    ListPreference(
                        title = stringResource(R.string.key_camera),
                        currentValue = properties.getProperty(cameraProp),
                        entries = actionsMap,
                        onValueChange = { viewModel.setSetting(cameraProp, it) }
                    )
                }
            }
        }

        if (handleLongPress) {
            item { PreferenceCategory(title = stringResource(R.string.keys_actions_long_press)) }
            item {
                Column {
                    if (hasPermanentMenuKey && KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_MENU)) {
                        val menuProp = getKeyActionPropName(KeyEvent.KEYCODE_MENU, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(R.string.key_menu),
                            currentValue = properties.getProperty(menuProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(menuProp, it) }
                        )
                    }
                    if (haveDpadKeys) {
                        val dpadKeys = listOf(
                            KeyEvent.KEYCODE_DPAD_LEFT to R.string.key_left,
                            KeyEvent.KEYCODE_DPAD_RIGHT to R.string.key_right,
                            KeyEvent.KEYCODE_DPAD_UP to R.string.key_up,
                            KeyEvent.KEYCODE_DPAD_DOWN to R.string.key_down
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
                            title = stringResource(R.string.key_search),
                            currentValue = properties.getProperty(searchProp),
                            entries = actionsMap,
                            onValueChange = { viewModel.setSetting(searchProp, it) }
                        )
                    }
                    if (hasHardwareKeyboard) {
                        if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_PAGE_UP)) {
                            val pageUpProp = getKeyActionPropName(KeyEvent.KEYCODE_PAGE_UP, SettingsManager.PressOrTapType.LONG)
                            ListPreference(
                                title = stringResource(R.string.key_page_up),
                                currentValue = properties.getProperty(pageUpProp),
                                entries = actionsMap,
                                onValueChange = { viewModel.setSetting(pageUpProp, it) }
                            )
                        }
                        if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_PAGE_DOWN)) {
                            val pageDownProp = getKeyActionPropName(KeyEvent.KEYCODE_PAGE_DOWN, SettingsManager.PressOrTapType.LONG)
                            ListPreference(
                                title = stringResource(R.string.key_page_down),
                                currentValue = properties.getProperty(pageDownProp),
                                entries = actionsMap,
                                onValueChange = { viewModel.setSetting(pageDownProp, it) }
                            )
                        }
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_VOLUME_UP)) {
                        val volUpProp = getKeyActionPropName(KeyEvent.KEYCODE_VOLUME_UP, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(R.string.key_volume_up),
                            currentValue = properties.getProperty(volUpProp),
                            entries = actionsMap,
                            enabled = allowVolumeKeys,
                            onValueChange = { viewModel.setSetting(volUpProp, it) }
                        )
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_VOLUME_DOWN)) {
                        val volDownProp = getKeyActionPropName(KeyEvent.KEYCODE_VOLUME_DOWN, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(R.string.key_volume_down),
                            currentValue = properties.getProperty(volDownProp),
                            entries = actionsMap,
                            enabled = allowVolumeKeys,
                            onValueChange = { viewModel.setSetting(volDownProp, it) }
                        )
                    }
                    if (KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_CAMERA)) {
                        val cameraProp = getKeyActionPropName(KeyEvent.KEYCODE_CAMERA, SettingsManager.PressOrTapType.LONG)
                        ListPreference(
                            title = stringResource(R.string.key_camera),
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

// --- TTS Settings ---

@Composable
fun TTSSettings(viewModel: SettingsViewModel) {
    val properties by viewModel.properties.collectAsState()
    val engines by viewModel.ttsEngines.collectAsState()
    val languages by viewModel.ttsLanguages.collectAsState()
    val voices by viewModel.ttsVoices.collectAsState()

    val importDictLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importTTSDictionary(it) }
    }

    LazyColumn {
        item {
            ListPreference(
                title = stringResource(R.string.options_tts_engine),
                currentValue = properties.getProperty(PropNames.App.TTS_ENGINE),
                entries = engines,
                onValueChange = { viewModel.updateTTSEngine(it) }
            )
            SwitchPreference(
                title = stringResource(R.string.options_tts_autoset_language),
                checked = properties.getBool(PropNames.App.TTS_USE_DOC_LANG, true),
                onCheckedChange = { viewModel.setSetting(PropNames.App.TTS_USE_DOC_LANG, if (it) "1" else "0") }
            )
            ListPreference(
                title = stringResource(R.string.options_tts_language),
                currentValue = properties.getProperty(PropNames.App.TTS_FORCE_LANGUAGE),
                entries = languages,
                onValueChange = { viewModel.updateTTSLanguage(it) }
            )
            ListPreference(
                title = stringResource(R.string.options_tts_voice),
                currentValue = properties.getProperty(PropNames.App.TTS_VOICE),
                entries = voices,
                onValueChange = { viewModel.updateTTSVoice(it) }
            )
            PreferenceCategory(title = stringResource(R.string.dictionaries))
            SwitchPreference(
                title = stringResource(R.string.options_tts_use_dictionary),
                checked = properties.getBool(PropNames.App.TTS_USE_DICTIONARY, true),
                onCheckedChange = { viewModel.setSetting(PropNames.App.TTS_USE_DICTIONARY, if (it) "1" else "0") }
            )
            ClickablePreference(
                title = stringResource(R.string.import_dictionary),
                summary = stringResource(R.string.tap_to_import_dictionary),
                onClick = { importDictLauncher.launch(arrayOf("application/json", "text/plain")) }
            )
        }
    }
}

// --- Common UI Components ---

@Composable
fun PreferenceCategory(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp, end = 16.dp)
    )
}

@Composable
fun ClickablePreference(
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = {
            Text(
                text = title,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        },
        supportingContent = summary?.let {
            {
                Text(
                    text = it,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                )
            }
        },
        modifier = Modifier.clickable(enabled = enabled) { onClick() }
    )
}

@Composable
fun SwitchPreference(
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = {
            Text(
                text = title,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        },
        supportingContent = summary?.let {
            {
                Text(
                    text = it,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                )
            }
        },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        },
        modifier = Modifier.clickable(enabled = enabled) { onCheckedChange(!checked) }
    )
}

@Composable
fun ListPreference(
    title: String,
    currentValue: String?,
    entries: Map<String, String>,
    enabled: Boolean = true,
    onValueChange: (String) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }

    ListItem(
        headlineContent = {
            Text(
                text = title,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        },
        supportingContent = {
            Text(
                text = entries[currentValue] ?: stringResource(R.string.value_not_set),
                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            )
        },
        modifier = Modifier.clickable(enabled = enabled) { showDialog = true }
    )

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(title) },
            text = {
                LazyColumn {
                    items(entries.toList()) { (value, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onValueChange(value)
                                    showDialog = false
                                }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = value == currentValue, onClick = null)
                            Spacer(Modifier.width(16.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
