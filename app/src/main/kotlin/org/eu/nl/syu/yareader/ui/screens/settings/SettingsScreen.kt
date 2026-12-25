/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShieldMoon
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TextFormat
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.eu.nl.syu.yareader.ui.screens.reader.ProgressState
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderProgressOverlay
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.dictionary.ExtDictionaryRegistry
import org.eu.nl.syu.yareader.reader.ReaderActionRegistry
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.screens.settings.backup.BackupRestoreSettings
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ReadingInfoExportScreen
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ReadingInfoImportReviewScreen
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.statusBarTopAppBarWindowInsets
import java.util.*
import kotlin.math.roundToInt

sealed class SettingsSubScreen {
    object Main : SettingsSubScreen()
    object General : SettingsSubScreen()
    object Appearance : SettingsSubScreen()
    object Controls : SettingsSubScreen()
    object BackupRestore : SettingsSubScreen()
    object ExportReadingInfo : SettingsSubScreen()
    object Debug : SettingsSubScreen()
    object GenericFonts : SettingsSubScreen()
    data class TapActions(val type: SettingsManager.PressOrTapType) : SettingsSubScreen()
    object KeyActions : SettingsSubScreen()
    object Rendering : SettingsSubScreen()
    object TTS : SettingsSubScreen()
}

private data class SettingsSearchEntry(
    val title: String,
    val summary: String?,
    val path: List<String>,
    val target: SettingsSubScreen
)

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    showIncognitoStrip: Boolean = false,
    onBack: () -> Unit
) {
    var currentScreen by remember { mutableStateOf<SettingsSubScreen>(SettingsSubScreen.Main) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val navStack = remember { mutableListOf<SettingsSubScreen>() }
    val properties by viewModel.properties.collectAsState()
    val importInfoDialogMessage by viewModel.importInfoDialogMessage.collectAsState()
    val importPreview by viewModel.importPreview.collectAsState()
    val exportState by viewModel.readingInfoExportState.collectAsState()
    val audioRescanInProgress by viewModel.audioRescanInProgress.collectAsState()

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

    BackHandler(enabled = navStack.isNotEmpty() || searchQuery.isNotEmpty() ||
        (currentScreen is SettingsSubScreen.BackupRestore && (importPreview.loading || importPreview.committing || importPreview.conflicts.isNotEmpty() || importPreview.errorMessage != null)) ||
        (currentScreen is SettingsSubScreen.ExportReadingInfo && exportState.inProgress)
    ) {
        if (currentScreen is SettingsSubScreen.Main && searchQuery.isNotEmpty()) {
            searchQuery = ""
        } else if (currentScreen is SettingsSubScreen.BackupRestore && (importPreview.loading || importPreview.committing || importPreview.conflicts.isNotEmpty() || importPreview.errorMessage != null)) {
            viewModel.cancelReadingInfoImport()
        } else if (currentScreen is SettingsSubScreen.ExportReadingInfo && exportState.inProgress) {
            return@BackHandler
        } else if (!goBack()) {
            onBack()
        }
    }

    Scaffold(
        contentWindowInsets = statusBarScaffoldContentWindowInsets(showIncognitoStrip),
        topBar = {
            TopAppBar(
                windowInsets = statusBarTopAppBarWindowInsets(showIncognitoStrip),
                title = {
                    Text(
                        when (val screen = currentScreen) {
                            is SettingsSubScreen.Main -> stringResource(R.string.action_settings)
                            is SettingsSubScreen.General -> stringResource(R.string.general)
                            is SettingsSubScreen.Appearance -> stringResource(R.string.appearance)
                            is SettingsSubScreen.Controls -> stringResource(R.string.control)
                            is SettingsSubScreen.BackupRestore -> stringResource(R.string.category_backup_restore)
                            is SettingsSubScreen.ExportReadingInfo -> stringResource(R.string.export_reading_info)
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
                        if (currentScreen is SettingsSubScreen.Main && searchQuery.isNotEmpty()) {
                            searchQuery = ""
                        } else if (!goBack()) {
                            onBack()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when (val screen = currentScreen) {
                is SettingsSubScreen.Main -> MainSettings(
                    viewModel = viewModel,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onNavigate = ::navigateTo
                )
                is SettingsSubScreen.General -> GeneralSettings(viewModel)
                is SettingsSubScreen.Appearance -> AppearanceSettings(viewModel)
                is SettingsSubScreen.Controls -> ControlsSettings(viewModel, ::navigateTo)
                is SettingsSubScreen.BackupRestore -> {
                    if (importPreview.loading || importPreview.committing || importPreview.conflicts.isNotEmpty() || importPreview.errorMessage != null) {
                        ReadingInfoImportReviewScreen(viewModel)
                    } else {
                        BackupRestoreSettings(
                            viewModel = viewModel,
                            onExportReadingInfo = { navigateTo(SettingsSubScreen.ExportReadingInfo) }
                        )
                    }
                }
                is SettingsSubScreen.ExportReadingInfo -> ReadingInfoExportScreen(
                    viewModel = viewModel,
                    onCancel = {
                        if (goBack()) Unit else onBack()
                    },
                    onFinish = {
                        if (!goBack()) onBack()
                    }
                )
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

            if (audioRescanInProgress) {
                // Reuse the reader progress overlay so the UX is consistent with other long-running tasks.
                // Audiobook rescan does not currently emit fine-grained progress, so show an indeterminate state.
                val state = ProgressState(
                    taskName = stringResource(R.string.debug_rescan_audiobooks),
                    progress = 0,
                    isIndeterminate = true,
                    filePath = "",
                    title = null,
                    authors = null,
                    format = null
                )

                Dialog(
                    onDismissRequest = {},
                    properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
                ) {
                    ReaderProgressOverlay(state = state)
                }
            }
        }
    }
}

@Composable
fun CategoryTile(
    icon: ImageVector,
    title: String,
    iconTint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = iconTint
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun MainSettings(
    viewModel: SettingsViewModel,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onNavigate: (SettingsSubScreen) -> Unit
) {
    val searchEntries = rememberSettingsSearchEntries()
    val normalizedQuery = searchQuery.trim().lowercase(Locale.ROOT)
    val queryTokens = remember(normalizedQuery) {
        normalizedQuery.split(Regex("\\s+")).filter { it.isNotBlank() }
    }
    val filteredEntries = remember(searchEntries, queryTokens) {
        if (queryTokens.isEmpty()) {
            emptyList()
        } else {
            searchEntries.filter { entry ->
                val haystack = listOf(
                    entry.title,
                    entry.summary,
                    entry.path.drop(1).joinToString(" ")
                ).filterNotNull().joinToString(" ").lowercase(Locale.ROOT)
                queryTokens.all { haystack.contains(it) }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.cancel))
                    }
                }
            },
            placeholder = { Text(stringResource(R.string.action_settings)) }
        )

        if (queryTokens.isEmpty()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                item {
                    CategoryTile(
                        icon = Icons.Outlined.Settings,
                        title = stringResource(R.string.general),
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = { onNavigate(SettingsSubScreen.General) }
                    )
                }
                item {
                    CategoryTile(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.appearance),
                        iconTint = MaterialTheme.colorScheme.secondary,
                        onClick = { onNavigate(SettingsSubScreen.Appearance) }
                    )
                }
                item {
                    CategoryTile(
                        icon = Icons.Outlined.AutoFixHigh,
                        title = stringResource(R.string.rendering),
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        onClick = { onNavigate(SettingsSubScreen.Rendering) }
                    )
                }
                item {
                    CategoryTile(
                        icon = Icons.Outlined.TouchApp,
                        title = stringResource(R.string.control),
                        iconTint = MaterialTheme.colorScheme.error,
                        onClick = { onNavigate(SettingsSubScreen.Controls) }
                    )
                }
                item {
                    CategoryTile(
                        icon = Icons.Outlined.Headphones,
                        title = stringResource(R.string.read_aloud),
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = { onNavigate(SettingsSubScreen.TTS) }
                    )
                }
                item {
                    CategoryTile(
                        icon = Icons.Outlined.Sync,
                        title = stringResource(R.string.category_backup_restore),
                        iconTint = MaterialTheme.colorScheme.secondary,
                        onClick = { onNavigate(SettingsSubScreen.BackupRestore) }
                    )
                }
                item {
                    CategoryTile(
                        icon = Icons.Outlined.BugReport,
                        title = stringResource(R.string.title_debug),
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        onClick = { onNavigate(SettingsSubScreen.Debug) }
                    )
                }
                item {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.version_s, BuildConfig.VERSION_NAME),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                item {
                    Text(
                        text = stringResource(R.string.settings_search_results, filteredEntries.size),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (filteredEntries.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.no_matching_settings),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(filteredEntries, key = { it.path.joinToString("/") + "/" + it.title }) { entry ->
                        SearchResultPreference(
                            title = entry.title,
                            summary = entry.summary,
                            path = entry.path.joinToString(" > "),
                            onClick = { onNavigate(entry.target) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberSettingsSearchEntries(): List<SettingsSearchEntry> {
    val app = stringResource(R.string.action_settings)
    val general = stringResource(R.string.general)
    val appearance = stringResource(R.string.appearance)
    val rendering = stringResource(R.string.rendering)
    val control = stringResource(R.string.control)
    val readAloud = stringResource(R.string.read_aloud)
    val backupRestore = stringResource(R.string.category_backup_restore)
    val debug = stringResource(R.string.title_debug)
    val keysActions = stringResource(R.string.keys_actions)
    val keysActionsLongPress = stringResource(R.string.keys_actions_long_press)
    val renderingOptions = stringResource(R.string.rendering_options)
    val bookmarks = stringResource(R.string.bookmarks_title)
    val dictionaries = stringResource(R.string.dictionaries)

    fun path(vararg parts: String) = listOf(app, *parts)
    fun entry(title: String, target: SettingsSubScreen, vararg parts: String) =
        SettingsSearchEntry(title = title, summary = null, path = path(*parts), target = target)
    fun entry(title: String, summary: String, target: SettingsSubScreen, vararg parts: String) =
        SettingsSearchEntry(title = title, summary = summary, path = path(*parts), target = target)

    return listOf(
        entry(general, SettingsSubScreen.General, general),
        entry(appearance, SettingsSubScreen.Appearance, appearance),
        entry(rendering, SettingsSubScreen.Rendering, rendering),
        entry(control, SettingsSubScreen.Controls, control),
        entry(readAloud, SettingsSubScreen.TTS, readAloud),
        entry(backupRestore, SettingsSubScreen.BackupRestore, backupRestore),
        entry(debug, SettingsSubScreen.Debug, debug),

        entry(stringResource(R.string.fullscreen_mode), SettingsSubScreen.General, general),
        entry(stringResource(R.string.remember_library_filter), stringResource(R.string.remember_library_filter_summary), SettingsSubScreen.General, general),
        entry(stringResource(R.string.reader_fullscreen_allow_cutout_overlap), stringResource(R.string.reader_fullscreen_allow_cutout_overlap_summary), SettingsSubScreen.General, general),
        entry(stringResource(R.string.screen_orientation), SettingsSubScreen.General, general),
        entry(stringResource(R.string.pages_in_landscape), SettingsSubScreen.General, general),
        entry(stringResource(R.string.leave_screen_on_for_up_to), SettingsSubScreen.General, general),
        entry(stringResource(R.string.action_on_startup), SettingsSubScreen.General, general),
        entry(stringResource(R.string.ignore_reading_time_when_finished), stringResource(R.string.ignore_reading_time_when_finished_summary), SettingsSubScreen.General, general),

        entry(stringResource(R.string.interface_theme), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(R.string.theme_color_palette), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(R.string.theme_seed_color), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(R.string.interface_language), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(R.string.night_mode), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(R.string.toolbar_position), SettingsSubScreen.Appearance, appearance),

        entry(stringResource(R.string.generic_font_families), stringResource(R.string.tap_to_customize), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.view_mode), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(R.string.page_flip_animation), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(R.string.show_footnotes_at_bottom_of_page), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.allow_embedded_document_styles), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.allow_embedded_document_fonts), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.allow_hyphenations), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.hanging_punctuation), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.kerning), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.font_hinting), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.text_shaping), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.font_antialiasing), SettingsSubScreen.Rendering, rendering, renderingOptions),
        entry(stringResource(R.string.show_bookmarks), SettingsSubScreen.Rendering, rendering, bookmarks),

        entry(stringResource(R.string.serif_font), SettingsSubScreen.GenericFonts, rendering, stringResource(R.string.generic_font_families)),
        entry(stringResource(R.string.sans_serif_font), SettingsSubScreen.GenericFonts, rendering, stringResource(R.string.generic_font_families)),
        entry(stringResource(R.string.cursive_font), SettingsSubScreen.GenericFonts, rendering, stringResource(R.string.generic_font_families)),
        entry(stringResource(R.string.fantasy_font), SettingsSubScreen.GenericFonts, rendering, stringResource(R.string.generic_font_families)),
        entry(stringResource(R.string.monospace_font), SettingsSubScreen.GenericFonts, rendering, stringResource(R.string.generic_font_families)),

        entry(stringResource(R.string.double_tap_mode), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.long_tap_mode), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.library_item_single_tap_action), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.adjust_screen_brightness_by_sliding_along_the_edge_of_the_screen), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.selection_action), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.dictionary), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.touch_screen_actions_double_tap), SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.DOUBLE), control, stringResource(R.string.touch_screen_actions_double_tap)),
        entry(stringResource(R.string.touch_screen_actions_single_tap), SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.NORMAL), control, stringResource(R.string.touch_screen_actions_single_tap)),
        entry(stringResource(R.string.touch_screen_actions_long_tap), SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.LONG), control, stringResource(R.string.touch_screen_actions_long_tap)),
        entry(stringResource(R.string.show_tap_zones_on_open), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.tap_zones_keep_until_tapped), stringResource(R.string.tap_zones_keep_until_tapped_summary), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.reader_menu_buttons_per_line), stringResource(R.string.reader_menu_buttons_per_line_summary), SettingsSubScreen.Controls, control),
        entry(stringResource(R.string.keys_actions), SettingsSubScreen.KeyActions, control, keysActions),

        entry(stringResource(R.string.enable_program_logging), SettingsSubScreen.Debug, debug),
        entry(stringResource(R.string.pref_clear_cover_cache_title), stringResource(R.string.pref_clear_cover_cache_summary), SettingsSubScreen.Debug, debug),
        entry(stringResource(R.string.debug_rescan_audiobooks), stringResource(R.string.debug_rescan_audiobooks_summary), SettingsSubScreen.Debug, debug),

        entry(stringResource(R.string.sync_dir), stringResource(R.string.sync_dir_summary), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(R.string.backup_frequency), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(R.string.backup_count), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(R.string.export_reading_info), stringResource(R.string.tap_to_export_reading_info), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(R.string.import_reading_info), stringResource(R.string.tap_to_import_reading_info), SettingsSubScreen.BackupRestore, backupRestore),

        entry(stringResource(R.string.options_tts_engine), SettingsSubScreen.TTS, readAloud),
        entry(stringResource(R.string.options_tts_autoset_language), SettingsSubScreen.TTS, readAloud),
        entry(stringResource(R.string.options_tts_language), SettingsSubScreen.TTS, readAloud),
        entry(stringResource(R.string.options_tts_voice), SettingsSubScreen.TTS, readAloud),
        entry(stringResource(R.string.options_tts_use_dictionary), SettingsSubScreen.TTS, readAloud, dictionaries),
        entry(stringResource(R.string.import_dictionary), stringResource(R.string.tap_to_import_dictionary), SettingsSubScreen.TTS, readAloud, dictionaries),

        entry(stringResource(R.string.allow_volume_keys), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.handle_long_key_press), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_menu), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_left), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_right), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_up), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_down), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_search), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_page_up), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_page_down), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_volume_up), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_volume_down), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(R.string.key_camera), SettingsSubScreen.KeyActions, control, keysActions),

        entry(stringResource(R.string.keys_actions_long_press), SettingsSubScreen.KeyActions, control, keysActionsLongPress)
    )
}

@Composable
private fun SearchResultPreference(
    title: String,
    summary: String?,
    path: String,
    onClick: () -> Unit
) {
    val leadingIcon = settingIconFor(title)
    ListItem(
        leadingContent = {
            Icon(imageVector = leadingIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        headlineContent = {
            Text(text = title, color = MaterialTheme.colorScheme.onSurface)
        },
        supportingContent = {
            Column {
                summary?.let {
                    Text(text = it, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = path,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        trailingContent = {
            Icon(imageVector = Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        modifier = Modifier.clickable { onClick() }
    )
}

@Composable
private fun settingIconFor(title: String): ImageVector {
    return when (title) {
        stringResource(R.string.general) -> Icons.Outlined.Settings
        stringResource(R.string.appearance) -> Icons.Outlined.Palette
        stringResource(R.string.rendering) -> Icons.Outlined.AutoFixHigh
        stringResource(R.string.control) -> Icons.Outlined.TouchApp
        stringResource(R.string.read_aloud) -> Icons.Outlined.Headphones
        stringResource(R.string.category_backup_restore) -> Icons.Outlined.Sync
        stringResource(R.string.title_debug) -> Icons.Outlined.BugReport
        stringResource(R.string.fullscreen_mode) -> Icons.Outlined.Fullscreen
        stringResource(R.string.remember_library_filter) -> Icons.Outlined.FilterAlt
        stringResource(R.string.reader_fullscreen_allow_cutout_overlap) -> Icons.Outlined.ScreenRotation
        stringResource(R.string.screen_orientation) -> Icons.Outlined.ScreenRotation
        stringResource(R.string.pages_in_landscape) -> Icons.Outlined.ViewModule
        stringResource(R.string.leave_screen_on_for_up_to) -> Icons.Outlined.Schedule
        stringResource(R.string.action_on_startup) -> Icons.Outlined.PlayArrow
        stringResource(R.string.ignore_reading_time_when_finished) -> Icons.Outlined.Schedule
        stringResource(R.string.interface_theme) -> Icons.Outlined.Palette
        stringResource(R.string.interface_language) -> Icons.Outlined.Language
        stringResource(R.string.night_mode) -> Icons.Outlined.DarkMode
        stringResource(R.string.toolbar_position) -> Icons.Outlined.ViewColumn
        stringResource(R.string.double_tap_mode) -> Icons.Outlined.Gesture
        stringResource(R.string.long_tap_mode) -> Icons.Outlined.Gesture
        stringResource(R.string.library_item_single_tap_action) -> Icons.Outlined.TouchApp
        stringResource(R.string.adjust_screen_brightness_by_sliding_along_the_edge_of_the_screen) -> Icons.Outlined.Tune
        stringResource(R.string.selection_action) -> Icons.Outlined.TextFields
        stringResource(R.string.dictionary) -> Icons.Outlined.Book
        stringResource(R.string.touch_screen_actions_double_tap) -> Icons.Outlined.TouchApp
        stringResource(R.string.touch_screen_actions_single_tap) -> Icons.Outlined.TouchApp
        stringResource(R.string.touch_screen_actions_long_tap) -> Icons.Outlined.TouchApp
        stringResource(R.string.show_tap_zones_on_open) -> Icons.Outlined.TouchApp
        stringResource(R.string.tap_zones_keep_until_tapped) -> Icons.Outlined.LockClock
        stringResource(R.string.reader_menu_buttons_per_line) -> Icons.Outlined.ViewModule
        stringResource(R.string.keys_actions) -> Icons.Outlined.Keyboard
        stringResource(R.string.enable_program_logging) -> Icons.Outlined.BugReport
        stringResource(R.string.pref_clear_cover_cache_title) -> Icons.Outlined.DeleteSweep
        stringResource(R.string.generic_font_families) -> Icons.Outlined.FontDownload
        stringResource(R.string.serif_font) -> Icons.Outlined.FontDownload
        stringResource(R.string.sans_serif_font) -> Icons.Outlined.FontDownload
        stringResource(R.string.cursive_font) -> Icons.Outlined.FontDownload
        stringResource(R.string.fantasy_font) -> Icons.Outlined.FontDownload
        stringResource(R.string.monospace_font) -> Icons.Outlined.FontDownload
        stringResource(R.string.view_mode) -> Icons.Outlined.ViewModule
        stringResource(R.string.page_flip_animation) -> Icons.Outlined.Animation
        stringResource(R.string.show_footnotes_at_bottom_of_page) -> Icons.AutoMirrored.Outlined.MenuBook
        stringResource(R.string.allow_embedded_document_styles) -> Icons.Outlined.AutoFixHigh
        stringResource(R.string.allow_embedded_document_fonts) -> Icons.Outlined.FontDownload
        stringResource(R.string.allow_hyphenations) -> Icons.Outlined.TextFields
        stringResource(R.string.hanging_punctuation) -> Icons.Outlined.FormatQuote
        stringResource(R.string.kerning) -> Icons.Outlined.Tune
        stringResource(R.string.font_hinting) -> Icons.Outlined.Tune
        stringResource(R.string.text_shaping) -> Icons.Outlined.TextFormat
        stringResource(R.string.font_antialiasing) -> Icons.Outlined.Tune
        stringResource(R.string.show_bookmarks) -> Icons.Outlined.BookmarkBorder
        stringResource(R.string.options_tts_engine) -> Icons.Outlined.Headphones
        stringResource(R.string.options_tts_autoset_language) -> Icons.Outlined.Language
        stringResource(R.string.options_tts_language) -> Icons.Outlined.Language
        stringResource(R.string.options_tts_voice) -> Icons.Outlined.Mic
        stringResource(R.string.options_tts_use_dictionary) -> Icons.Outlined.Book
        stringResource(R.string.import_dictionary) -> Icons.Outlined.FolderOpen
        stringResource(R.string.allow_volume_keys) -> Icons.Outlined.Keyboard
        stringResource(R.string.handle_long_key_press) -> Icons.Outlined.TouchApp
        stringResource(R.string.key_menu) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_left) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_right) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_up) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_down) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_search) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_page_up) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_page_down) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_volume_up) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_volume_down) -> Icons.Outlined.Keyboard
        stringResource(R.string.key_camera) -> Icons.Outlined.Keyboard
        stringResource(R.string.sync_dir) -> Icons.Outlined.FolderOpen
        stringResource(R.string.backup_frequency) -> Icons.Outlined.Schedule
        stringResource(R.string.backup_count) -> Icons.AutoMirrored.Outlined.Notes
        stringResource(R.string.export_reading_info) -> Icons.Outlined.Sync
        stringResource(R.string.import_reading_info) -> Icons.Outlined.FolderOpen
        else -> Icons.Outlined.Tune
    }
}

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
            SwitchPreference(
                title = stringResource(R.string.remember_library_filter),
                summary = stringResource(R.string.remember_library_filter_summary),
                checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, false),
                onCheckedChange = {
                    viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, if (it) "1" else "0")
                }
            )
            SwitchPreference(
                title = stringResource(R.string.remember_library_search_query),
                summary = stringResource(R.string.remember_library_search_query_summary),
                checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY, false),
                onCheckedChange = {
                    viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY, if (it) "1" else "0")
                }
            )
            SwitchPreference(
                title = stringResource(R.string.remember_library_last_tab),
                summary = stringResource(R.string.remember_library_last_tab_summary),
                checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB, false),
                onCheckedChange = {
                    viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB, if (it) "1" else "0")
                }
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
            SwitchPreference(
                title = stringResource(R.string.audiobooks_enabled_title),
                summary = stringResource(R.string.audiobooks_enabled_summary),
                checked = properties.getBool(PropNames.App.AUDIOBOOKS_ENABLED, true),
                onCheckedChange = {
                    viewModel.setSetting(
                        PropNames.App.AUDIOBOOKS_ENABLED,
                        if (it) "1" else "0"
                    )
                }
            )
        }
    }
}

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

            val themeColor = properties.getProperty(PropNames.App.THEME_COLOR) ?: SettingsManager.ThemeColor.BOOK.code
            ListPreference(
                title = stringResource(R.string.theme_color_palette),
                currentValue = themeColor,
                entries = SettingsManager.SUPPORTED_THEME_COLORS.associate { it.code to stringResource(it.nameResId) },
                onValueChange = { viewModel.setSetting(PropNames.App.THEME_COLOR, it) }
            )

            ListPreference(
                title = stringResource(R.string.opening_animation),
                currentValue = SettingsManager.OpeningAnimation.fromCode(properties.getProperty(PropNames.App.OPENING_ANIMATION)).code,
                entries = SettingsManager.OpeningAnimation.entries.associate { it.code to stringResource(it.nameResId) },
                onValueChange = { viewModel.setSetting(PropNames.App.OPENING_ANIMATION, it) }
            )

            OverviewPaletteSwatchPreference(
                currentValue = properties.getProperty(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_SWATCH, SettingsManager.OverviewPaletteSwatch.MUTED.code),
                onValueChange = { viewModel.setSetting(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_SWATCH, it) }
            )

            OverviewPaletteBrightnessPreference(
                currentValue = properties.getProperty(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_BRIGHTNESS, SettingsManager.OverviewPaletteBrightness.AUTO.code),
                onValueChange = { viewModel.setSetting(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_BRIGHTNESS, it) }
            )

            if (themeColor == SettingsManager.ThemeColor.CUSTOM.code) {
                ThemeSeedColorPicker(
                    seedHex = properties.getProperty(PropNames.App.CUSTOM_SEED_COLOR) ?: "FF000000",
                    onSeedHexChange = { viewModel.setSetting(PropNames.App.CUSTOM_SEED_COLOR, it) }
                )
            }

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
            ListPreference(
                title = stringResource(R.string.reader_menu_buttons_per_line),
                summary = stringResource(R.string.reader_menu_buttons_per_line_summary),
                currentValue = properties.getProperty(PropNames.App.READER_MENU_BUTTONS_PER_LINE, "4"),
                entries = mapOf(
                    "2" to "2",
                    "3" to "3",
                    "4" to "4",
                    "5" to "5",
                    "6" to "6"
                ),
                onValueChange = { viewModel.setSetting(PropNames.App.READER_MENU_BUTTONS_PER_LINE, it) }
            )
            ClickablePreference(
                title = stringResource(R.string.keys_actions),
                onClick = { onNavigate(SettingsSubScreen.KeyActions) }
            )
        }
    }
}

@Composable
fun DebugSettings(viewModel: SettingsViewModel) {
    val properties by viewModel.properties.collectAsState()

    LazyColumn {
        item {
            ListPreference(
                title = stringResource(R.string.program_logging_level),
                currentValue = properties.getProperty(PropNames.App.LOGGING_LEVEL),
                entries = SettingsManager.LoggingLevel.values().associate { it.code.toString() to stringResource(it.nameResId) },
                onValueChange = { viewModel.setSetting(PropNames.App.LOGGING_LEVEL, it) }
            )
            SwitchPreference(
                title = stringResource(R.string.enable_program_logging),
                summary = stringResource(R.string.enable_program_logging_summary),
                checked = properties.getBool(PropNames.App.LOGGING_FILE_ENABLED, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.LOGGING_FILE_ENABLED, if (it) "1" else "0") }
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
            ClickablePreference(
                title = stringResource(R.string.pref_clear_overview_cache_title),
                summary = stringResource(R.string.pref_clear_overview_cache_summary),
                onClick = {
                    viewModel.clearOverviewCache {
                        // Success handling already shows toast in VM
                    }
                }
            )
            ClickablePreference(
                title = stringResource(R.string.pref_clear_overview_palette_cache_title),
                summary = stringResource(R.string.pref_clear_overview_palette_cache_summary),
                onClick = {
                    viewModel.clearOverviewPaletteCache {
                        // Success handling already shows toast in VM
                    }
                }
            )
            ClickablePreference(
                title = stringResource(R.string.debug_rescan_audiobooks),
                summary = stringResource(R.string.debug_rescan_audiobooks_summary),
                onClick = { viewModel.rescanAudiobooks() }
            )
        }
    }
}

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

@Composable
private fun ThemeSeedColorPicker(
    seedHex: String,
    onSeedHexChange: (String) -> Unit
) {
    var showColorPicker by remember { mutableStateOf(false) }
    val selectedColor = remember(seedHex) { seedHex.toThemeSeedColorInt() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = stringResource(R.string.theme_seed_color),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(ComposeColor(selectedColor), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { showColorPicker = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.theme_seed_color),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            THEME_COLOR_PALETTE.forEach { color ->
                val selected = color == selectedColor
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(ComposeColor(color), CircleShape)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                        .clickable {
                            onSeedHexChange(color.toThemeSeedHex())
                        }
                )
            }
        }
    }

    if (showColorPicker) {
        CustomThemeSeedColorDialog(
            initialColor = selectedColor,
            onDismiss = { showColorPicker = false },
            onColorSelected = {
                onSeedHexChange(it.toThemeSeedHex())
                showColorPicker = false
            }
        )
    }
}

@Composable
private fun CustomThemeSeedColorDialog(
    initialColor: Int,
    onDismiss: () -> Unit,
    onColorSelected: (Int) -> Unit
) {
    var r by remember { mutableIntStateOf((initialColor shr 16) and 0xFF) }
    var g by remember { mutableIntStateOf((initialColor shr 8) and 0xFF) }
    var b by remember { mutableIntStateOf(initialColor and 0xFF) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.theme_seed_color),
                    style = MaterialTheme.typography.titleLarge
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                        .background(ComposeColor(red = r, green = g, blue = b), RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                )

                ColorSlider(label = "R", value = r, onValueChange = { r = it })
                ColorSlider(label = "G", value = g, onValueChange = { g = it })
                ColorSlider(label = "B", value = b, onValueChange = { b = it })

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(android.R.string.cancel),
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(12.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(android.R.string.ok),
                        modifier = Modifier
                            .clickable { onColorSelected(Color.rgb(r, g, b)) }
                            .padding(12.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorSlider(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = label, modifier = Modifier.width(16.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value.toString(),
            modifier = Modifier.width(32.dp),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End
        )
    }
}

private fun String.toThemeSeedColorInt(): Int {
    val normalized = trim().removePrefix("#").uppercase(Locale.US)
    return try {
        val hex = when (normalized.length) {
            6 -> "FF$normalized"
            8 -> normalized
            else -> throw IllegalArgumentException("Invalid seed color")
        }
        android.graphics.Color.parseColor("#$hex")
    } catch (_: Exception) {
        android.graphics.Color.BLACK
    }
}

private fun Int.toThemeSeedHex(): String {
    return String.format(Locale.US, "%08X", this)
}

private val THEME_COLOR_PALETTE = listOf(
    "#000000".toThemeSeedColorInt(),
    "#424242".toThemeSeedColorInt(),
    "#797979".toThemeSeedColorInt(),
    "#A9A9A9".toThemeSeedColorInt(),
    "#D6D6D6".toThemeSeedColorInt(),
    "#FFFFFF".toThemeSeedColorInt(),
    "#941100".toThemeSeedColorInt(),
    "#945200".toThemeSeedColorInt(),
    "#929000".toThemeSeedColorInt(),
    "#008F00".toThemeSeedColorInt(),
    "#009193".toThemeSeedColorInt(),
    "#005493".toThemeSeedColorInt(),
    "#011993".toThemeSeedColorInt(),
    "#531B93".toThemeSeedColorInt(),
    "#942193".toThemeSeedColorInt(),
    "#941751".toThemeSeedColorInt(),
    "#FF2600".toThemeSeedColorInt(),
    "#FF9300".toThemeSeedColorInt(),
    "#FFFB00".toThemeSeedColorInt(),
    "#8EFA00".toThemeSeedColorInt(),
    "#00F900".toThemeSeedColorInt(),
    "#0096FF".toThemeSeedColorInt(),
    "#0433FF".toThemeSeedColorInt(),
    "#9433FF".toThemeSeedColorInt(),
    "#FF40FF".toThemeSeedColorInt(),
    "#FF2F92".toThemeSeedColorInt(),
    "#FFD479".toThemeSeedColorInt(),
    "#FFFC79".toThemeSeedColorInt(),
    "#D4FB79".toThemeSeedColorInt(),
    "#73FCD6".toThemeSeedColorInt(),
    "#76D6FF".toThemeSeedColorInt(),
    "#7A81FF".toThemeSeedColorInt(),
    "#D783FF".toThemeSeedColorInt(),
    "#FF85FF".toThemeSeedColorInt(),
    "#FF8AD8".toThemeSeedColorInt(),
    "#B8BBA7".toThemeSeedColorInt(),
    "#003F53".toThemeSeedColorInt()
)

@Composable
fun TapActionsSettings(viewModel: SettingsViewModel, type: SettingsManager.PressOrTapType) {
    TapActionsEditor(viewModel = viewModel, type = type, modifier = Modifier.fillMaxSize())
}

@Composable
fun TapActionsEditor(
    viewModel: SettingsViewModel,
    type: SettingsManager.PressOrTapType,
    modifier: Modifier = Modifier
) {
    val properties by viewModel.properties.collectAsState()
    val actionOptions = ReaderActionRegistry.AVAILABLE_ACTIONS.associate { it.id to stringResource(it.nameResId) }
    var selectedZone by remember { mutableStateOf(-1) }

    Column(
        modifier = modifier.padding(16.dp),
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
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val leadingIcon = icon ?: settingIconFor(title)
    ListItem(
        leadingContent = {
            Icon(imageVector = leadingIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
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
            Icon(imageVector = Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        modifier = Modifier.clickable(enabled = enabled) { onClick() }
    )
}

@Composable
fun SwitchPreference(
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val leadingIcon = icon ?: settingIconFor(title)
    ListItem(
        leadingContent = {
            Icon(imageVector = leadingIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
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
    summary: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onValueChange: (String) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    val leadingIcon = icon ?: settingIconFor(title)

    ListItem(
        leadingContent = {
            Icon(imageVector = leadingIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        headlineContent = {
            Text(
                text = title,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        },
        supportingContent = {
            Column {
                summary?.let {
                    Text(
                        text = it,
                        color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    )
                }
                Text(
                    text = entries[currentValue] ?: stringResource(R.string.value_not_set),
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                )
            }
        },
        trailingContent = {
            //Icon(imageVector = Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OverviewPaletteSwatchPreference(
    currentValue: String?,
    onValueChange: (String) -> Unit
) {
    val options = SettingsManager.SUPPORTED_OVERVIEW_PALETTE_SWATCHES.toList()
    val current = currentValue ?: SettingsManager.OverviewPaletteSwatch.MUTED.code
    PreferenceCategory(title = stringResource(R.string.overview_palette_swatch))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 0.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { index, option ->
            val isStart = index == 0
            val isEnd = index == options.lastIndex
            val shape = when {
                isStart && isEnd -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                isStart -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                isEnd -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            val selected = current == option.code
            ToggleButton(
                checked = selected,
                onCheckedChange = { if (it) onValueChange(option.code) },
                modifier = Modifier.weight(1f),
                shapes = shape
            ) {
                Text(stringResource(option.nameResId), maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OverviewPaletteBrightnessPreference(
    currentValue: String?,
    onValueChange: (String) -> Unit
) {
    val options = SettingsManager.SUPPORTED_OVERVIEW_PALETTE_BRIGHTNESSES.toList()
    val current = currentValue ?: SettingsManager.OverviewPaletteBrightness.AUTO.code
    PreferenceCategory(title = stringResource(R.string.overview_palette_brightness))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 0.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { index, option ->
            val isStart = index == 0
            val isEnd = index == options.lastIndex
            val shape = when {
                isStart && isEnd -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                isStart -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                isEnd -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            val selected = current == option.code
            ToggleButton(
                checked = selected,
                onCheckedChange = { if (it) onValueChange(option.code) },
                modifier = Modifier.weight(1f),
                shapes = shape
            ) {
                Text(text = stringResource(option.nameResId), maxLines = 1)
            }
        }
    }
}
