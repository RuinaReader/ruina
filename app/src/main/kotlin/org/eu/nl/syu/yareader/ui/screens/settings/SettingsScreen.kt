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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TouchApp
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
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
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
import org.eu.nl.syu.yareader.R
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
import org.eu.nl.syu.yareader.ui.screens.reader.ProgressState
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderProgressOverlay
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
import kotlin.math.roundToInt

/** @property key says which one it is, for when the app has to be restored. */
sealed class SettingsSubScreen(val key: String) {
    object Main : SettingsSubScreen("main")
    object General : SettingsSubScreen("general")
    object Appearance : SettingsSubScreen("appearance")
    object Home : SettingsSubScreen("home")
    object Icon : SettingsSubScreen("icon")
    object Controls : SettingsSubScreen("controls")
    object BackupRestore : SettingsSubScreen("backup")
    object ExportReadingInfo : SettingsSubScreen("export")
    object DeviceSync : SettingsSubScreen("devices")
    object SyncQuestions : SettingsSubScreen("devices.questions")
    object ConnectDevice : SettingsSubScreen("devices.connect")
    object Debug : SettingsSubScreen("debug")
    object GenericFonts : SettingsSubScreen("fonts")
    data class TapActions(val type: SettingsManager.PressOrTapType) : SettingsSubScreen("taps.${type.name}")
    object KeyActions : SettingsSubScreen("keys")
    object Rendering : SettingsSubScreen("rendering")
    object TTS : SettingsSubScreen("tts")
    object Extensions : SettingsSubScreen("extensions")
    data class ExtensionDetails(val id: String) : SettingsSubScreen(PREFIX + id) {
        companion object {
            const val PREFIX = "extension."
        }
    }

    companion object {
        private val all by lazy {
            listOf(Main, General, Appearance, Home, Icon, Controls, BackupRestore, ExportReadingInfo, DeviceSync, SyncQuestions, ConnectDevice, Debug, GenericFonts, KeyActions, Rendering, TTS, Extensions) +
                SettingsManager.PressOrTapType.entries.map(::TapActions)
        }

        fun of(key: String): SettingsSubScreen =
            if (key.startsWith(ExtensionDetails.PREFIX)) ExtensionDetails(key.removePrefix(ExtensionDetails.PREFIX))
            else all.firstOrNull { it.key == key } ?: Main
    }
}

private data class SettingsSearchEntry(
    val title: String,
    val summary: String?,
    val path: List<String>,
    val target: SettingsSubScreen
)

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    showIncognitoStrip: Boolean = false,
    onBack: () -> Unit
) {
    // The way that led here, the open screen last
    var way by rememberSaveable { mutableStateOf(listOf(SettingsSubScreen.Main.key)) }
    val current = SettingsSubScreen.of(way.last())
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val importInfoDialogMessage by viewModel.importInfoDialogMessage.collectAsState()
    val importPreview by viewModel.importPreview.collectAsState()
    val exportState by viewModel.readingInfoExportState.collectAsState()
    val audioRescanInProgress by viewModel.audioRescanInProgress.collectAsState()
    val isReviewing = importPreview.loading || importPreview.committing || importPreview.conflicts.isNotEmpty() || importPreview.errorMessage != null

    fun navigateTo(screen: SettingsSubScreen) {
        way = way + screen.key
    }

    fun goBack() {
        when {
            current is SettingsSubScreen.Main && searchQuery.isNotEmpty() -> searchQuery = ""
            current is SettingsSubScreen.BackupRestore && isReviewing -> viewModel.cancelReadingInfoImport()
            current is SettingsSubScreen.ExportReadingInfo && exportState.inProgress -> Unit
            way.size > 1 -> way = way.dropLast(1)
            else -> onBack()
        }
    }

    BackHandler(enabled = way.size > 1 || searchQuery.isNotEmpty(), onBack = ::goBack)

    // Where a list was left, for the way back
    val places = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = way,
        transitionSpec = {
            val side = if (targetState.size >= initialState.size) 1 else -1
            slideInHorizontally(tween(220)) { it * side } togetherWith slideOutHorizontally(tween(220)) { -it * side }
        },
        label = "settings"
    ) { shown ->
        places.SaveableStateProvider(shown.joinToString("/")) {
            when (val screen = SettingsSubScreen.of(shown.last())) {
                is SettingsSubScreen.Main -> MainSettings(
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    showIncognitoStrip = showIncognitoStrip,
                    onNavigate = ::navigateTo,
                    onBack = ::goBack
                )
                is SettingsSubScreen.General -> GeneralSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Appearance -> AppearanceSettings(viewModel, showIncognitoStrip, ::navigateTo, ::goBack)
                is SettingsSubScreen.Home -> HomeSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Icon -> AppIconSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Controls -> ControlsSettings(viewModel, showIncognitoStrip, ::navigateTo, ::goBack)
                is SettingsSubScreen.BackupRestore -> if (isReviewing) {
                    ReadingInfoImportReviewScreen(viewModel, showIncognitoStrip, ::goBack)
                } else {
                    BackupRestoreSettings(viewModel, showIncognitoStrip, { navigateTo(SettingsSubScreen.ExportReadingInfo) }, ::goBack)
                }
                is SettingsSubScreen.ExportReadingInfo -> ReadingInfoExportScreen(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.DeviceSync -> DeviceSyncSettings(viewModel, showIncognitoStrip, { navigateTo(SettingsSubScreen.SyncQuestions) }, { navigateTo(SettingsSubScreen.ConnectDevice) }, ::goBack)
                is SettingsSubScreen.SyncQuestions -> SyncQuestionsScreen(showIncognitoStrip, ::goBack)
                is SettingsSubScreen.ConnectDevice -> ConnectDeviceScreen(showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Debug -> DebugSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.GenericFonts -> GenericFontsSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.TapActions -> TapActionsSettings(viewModel, screen.type, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.KeyActions -> KeyActionsSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Rendering -> RenderingSettings(viewModel, showIncognitoStrip, ::navigateTo, ::goBack)
                is SettingsSubScreen.TTS -> TTSSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Extensions -> ExtensionsScreen(showIncognitoStrip, { navigateTo(SettingsSubScreen.ExtensionDetails(it)) }, ::goBack)
                is SettingsSubScreen.ExtensionDetails -> ExtensionDetailsScreen(screen.id, showIncognitoStrip, ::goBack)
            }
        }
    }

    importInfoDialogMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissImportInfoDialog() },
            title = { Text(stringResource(R.string.import_summary_dialog_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissImportInfoDialog() }) { Text(stringResource(R.string.close)) }
            }
        )
    }

    if (audioRescanInProgress) {
        // It doesn't say how far it is
        val state = ProgressState(taskName = stringResource(R.string.debug_rescan_audiobooks), progress = 0, isIndeterminate = true)
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
        ) {
            ReaderProgressOverlay(state = state, showBanner = true)
        }
    }
}

/** A part of the settings, as it stands in the table of contents. */
private class SettingsPart(val screen: SettingsSubScreen, val icon: ImageVector, val title: Int, val summary: Int)

private val SETTINGS_PARTS = listOf(
    SettingsPart(SettingsSubScreen.General, Icons.Outlined.Settings, R.string.general, R.string.settings_general_summary),
    SettingsPart(SettingsSubScreen.Appearance, Icons.Outlined.Palette, R.string.appearance, R.string.settings_appearance_summary),
    SettingsPart(SettingsSubScreen.Rendering, Icons.Outlined.AutoFixHigh, R.string.rendering, R.string.settings_rendering_summary),
    SettingsPart(SettingsSubScreen.Controls, Icons.Outlined.TouchApp, R.string.control, R.string.settings_control_summary),
    SettingsPart(SettingsSubScreen.TTS, Icons.Outlined.Headphones, R.string.read_aloud, R.string.settings_read_aloud_summary),
    SettingsPart(SettingsSubScreen.DeviceSync, Icons.Outlined.Devices, R.string.device_sync_title, R.string.device_sync_summary),
    SettingsPart(SettingsSubScreen.Extensions, Icons.Outlined.Extension, R.string.extensions_title, R.string.extensions_summary),
    SettingsPart(SettingsSubScreen.BackupRestore, Icons.Outlined.Sync, R.string.category_backup_restore, R.string.settings_backup_summary),
    SettingsPart(SettingsSubScreen.Debug, Icons.Outlined.BugReport, R.string.title_debug, R.string.settings_debug_summary)
)

/** The table of contents, and what a search finds in all parts. */
@Composable
private fun MainSettings(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    showIncognitoStrip: Boolean,
    onNavigate: (SettingsSubScreen) -> Unit,
    onBack: () -> Unit
) {
    val searchEntries = rememberSettingsSearchEntries()
    val words = remember(searchQuery) { searchQuery.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() } }
    val found = remember(searchEntries, words) {
        if (words.isEmpty()) {
            emptyList()
        } else {
            searchEntries.filter { entry ->
                val text = (listOfNotNull(entry.title, entry.summary) + entry.path.drop(1)).joinToString(" ").lowercase()
                words.all { it in text }
            }
        }
    }
    ChapterScreen(title = stringResource(R.string.action_settings), onBack = onBack, showIncognitoStrip = showIncognitoStrip) {
        item(key = "search") {
            SearchField(
                query = searchQuery,
                hint = stringResource(R.string.settings_search_hint),
                onQueryChange = onSearchQueryChange,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 12.dp)
            )
        }
        if (words.isEmpty()) {
            itemsIndexed(SETTINGS_PARTS) { index, part ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = CHAPTER_MARGIN), color = MaterialTheme.colorScheme.outlineVariant)
                SettingsPartRow(part, onClick = { onNavigate(part.screen) })
            }
            item {
                Text(
                    text = stringResource(R.string.version_s, BuildConfig.VERSION_NAME),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 24.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            if (found.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_matching_settings),
                        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 20.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(found) { entry -> FoundSetting(entry, onClick = { onNavigate(entry.target) }) }
        }
    }
}

@Composable
private fun SettingsPartRow(part: SettingsPart, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = CHAPTER_MARGIN, vertical = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(part.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(part.title),
                style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp)
            )
            Text(
                text = stringResource(part.summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FoundSetting(entry: SettingsSearchEntry, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(text = entry.title, style = MaterialTheme.typography.titleMedium)
        entry.summary?.let {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val place = entry.path.drop(1).filter { it != entry.title }
        if (place.isNotEmpty()) {
            Text(text = place.joinToString(" › "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun rememberSettingsSearchEntries(): List<SettingsSearchEntry> {
    val app = stringResource(R.string.action_settings)
    val general = stringResource(R.string.general)
    val appearance = stringResource(R.string.appearance)
    val home = stringResource(R.string.home_customize)
    val rendering = stringResource(R.string.rendering)
    val control = stringResource(R.string.control)
    val readAloud = stringResource(R.string.read_aloud)
    val backupRestore = stringResource(R.string.category_backup_restore)
    val debug = stringResource(R.string.title_debug)
    val keysActions = stringResource(R.string.keys_actions)
    val keysActionsLongPress = stringResource(R.string.keys_actions_long_press)
    val renderingOptions = stringResource(R.string.rendering_options)
    val bookmarks = stringResource(R.string.bookmarks_title)
    val deviceSync = stringResource(R.string.device_sync_title)
    val dictionaries = stringResource(R.string.dictionaries)
    val extensions = stringResource(R.string.extensions_title)
    val installedExtensions by ExtensionManager.get(LocalContext.current).extensions.collectAsState()
    val searchContext = LocalContext.current
    val canDecryptForSearch = remember(installedExtensions) {
        ExtensionManager.get(searchContext).decryptableSchemes().isNotEmpty()
    }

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
        entry(extensions, stringResource(R.string.extensions_summary), SettingsSubScreen.Extensions, extensions),
        entry(debug, SettingsSubScreen.Debug, debug),

        entry(
            if (canDecryptForSearch) stringResource(R.string.import_auto_decrypt_books) else stringResource(R.string.import_skip_encrypted),
            if (canDecryptForSearch) stringResource(R.string.import_auto_decrypt_books_summary) else stringResource(R.string.import_skip_encrypted_summary),
            SettingsSubScreen.General, general, stringResource(R.string.settings_section_importing)
        ),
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
        entry(stringResource(R.string.app_icon), stringResource(R.string.app_icon_summary), SettingsSubScreen.Icon, appearance),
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

        entry(stringResource(R.string.home_customize), stringResource(R.string.home_customize_summary), SettingsSubScreen.Home, appearance),
        entry(stringResource(R.string.home_passage), stringResource(R.string.home_passage_summary), SettingsSubScreen.Home, appearance, home),
        entry(stringResource(R.string.home_sync_status), stringResource(R.string.home_sync_status_summary), SettingsSubScreen.Home, appearance, home),
        entry(stringResource(R.string.home_new_books), stringResource(R.string.home_new_books_summary), SettingsSubScreen.Home, appearance, home),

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
        entry(stringResource(R.string.keys_actions), SettingsSubScreen.KeyActions, control, keysActions),

        entry(stringResource(R.string.enable_program_logging), SettingsSubScreen.Debug, debug),
        entry(stringResource(R.string.pref_clear_cover_cache_title), stringResource(R.string.pref_clear_cover_cache_summary), SettingsSubScreen.Debug, debug),
        entry(stringResource(R.string.debug_rescan_audiobooks), stringResource(R.string.debug_rescan_audiobooks_summary), SettingsSubScreen.Debug, debug),

        entry(deviceSync, stringResource(R.string.device_sync_summary), SettingsSubScreen.DeviceSync, deviceSync),
        entry(stringResource(R.string.device_sync_name), SettingsSubScreen.DeviceSync, deviceSync),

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
    ) + installedExtensions.orEmpty().flatMap { extension ->
        val name = extension.manifest.name.get()
        val target = SettingsSubScreen.ExtensionDetails(extension.id)
        listOf(SettingsSearchEntry(name, extension.manifest.description?.get(), path(extensions, name), target)) +
            extension.manifest.settings.filterIsInstance<ExtensionSetting.Keyed>()
                .map { SettingsSearchEntry(it.title.get(), it.summary?.get(), path(extensions, name), target) }
    }
}

@Composable
private fun GeneralSettings(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(R.string.general), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ChapterSection(stringResource(R.string.settings_section_library))
            SwitchPreference(
                title = stringResource(R.string.remember_library_filter),
                checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, false),
                onCheckedChange = {
                    viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, if (it) "1" else "0")
                }
            )
            SwitchPreference(
                title = stringResource(R.string.remember_library_search_query),
                checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY, false),
                onCheckedChange = {
                    viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY, if (it) "1" else "0")
                }
            )
            SwitchPreference(
                title = stringResource(R.string.remember_library_last_tab),
                checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB, false),
                onCheckedChange = {
                    viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB, if (it) "1" else "0")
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
            ChapterSection(stringResource(R.string.settings_section_importing))
            // Decrypting is only worth offering when an extension can actually do it; without
            // one, the useful choice is whether such books are added at all
            val importContext = LocalContext.current
            val extensionsForImport by ExtensionManager.get(importContext).extensions.collectAsState()
            val canDecryptOnImport = remember(extensionsForImport) {
                ExtensionManager.get(importContext).decryptableSchemes().isNotEmpty()
            }
            if (canDecryptOnImport) {
                SwitchPreference(
                    title = stringResource(R.string.import_auto_decrypt_books),
                    summary = stringResource(R.string.import_auto_decrypt_books_summary),
                    checked = properties.getBool(PropNames.App.AUTO_DECRYPT_BOOKS, false),
                    onCheckedChange = { viewModel.setSetting(PropNames.App.AUTO_DECRYPT_BOOKS, if (it) "1" else "0") }
                )
            } else {
                SwitchPreference(
                    title = stringResource(R.string.import_skip_encrypted),
                    summary = stringResource(R.string.import_skip_encrypted_summary),
                    checked = properties.getBool(PropNames.App.IMPORT_SKIP_ENCRYPTED, false),
                    onCheckedChange = { viewModel.setSetting(PropNames.App.IMPORT_SKIP_ENCRYPTED, if (it) "1" else "0") }
                )
            }
            ChapterSection(stringResource(R.string.settings_section_reading))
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
            ChapterSection(stringResource(R.string.settings_section_start))
            ListPreference(
                title = stringResource(R.string.action_on_startup),
                currentValue = properties.getProperty(PropNames.App.STARTUP_ACTION),
                entries = stringArrayResource(R.array.action_on_startup_titles).zip(stringArrayResource(R.array.action_on_startup_values)).associate { it.second to it.first },
                onValueChange = { viewModel.setSetting(PropNames.App.STARTUP_ACTION, it) }
            )
        }
    }
}

@Composable
private fun AppearanceSettings(
    viewModel: SettingsViewModel,
    showIncognitoStrip: Boolean,
    onNavigate: (SettingsSubScreen) -> Unit,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(R.string.appearance), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ThemeSamples(
                current = properties.getProperty(PropNames.App.THEME),
                onSelect = { viewModel.setSetting(PropNames.App.THEME, it.name) },
                modifier = Modifier.padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, top = 14.dp, bottom = 18.dp)
            )
            val themeColor = properties.getProperty(PropNames.App.THEME_COLOR) ?: SettingsManager.ThemeColor.BOOK.code
            ListPreference(
                title = stringResource(R.string.theme_color_palette),
                currentValue = themeColor,
                entries = SettingsManager.SUPPORTED_THEME_COLORS.associate { it.code to stringResource(it.nameResId) },
                onValueChange = { viewModel.setSetting(PropNames.App.THEME_COLOR, it) }
            )

            val marble = properties.getProperty(PropNames.App.MARBLE) ?: SettingsManager.MARBLE_APP
            ListPreference(
                title = stringResource(R.string.marbled_paper),
                currentValue = marble,
                entries = mapOf(SettingsManager.MARBLE_APP to stringResource(R.string.marbled_paper_app)) +
                    SettingsManager.SUPPORTED_THEME_COLORS.associate { it.code to stringResource(it.nameResId) } +
                    mapOf(SettingsManager.MARBLE_NONE to stringResource(R.string.marbled_paper_none)),
                onValueChange = { viewModel.setSetting(PropNames.App.MARBLE, it) }
            )

            if (SettingsManager.ThemeColor.CUSTOM.code in listOf(themeColor, marble)) {
                ThemeSeedColorPicker(
                    seedHex = properties.getProperty(PropNames.App.CUSTOM_SEED_COLOR) ?: "FF000000",
                    onSeedHexChange = { viewModel.setSetting(PropNames.App.CUSTOM_SEED_COLOR, it) }
                )
            }

            ClickablePreference(
                title = stringResource(R.string.home_customize),
                summary = stringResource(R.string.home_customize_summary),
                onClick = { onNavigate(SettingsSubScreen.Home) }
            )

            ClickablePreference(
                title = stringResource(R.string.app_icon),
                summary = stringResource(AppIcon.of(properties.getProperty(PropNames.App.APP_ICON)).title),
                isHighlighted = true,
                onClick = { onNavigate(SettingsSubScreen.Icon) }
            )

            ListPreference(
                title = stringResource(R.string.opening_animation),
                currentValue = SettingsManager.OpeningAnimation.fromCode(properties.getProperty(PropNames.App.OPENING_ANIMATION)).code,
                entries = SettingsManager.OpeningAnimation.entries.associate { it.code to stringResource(it.nameResId) },
                onValueChange = { viewModel.setSetting(PropNames.App.OPENING_ANIMATION, it) }
            )

            Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.bookmark_width), style = MaterialTheme.typography.titleMedium)
                val widths = SettingsManager.BookmarkWidth.entries
                ChoiceButtons(
                    widths.map { stringResource(it.nameResId) },
                    selected = SettingsManager.BookmarkWidth.fromCode(properties.getProperty(PropNames.App.BOOKMARK_WIDTH)).ordinal,
                    onSelect = { viewModel.setSetting(PropNames.App.BOOKMARK_WIDTH, widths[it].code) }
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

            ChapterSection(stringResource(R.string.incognito_mode))
            Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.incognito_eye), style = MaterialTheme.typography.titleMedium)
                ChoiceButtons(
                    listOf(stringResource(R.string.incognito_eye_home), stringResource(R.string.incognito_eye_everywhere)),
                    selected = if (properties.getBool(PropNames.App.INCOGNITO_EYE_EVERYWHERE, true)) 1 else 0,
                    onSelect = { viewModel.setSetting(PropNames.App.INCOGNITO_EYE_EVERYWHERE, it.toString()) }
                )
            }
            SwitchPreference(
                title = stringResource(R.string.incognito_eye_always),
                summary = stringResource(R.string.incognito_eye_always_summary),
                checked = properties.getBool(PropNames.App.INCOGNITO_EYE_ALWAYS, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.INCOGNITO_EYE_ALWAYS, if (it) "1" else "0") }
            )
            SwitchPreference(
                title = stringResource(R.string.incognito_gray),
                summary = stringResource(R.string.incognito_gray_summary),
                checked = properties.getBool(PropNames.App.INCOGNITO_GRAY, true),
                onCheckedChange = { viewModel.setSetting(PropNames.App.INCOGNITO_GRAY, if (it) "1" else "0") }
            )
        }
    }
}

@Composable
private fun ControlsSettings(
    viewModel: SettingsViewModel,
    showIncognitoStrip: Boolean,
    onNavigate: (SettingsSubScreen) -> Unit,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(R.string.control), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ChapterSection(stringResource(R.string.settings_section_taps))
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

            ChapterSection(stringResource(R.string.settings_section_selection))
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
            ChapterSection(stringResource(R.string.settings_section_zones))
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
            ChapterSection(stringResource(R.string.settings_section_menu))
            ClickablePreference(
                title = stringResource(R.string.keys_actions),
                onClick = { onNavigate(SettingsSubScreen.KeyActions) }
            )
        }
    }
}

@Composable
private fun DebugSettings(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(R.string.title_debug), onBack, showIncognitoStrip = showIncognitoStrip) {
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
                title = stringResource(R.string.debug_rescan_audiobooks),
                summary = stringResource(R.string.debug_rescan_audiobooks_summary),
                onClick = { viewModel.rescanAudiobooks() }
            )
        }
    }
}

@Composable
private fun GenericFontsSettings(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()
    val fontFamilies by viewModel.fontFamilies.collectAsState()
    val monoFontFamilies by viewModel.monospaceFontFamilies.collectAsState()
    val fonts = fontFamilies.associate { it to it }
    val monoFonts = monoFontFamilies.associate { it to it }

    ChapterScreen(stringResource(R.string.generic_font_families), onBack, showIncognitoStrip = showIncognitoStrip) {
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
private fun RenderingSettings(
    viewModel: SettingsViewModel,
    showIncognitoStrip: Boolean,
    onNavigate: (SettingsSubScreen) -> Unit,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(R.string.rendering), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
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

            ChapterSection(title = stringResource(R.string.rendering_options))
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
                    "2" to stringResource(R.string.antialiasing_gray),
                    "4" to "LCD RGB",
                    "5" to "LCD BGR"
                ),
                onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_ANTIALIASING, it) }
            )

            ChapterSection(title = stringResource(R.string.bookmarks_title))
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
            .padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.theme_seed_color),
            style = MaterialTheme.typography.titleMedium
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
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
                        .size(40.dp)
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
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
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

                Row(modifier = Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
                    Button(onClick = { onColorSelected(Color.rgb(r, g, b)) }, shape = MaterialTheme.shapes.small) {
                        Text(stringResource(android.R.string.ok))
                    }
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
private fun TapActionsSettings(
    viewModel: SettingsViewModel,
    type: SettingsManager.PressOrTapType,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit
) {
    val title = when (type) {
        SettingsManager.PressOrTapType.NORMAL -> R.string.tap_zones_single
        SettingsManager.PressOrTapType.LONG -> R.string.tap_zones_long
        SettingsManager.PressOrTapType.DOUBLE -> R.string.tap_zones_double
    }
    ChapterScreen(stringResource(title), onBack, subtitle = stringResource(R.string.tap_zones_hint), showIncognitoStrip = showIncognitoStrip) {
        item {
            TapActionsEditor(viewModel = viewModel, type = type, modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp))
        }
    }
}

/** A page of a book, divided into the parts that can be tapped. */
@Composable
fun TapActionsEditor(
    viewModel: SettingsViewModel,
    type: SettingsManager.PressOrTapType,
    modifier: Modifier = Modifier
) {
    val properties by viewModel.properties.collectAsState()
    val actions = ReaderActionRegistry.AVAILABLE_ACTIONS.associate { it.id to stringResource(it.nameResId) }
    var selectedZone by rememberSaveable { mutableIntStateOf(-1) }

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val line = MaterialTheme.colorScheme.outlineVariant
        Surface(
            modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(.78f),
            shape = MaterialTheme.shapes.extraSmall,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 3.dp
        ) {
            Column(
                modifier = Modifier.drawBehind {
                    val dashes = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
                    for (i in 1..2) {
                        val x = size.width * i / 3
                        val y = size.height * i / 3
                        drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx(), pathEffect = dashes)
                        drawLine(line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dashes)
                    }
                }
            ) {
                for (row in 0..2) {
                    Row(modifier = Modifier.weight(1f)) {
                        for (column in 0..2) {
                            val zone = row * 3 + column
                            val action = properties.getProperty(getTapZonePropName(zone, type)) ?: NO_ACTION
                            TapZone(
                                name = stringResource(getTapZoneNameResId(zone)),
                                action = actions[action] ?: action,
                                isUsed = action != NO_ACTION,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onClick = { selectedZone = zone }
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectedZone in 0..8) {
        val property = getTapZonePropName(selectedZone, type)
        ChoiceDialog(
            title = stringResource(getTapZoneNameResId(selectedZone)).substringAfter(": ").replaceFirstChar { it.uppercase() },
            entries = actions,
            current = properties.getProperty(property) ?: NO_ACTION,
            onChoose = {
                viewModel.setSetting(property, it)
                selectedZone = -1
            },
            onDismiss = { selectedZone = -1 }
        )
    }
}

private const val NO_ACTION = "NONE"

@Composable
private fun TapZone(name: String, action: String, isUsed: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp)
            .semantics(mergeDescendants = true) { contentDescription = name },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = action,
            style = TextStyle(fontFamily = Literata, fontSize = 15.sp, lineHeight = 19.sp, textAlign = TextAlign.Center),
            color = if (isUsed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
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

    ChapterScreen(stringResource(R.string.keys_actions), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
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

        item { ChapterSection(title = stringResource(R.string.keys_actions)) }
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
            item { ChapterSection(title = stringResource(R.string.keys_actions_long_press)) }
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
private fun TTSSettings(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()
    val engines by viewModel.ttsEngines.collectAsState()
    val languages by viewModel.ttsLanguages.collectAsState()
    val voices by viewModel.ttsVoices.collectAsState()

    val importDictLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importTTSDictionary(it) }
    }

    ChapterScreen(stringResource(R.string.read_aloud), onBack, showIncognitoStrip = showIncognitoStrip) {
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
            ChapterSection(title = stringResource(R.string.dictionaries))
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
