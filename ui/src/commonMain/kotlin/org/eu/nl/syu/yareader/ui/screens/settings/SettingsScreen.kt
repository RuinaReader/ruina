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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import org.eu.nl.syu.yareader.ui.icons.Icons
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
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.util.Locale
import org.eu.nl.syu.yareader.ui.platform.wheelToTheSide
import org.eu.nl.syu.yareader.ui.screens.reader.ChoiceButtons
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.extensions.ExtensionSetting
import org.eu.nl.syu.yareader.playback.AudioSkips
import org.eu.nl.syu.yareader.ui.platform.hasMouse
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
import org.eu.nl.syu.yareader.ui.screens.reader.nameResId
import org.eu.nl.syu.yareader.ui.screens.settings.sync.SyncQuestionsScreen
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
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
    object Dictionary : SettingsSubScreen("dictionary")
    object ProgramLog : SettingsSubScreen("log")
    object Rendering : SettingsSubScreen("rendering")
    object AdvancedTypography : SettingsSubScreen("typography.advanced")
    object TTS : SettingsSubScreen("tts")
    object Extensions : SettingsSubScreen("extensions")
    data class ExtensionDetails(val id: String) : SettingsSubScreen(PREFIX + id) {
        companion object {
            const val PREFIX = "extension."
        }
    }

    companion object {
        private val all by lazy {
            listOf(Main, General, Appearance, Home, Icon, Controls, BackupRestore, ExportReadingInfo, DeviceSync, SyncQuestions, ConnectDevice, Debug, GenericFonts, KeyActions, Dictionary, ProgramLog, Rendering, AdvancedTypography, TTS, Extensions) +
                SettingsManager.PressOrTapType.entries.map(::TapActions)
        }

        fun of(key: String): SettingsSubScreen =
            if (key.startsWith(ExtensionDetails.PREFIX)) ExtensionDetails(key.removePrefix(ExtensionDetails.PREFIX))
            else all.firstOrNull { it.key == key } ?: Main
    }
}

data class SettingsSearchEntry(
    val title: String,
    val summary: String?,
    val path: List<String>,
    val target: SettingsSubScreen
)

@Composable
fun SettingsScreen(
    viewModel: SettingsModel,
    parts: SettingsParts,
    showIncognitoStrip: Boolean = false,
    initialScreen: SettingsSubScreen = SettingsSubScreen.Main,
    onBack: () -> Unit
) {
    val start = remember {
        if (initialScreen != SettingsSubScreen.Main && parts.has(initialScreen)) initialScreen else SettingsSubScreen.Main
    }
    // The way that led here, the open screen last
    var way by rememberSaveable { mutableStateOf(listOf(start.key)) }
    val current = SettingsSubScreen.of(way.last())
    var searchQuery by rememberSaveable { mutableStateOf("") }

    fun navigateTo(screen: SettingsSubScreen) {
        way = way + screen.key
    }

    fun goBack() {
        when {
            current is SettingsSubScreen.Main && searchQuery.isNotEmpty() -> searchQuery = ""
            parts.staysOn(current) -> Unit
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
            if (hasMouse) return@AnimatedContent fadeIn(tween(120)) togetherWith fadeOut(tween(120))
            val side = if (targetState.size >= initialState.size) 1 else -1
            slideInHorizontally(tween(220)) { it * side } togetherWith slideOutHorizontally(tween(220)) { -it * side }
        },
        label = "settings"
    ) { shown ->
        places.SaveableStateProvider(shown.joinToString("/")) {
            when (val screen = SettingsSubScreen.of(shown.last())) {
                is SettingsSubScreen.Main -> MainSettings(
                    parts = parts,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    showIncognitoStrip = showIncognitoStrip,
                    onNavigate = ::navigateTo,
                    onBack = ::goBack
                )
                is SettingsSubScreen.General -> GeneralSettings(viewModel, parts, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Appearance -> AppearanceSettings(viewModel, showIncognitoStrip, ::navigateTo, ::goBack)
                is SettingsSubScreen.Home -> HomeSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Icon -> AppIconSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Controls -> ControlsSettings(viewModel, parts, showIncognitoStrip, ::navigateTo, ::goBack)
                is SettingsSubScreen.SyncQuestions -> SyncQuestionsScreen(showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Debug -> DebugSettings(viewModel, parts, showIncognitoStrip, ::navigateTo, ::goBack)
                is SettingsSubScreen.GenericFonts -> GenericFontsSettings(viewModel, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.TapActions -> TapActionsSettings(viewModel, screen.type, showIncognitoStrip, ::goBack)
                is SettingsSubScreen.Rendering -> RenderingSettings(viewModel, showIncognitoStrip, ::navigateTo, ::goBack)
                is SettingsSubScreen.AdvancedTypography -> AdvancedTypographySettings(viewModel, showIncognitoStrip, ::goBack)
                // Without it, its entries aren't there either
                else -> parts.page(screen, showIncognitoStrip, ::navigateTo, ::goBack)?.invoke()
            }
        }
    }

    parts.Dialogs()
}

/** A part of the settings, as it stands in the table of contents. */
private class SettingsPart(val screen: SettingsSubScreen, val icon: ImageVector, val title: StringResource, val summary: StringResource)

private val SETTINGS_PART_GROUPS = listOf(
    listOf(
        SettingsPart(SettingsSubScreen.General, Icons.Outlined.Settings, Res.string.general, if (hasMouse) Res.string.settings_general_summary_computer else Res.string.settings_general_summary),
        SettingsPart(SettingsSubScreen.Appearance, Icons.Outlined.Palette, Res.string.appearance, if (hasMouse) Res.string.settings_appearance_summary_computer else Res.string.settings_appearance_summary),
    ),
    listOf(
        SettingsPart(SettingsSubScreen.Rendering, Icons.AutoMirrored.Outlined.MenuBook, Res.string.rendering, Res.string.settings_rendering_summary),
        SettingsPart(SettingsSubScreen.Controls, Icons.Outlined.TouchApp, Res.string.control, if (hasMouse) Res.string.settings_control_summary_computer else Res.string.settings_control_summary),
        SettingsPart(SettingsSubScreen.TTS, Icons.Outlined.Headphones, Res.string.read_aloud, Res.string.settings_read_aloud_summary),
    ),
    listOf(
        SettingsPart(SettingsSubScreen.DeviceSync, Icons.Outlined.Devices, Res.string.device_sync_title, Res.string.device_sync_summary),
        SettingsPart(SettingsSubScreen.Extensions, Icons.Outlined.Extension, Res.string.extensions_title, Res.string.extensions_summary),
        SettingsPart(SettingsSubScreen.BackupRestore, Icons.Outlined.Sync, Res.string.category_backup_restore, Res.string.settings_backup_summary),
        SettingsPart(SettingsSubScreen.Debug, Icons.Outlined.BugReport, Res.string.title_debug, Res.string.settings_debug_summary),
    )
)

/** The table of contents, and what a search finds in all parts. */
@Composable
private fun MainSettings(
    parts: SettingsParts,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    showIncognitoStrip: Boolean,
    onNavigate: (SettingsSubScreen) -> Unit,
    onBack: () -> Unit
) {
    val searchEntries = rememberSettingsSearchEntries(parts)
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
    ChapterScreen(title = stringResource(Res.string.action_settings), onBack = onBack, showIncognitoStrip = showIncognitoStrip) {
        item(key = "search") {
            SearchField(
                query = searchQuery,
                hint = stringResource(Res.string.settings_search_hint),
                onQueryChange = onSearchQueryChange,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
            )
        }
        if (words.isEmpty()) {
            item(key = "groups") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SETTINGS_PART_GROUPS.forEach { group ->
                        val visible = group.filter { parts.has(it.screen) }
                        if (visible.isNotEmpty()) {
                            SettingsGroup {
                                visible.forEachIndexed { index, part ->
                                    if (index > 0) GroupDivider()
                                    SettingsPartRow(part, onClick = { onNavigate(part.screen) })
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    text = stringResource(Res.string.version_s, parts.version),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            if (found.isEmpty()) {
                item {
                    Text(
                        text = stringResource(Res.string.no_matching_settings),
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
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(part.icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(part.title),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = Literata, fontWeight = FontWeight.SemiBold)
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
private fun rememberSettingsSearchEntries(parts: SettingsParts): List<SettingsSearchEntry> {
    val app = stringResource(Res.string.action_settings)
    val general = stringResource(Res.string.general)
    val appearance = stringResource(Res.string.appearance)
    val home = stringResource(Res.string.home_customize)
    val rendering = stringResource(Res.string.rendering)
    val control = stringResource(Res.string.control)
    val readAloud = stringResource(Res.string.read_aloud)
    val backupRestore = stringResource(Res.string.category_backup_restore)
    val debug = stringResource(Res.string.title_debug)
    val keysActions = stringResource(Res.string.keys_actions)
    val keysActionsLongPress = stringResource(Res.string.keys_actions_long_press)
    val renderingOptions = stringResource(Res.string.advanced_typography)
    val bookmarks = stringResource(Res.string.bookmarks_title)
    val deviceSync = stringResource(Res.string.device_sync_title)
    val dictionaries = stringResource(Res.string.dictionaries)
    val extensions = stringResource(Res.string.extensions_title)
    val canDecryptForSearch = canDecrypt()

    fun path(vararg parts: String) = listOf(app, *parts)
    fun entry(title: String, target: SettingsSubScreen, vararg parts: String) =
        SettingsSearchEntry(title = title, summary = null, path = path(*parts), target = target)
    fun entry(title: String, summary: String, target: SettingsSubScreen, vararg parts: String) =
        SettingsSearchEntry(title = title, summary = summary, path = path(*parts), target = target)

    // What has no meaning in a window
    val ofPhones = listOf(
        Res.string.fullscreen_mode, Res.string.reader_fullscreen_allow_cutout_overlap, Res.string.screen_orientation, Res.string.keep_screen_on_title,
        Res.string.action_on_startup, Res.string.incognito_eye, Res.string.incognito_eye_always,
        Res.string.double_tap_mode, Res.string.long_tap_mode,
        Res.string.adjust_screen_brightness_by_sliding_along_the_edge_of_the_screen,
        Res.string.touch_screen_actions_double_tap, Res.string.touch_screen_actions_single_tap, Res.string.touch_screen_actions_long_tap,
        Res.string.show_tap_zones_on_open, Res.string.tap_zones_keep_until_tapped, Res.string.debug_rescan_audiobooks
    ).map { stringResource(it) }
    val ofComputers = listOf(Res.string.interface_scale, Res.string.system_title_bar).map { stringResource(it) }
    val incognito = stringResource(Res.string.incognito_mode)

    val audiobookEntries = if (parts.rescanAudiobooks != null) {
        listOf(
            entry(stringResource(Res.string.audiobooks_enabled_title), stringResource(Res.string.audiobooks_enabled_summary), SettingsSubScreen.General, general),
            entry(stringResource(Res.string.audio_skip_back), SettingsSubScreen.General, general),
            entry(stringResource(Res.string.audio_skip_forward), SettingsSubScreen.General, general)
        )
    } else {
        emptyList()
    }

    return listOf(
        entry(general, SettingsSubScreen.General, general),
        entry(appearance, SettingsSubScreen.Appearance, appearance),
        entry(rendering, SettingsSubScreen.Rendering, rendering),
        entry(control, SettingsSubScreen.Controls, control),
        entry(readAloud, SettingsSubScreen.TTS, readAloud),
        entry(backupRestore, SettingsSubScreen.BackupRestore, backupRestore),
        entry(extensions, stringResource(Res.string.extensions_summary), SettingsSubScreen.Extensions, extensions),
        entry(debug, SettingsSubScreen.Debug, debug),

        entry(
            if (canDecryptForSearch) stringResource(Res.string.import_auto_decrypt_books) else stringResource(Res.string.import_skip_encrypted),
            if (canDecryptForSearch) stringResource(Res.string.import_auto_decrypt_books_summary) else stringResource(Res.string.import_skip_encrypted_summary),
            SettingsSubScreen.General, general, stringResource(Res.string.settings_section_importing)
        ),
        entry(stringResource(Res.string.fullscreen_mode), SettingsSubScreen.General, general),
        entry(stringResource(Res.string.remember_library_filter), stringResource(Res.string.remember_library_filter_summary), SettingsSubScreen.General, general),
        entry(stringResource(Res.string.remember_library_search_query), SettingsSubScreen.General, general),
        entry(stringResource(Res.string.remember_library_last_tab), SettingsSubScreen.General, general),
    ) + audiobookEntries + listOf(
        entry(stringResource(Res.string.reader_fullscreen_allow_cutout_overlap), stringResource(Res.string.reader_fullscreen_allow_cutout_overlap_summary), SettingsSubScreen.General, general),
        entry(stringResource(Res.string.screen_orientation), SettingsSubScreen.General, general),
        entry(stringResource(Res.string.interface_language), SettingsSubScreen.General, general),
        entry(stringResource(Res.string.keep_screen_on_title), stringResource(Res.string.keep_screen_on_summary), SettingsSubScreen.General, general),
        entry(stringResource(Res.string.action_on_startup), SettingsSubScreen.General, general),
        entry(stringResource(Res.string.ignore_reading_time_when_finished), stringResource(Res.string.ignore_reading_time_when_finished_summary), SettingsSubScreen.General, general),

        entry(stringResource(Res.string.interface_theme), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(Res.string.theme_color_palette), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(Res.string.marbled_paper), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(Res.string.theme_seed_color), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(Res.string.app_icon), stringResource(Res.string.app_icon_summary), SettingsSubScreen.Icon, appearance),
        entry(stringResource(Res.string.opening_animation), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(Res.string.bookmark_width), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(Res.string.interface_scale), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(Res.string.system_title_bar), stringResource(Res.string.system_title_bar_summary), SettingsSubScreen.Appearance, appearance),
        entry(stringResource(Res.string.incognito_eye), SettingsSubScreen.Appearance, appearance, incognito),
        entry(stringResource(Res.string.incognito_eye_always), stringResource(Res.string.incognito_eye_always_summary), SettingsSubScreen.Appearance, appearance, incognito),
        entry(stringResource(Res.string.incognito_gray), stringResource(Res.string.incognito_gray_summary), SettingsSubScreen.Appearance, appearance, incognito),

        entry(stringResource(Res.string.generic_font_families), stringResource(Res.string.generic_font_families_summary), SettingsSubScreen.GenericFonts, rendering),
        entry(stringResource(Res.string.advanced_typography), stringResource(Res.string.advanced_typography_summary), SettingsSubScreen.AdvancedTypography, rendering),
        entry(stringResource(Res.string.view_mode), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(Res.string.page_flip_animation), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(Res.string.pages_in_landscape), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(Res.string.show_footnotes_at_bottom_of_page), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(Res.string.allow_embedded_document_styles), stringResource(Res.string.allow_embedded_document_styles_summary), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(Res.string.allow_embedded_document_fonts), stringResource(Res.string.allow_embedded_document_fonts_summary), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(Res.string.allow_hyphenations), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(Res.string.avoid_single_lines), stringResource(Res.string.avoid_single_lines_summary), SettingsSubScreen.Rendering, rendering),
        entry(stringResource(Res.string.hanging_punctuation), stringResource(Res.string.hanging_punctuation_summary), SettingsSubScreen.AdvancedTypography, rendering, renderingOptions),
        entry(stringResource(Res.string.kerning), stringResource(Res.string.kerning_summary), SettingsSubScreen.AdvancedTypography, rendering, renderingOptions),
        entry(stringResource(Res.string.text_shaping), stringResource(Res.string.text_shaping_summary), SettingsSubScreen.AdvancedTypography, rendering, renderingOptions),
        entry(stringResource(Res.string.minimum_space_width), stringResource(Res.string.minimum_space_width_summary), SettingsSubScreen.AdvancedTypography, rendering, renderingOptions),
        entry(stringResource(Res.string.max_letter_spacing), stringResource(Res.string.max_letter_spacing_summary), SettingsSubScreen.AdvancedTypography, rendering, renderingOptions),
        entry(stringResource(Res.string.font_hinting), stringResource(Res.string.font_hinting_summary), SettingsSubScreen.AdvancedTypography, rendering, renderingOptions),
        entry(stringResource(Res.string.font_gamma), stringResource(Res.string.font_gamma_summary), SettingsSubScreen.AdvancedTypography, rendering, renderingOptions),
        entry(stringResource(Res.string.font_antialiasing), stringResource(Res.string.font_antialiasing_summary), SettingsSubScreen.AdvancedTypography, rendering, renderingOptions),
        entry(stringResource(Res.string.show_bookmarks), SettingsSubScreen.Rendering, rendering, bookmarks),

        entry(stringResource(Res.string.serif_font), SettingsSubScreen.GenericFonts, rendering, stringResource(Res.string.generic_font_families)),
        entry(stringResource(Res.string.sans_serif_font), SettingsSubScreen.GenericFonts, rendering, stringResource(Res.string.generic_font_families)),
        entry(stringResource(Res.string.cursive_font), SettingsSubScreen.GenericFonts, rendering, stringResource(Res.string.generic_font_families)),
        entry(stringResource(Res.string.fantasy_font), SettingsSubScreen.GenericFonts, rendering, stringResource(Res.string.generic_font_families)),
        entry(stringResource(Res.string.monospace_font), SettingsSubScreen.GenericFonts, rendering, stringResource(Res.string.generic_font_families)),

        entry(stringResource(Res.string.home_customize), stringResource(Res.string.home_customize_summary), SettingsSubScreen.Home, appearance),
        entry(stringResource(Res.string.home_passage), stringResource(Res.string.home_passage_summary), SettingsSubScreen.Home, appearance, home),
        entry(stringResource(Res.string.home_sync_status), stringResource(Res.string.home_sync_status_summary), SettingsSubScreen.Home, appearance, home),
        entry(stringResource(Res.string.home_new_books), stringResource(Res.string.home_new_books_summary), SettingsSubScreen.Home, appearance, home),

        entry(stringResource(Res.string.double_tap_mode), SettingsSubScreen.Controls, control),
        entry(stringResource(Res.string.long_tap_mode), SettingsSubScreen.Controls, control),
        entry(stringResource(if (hasMouse) Res.string.library_item_click_action else Res.string.library_item_single_tap_action), SettingsSubScreen.Controls, control),
        entry(stringResource(Res.string.adjust_screen_brightness_by_sliding_along_the_edge_of_the_screen), SettingsSubScreen.Controls, control),
        entry(stringResource(Res.string.dictionary), if (parts.has(SettingsSubScreen.Dictionary)) SettingsSubScreen.Dictionary else SettingsSubScreen.Controls, control),
        entry(stringResource(Res.string.touch_screen_actions_double_tap), SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.DOUBLE), control, stringResource(Res.string.touch_screen_actions_double_tap)),
        entry(stringResource(Res.string.touch_screen_actions_single_tap), SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.NORMAL), control, stringResource(Res.string.touch_screen_actions_single_tap)),
        entry(stringResource(Res.string.touch_screen_actions_long_tap), SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.LONG), control, stringResource(Res.string.touch_screen_actions_long_tap)),
        entry(stringResource(Res.string.show_tap_zones_on_open), SettingsSubScreen.Controls, control),
        entry(stringResource(Res.string.tap_zones_keep_until_tapped), stringResource(Res.string.tap_zones_keep_until_tapped_summary), SettingsSubScreen.Controls, control),
        entry(stringResource(Res.string.keys_actions), SettingsSubScreen.KeyActions, control, keysActions),

        entry(stringResource(Res.string.program_logging_level), SettingsSubScreen.Debug, debug),
        entry(stringResource(if (hasMouse) Res.string.program_log_files else Res.string.enable_program_logging), SettingsSubScreen.Debug, debug),
        entry(stringResource(Res.string.program_log), stringResource(Res.string.program_log_hint), SettingsSubScreen.ProgramLog, debug),
        entry(stringResource(Res.string.pref_clear_cover_cache_title), stringResource(Res.string.pref_clear_cover_cache_summary), SettingsSubScreen.Debug, debug),
        entry(stringResource(Res.string.pref_clear_overview_cache_title), stringResource(Res.string.pref_clear_overview_cache_summary), SettingsSubScreen.Debug, debug),
        entry(stringResource(Res.string.debug_rescan_audiobooks), stringResource(Res.string.debug_rescan_audiobooks_summary), SettingsSubScreen.Debug, debug),

        entry(deviceSync, stringResource(Res.string.device_sync_summary), SettingsSubScreen.DeviceSync, deviceSync),
        entry(stringResource(Res.string.device_sync_name), SettingsSubScreen.DeviceSync, deviceSync),

        entry(stringResource(Res.string.sync_dir), stringResource(Res.string.sync_dir_summary), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(Res.string.deleted_books), stringResource(Res.string.deleted_books_summary), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(Res.string.backup_frequency), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(Res.string.backup_count), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(Res.string.export_reading_info), stringResource(Res.string.tap_to_export_reading_info), SettingsSubScreen.BackupRestore, backupRestore),
        entry(stringResource(Res.string.import_reading_info), stringResource(Res.string.tap_to_import_reading_info), SettingsSubScreen.BackupRestore, backupRestore),

        entry(stringResource(Res.string.options_tts_engine), SettingsSubScreen.TTS, readAloud),
        entry(stringResource(Res.string.options_tts_autoset_language), SettingsSubScreen.TTS, readAloud),
        entry(stringResource(Res.string.options_tts_language), SettingsSubScreen.TTS, readAloud),
        entry(stringResource(Res.string.options_tts_voice), SettingsSubScreen.TTS, readAloud),
        entry(stringResource(Res.string.options_tts_use_dictionary), SettingsSubScreen.TTS, readAloud, dictionaries),
        entry(stringResource(Res.string.import_dictionary), stringResource(Res.string.tap_to_import_dictionary), SettingsSubScreen.TTS, readAloud, dictionaries),

        entry(stringResource(Res.string.allow_volume_keys), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.handle_long_key_press), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_menu), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_left), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_right), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_up), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_down), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_search), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_page_up), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_page_down), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_volume_up), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_volume_down), SettingsSubScreen.KeyActions, control, keysActions),
        entry(stringResource(Res.string.key_camera), SettingsSubScreen.KeyActions, control, keysActions),

        entry(stringResource(Res.string.keys_actions_long_press), SettingsSubScreen.KeyActions, control, keysActionsLongPress)
    ).filter { parts.has(it.target) && it.title !in (if (hasMouse) ofPhones else ofComputers) } + if (parts.has(SettingsSubScreen.Extensions)) findableExtensions(app, extensions) else emptyList()
}

/** What the search finds in the settings of the extensions. */
@Composable
private fun findableExtensions(app: String, path: String): List<SettingsSearchEntry> {
    val installed by AppServices.current.extensions.extensions.collectAsState()
    return installed.orEmpty().flatMap { extension ->
        val name = extension.manifest.name.get()
        val target = SettingsSubScreen.ExtensionDetails(extension.id)
        listOf(SettingsSearchEntry(name, extension.manifest.description?.get(), listOf(app, path, name), target)) +
            extension.manifest.settings.filterIsInstance<ExtensionSetting.Keyed>()
                .map { SettingsSearchEntry(it.title.get(), it.summary?.get(), listOf(app, path, name), target) }
    }
}

/** Whether an extension can. */
@Composable
private fun canDecrypt(): Boolean {
    val extensions = AppServices.current.extensions
    val installed by extensions.extensions.collectAsState()
    return remember(installed) { extensions.decryptableSchemes().isNotEmpty() }
}

@Composable
private fun GeneralSettings(viewModel: SettingsModel, parts: SettingsParts, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(Res.string.general), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            if (!hasMouse) {
                ChapterSection(stringResource(Res.string.settings_section_start))
                SettingsGroup {
                    SegmentedPreference(
                        title = stringResource(Res.string.action_on_startup),
                        currentValue = properties.getProperty(PropNames.App.STARTUP_ACTION) ?: "0",
                        entries = SettingChoices.actionOnStartup.names(),
                        onValueChange = { viewModel.setSetting(PropNames.App.STARTUP_ACTION, it) }
                    )
                    GroupDivider()
                    SegmentedPreference(
                        title = stringResource(Res.string.interface_language),
                        currentValue = properties.getProperty(PropNames.App.LOCALE) ?: SettingsManager.Lang.SYSTEM.name,
                        entries = SettingsManager.SUPPORTED_LANGUAGES.associate { it.name to stringResource(it.nameResId) },
                        onValueChange = { viewModel.setSetting(PropNames.App.LOCALE, it) }
                    )
                }
            } else {
                ChapterSection(stringResource(Res.string.language))
                SettingsGroup {
                    SegmentedPreference(
                        title = stringResource(Res.string.interface_language),
                        currentValue = properties.getProperty(PropNames.App.LOCALE) ?: SettingsManager.Lang.SYSTEM.name,
                        entries = SettingsManager.SUPPORTED_LANGUAGES.associate { it.name to stringResource(it.nameResId) },
                        onValueChange = { viewModel.setSetting(PropNames.App.LOCALE, it) }
                    )
                }
            }

            ChapterSection(stringResource(Res.string.settings_section_library))
            SettingsGroup {
                SwitchPreference(
                    title = stringResource(Res.string.remember_library_filter),
                    checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, false),
                    onCheckedChange = {
                        viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, if (it) "1" else "0")
                    }
                )
                GroupDivider()
                SwitchPreference(
                    title = stringResource(Res.string.remember_library_search_query),
                    checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY, false),
                    onCheckedChange = {
                        viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY, if (it) "1" else "0")
                    }
                )
                GroupDivider()
                SwitchPreference(
                    title = stringResource(Res.string.remember_library_last_tab),
                    checked = properties.getBool(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB, false),
                    onCheckedChange = {
                        viewModel.setSetting(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB, if (it) "1" else "0")
                    }
                )
                if (parts.rescanAudiobooks != null) {
                    GroupDivider()
                    SwitchPreference(
                        title = stringResource(Res.string.audiobooks_enabled_title),
                        summary = stringResource(Res.string.audiobooks_enabled_summary),
                        checked = properties.getBool(PropNames.App.AUDIOBOOKS_ENABLED, true),
                        onCheckedChange = {
                            viewModel.setSetting(
                                PropNames.App.AUDIOBOOKS_ENABLED,
                                if (it) "1" else "0"
                            )
                        }
                    )
                    if (properties.getBool(PropNames.App.AUDIOBOOKS_ENABLED, true)) {
                        val lengths = AudioSkips.CHOICES.associate { "$it" to stringResource(Res.string.audio_seconds, it) }
                        GroupDivider()
                        ListPreference(
                            title = stringResource(Res.string.audio_skip_back),
                            currentValue = properties.getProperty(PropNames.App.AUDIO_SKIP_BACK) ?: "${AudioSkips.BACK}",
                            entries = lengths,
                            onValueChange = { viewModel.setSetting(PropNames.App.AUDIO_SKIP_BACK, it) }
                        )
                        GroupDivider()
                        ListPreference(
                            title = stringResource(Res.string.audio_skip_forward),
                            currentValue = properties.getProperty(PropNames.App.AUDIO_SKIP_FORWARD) ?: "${AudioSkips.FORWARD}",
                            entries = lengths,
                            onValueChange = { viewModel.setSetting(PropNames.App.AUDIO_SKIP_FORWARD, it) }
                        )
                    }
                }
            }

            ChapterSection(stringResource(Res.string.settings_section_importing))
            SettingsGroup {
                // Decrypting is only worth offering when an extension can actually do it; without
                // one, the useful choice is whether such books are added at all
                if (canDecrypt()) {
                    SwitchPreference(
                        title = stringResource(Res.string.import_auto_decrypt_books),
                        summary = stringResource(Res.string.import_auto_decrypt_books_summary),
                        checked = properties.getBool(PropNames.App.AUTO_DECRYPT_BOOKS, false),
                        onCheckedChange = { viewModel.setSetting(PropNames.App.AUTO_DECRYPT_BOOKS, if (it) "1" else "0") }
                    )
                } else {
                    SwitchPreference(
                        title = stringResource(Res.string.import_skip_encrypted),
                        summary = stringResource(Res.string.import_skip_encrypted_summary),
                        checked = properties.getBool(PropNames.App.IMPORT_SKIP_ENCRYPTED, false),
                        onCheckedChange = { viewModel.setSetting(PropNames.App.IMPORT_SKIP_ENCRYPTED, if (it) "1" else "0") }
                    )
                }
            }

            ChapterSection(stringResource(Res.string.settings_section_reading))
            SettingsGroup {
                if (!hasMouse) {
                    SwitchPreference(
                        title = stringResource(Res.string.fullscreen_mode),
                        checked = properties.getBool(PropNames.App.FULLSCREEN, false),
                        onCheckedChange = { viewModel.setSetting(PropNames.App.FULLSCREEN, if (it) "1" else "0") }
                    )
                    if (properties.getBool(PropNames.App.FULLSCREEN, false)) {
                        GroupDivider()
                        SwitchPreference(
                            title = stringResource(Res.string.reader_fullscreen_allow_cutout_overlap),
                            summary = stringResource(Res.string.reader_fullscreen_allow_cutout_overlap_summary),
                            checked = properties.getBool(PropNames.App.READER_FULLSCREEN_CUTOUT_OVERLAP, false),
                            onCheckedChange = {
                                viewModel.setSetting(
                                    PropNames.App.READER_FULLSCREEN_CUTOUT_OVERLAP,
                                    if (it) "1" else "0"
                                )
                            }
                        )
                    }
                    GroupDivider()
                    ListPreference(
                        title = stringResource(Res.string.screen_orientation),
                        currentValue = properties.getProperty(PropNames.App.SCREEN_ORIENTATION),
                        entries = SettingsManager.SUPPORTED_ORIENTATIONS.indices.associate { it.toString() to stringResource(SettingsManager.SUPPORTED_ORIENTATIONS[it].nameResId) },
                        onValueChange = { viewModel.setSetting(PropNames.App.SCREEN_ORIENTATION, it) }
                    )
                    GroupDivider()
                    SegmentedPreference(
                        title = stringResource(Res.string.keep_screen_on_title),
                        summary = stringResource(Res.string.keep_screen_on_summary),
                        currentValue = properties.getProperty(PropNames.App.SCREEN_BACKLIGHT_LOCK) ?: "0",
                        entries = SettingChoices.screenLock.names(),
                        onValueChange = { viewModel.setSetting(PropNames.App.SCREEN_BACKLIGHT_LOCK, it) }
                    )
                    GroupDivider()
                }
                SwitchPreference(
                    title = stringResource(Res.string.ignore_reading_time_when_finished),
                    summary = stringResource(Res.string.ignore_reading_time_when_finished_summary),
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
}

@Composable
private fun AppearanceSettings(
    viewModel: SettingsModel,
    showIncognitoStrip: Boolean,
    onNavigate: (SettingsSubScreen) -> Unit,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(Res.string.appearance), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ThemeSamples(
                current = properties.getProperty(PropNames.App.THEME),
                onSelect = { viewModel.setSetting(PropNames.App.THEME, it.name) },
                modifier = Modifier.padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, top = 14.dp, bottom = 14.dp)
            )
            SettingsGroup {
                val themeColor = properties.getProperty(PropNames.App.THEME_COLOR) ?: SettingsManager.ThemeColor.BOOK.code
                ListPreference(
                    title = stringResource(Res.string.theme_color_palette),
                    currentValue = themeColor,
                    entries = SUPPORTED_THEME_COLORS.associate { it.code to stringResource(it.nameResId) },
                    onValueChange = { viewModel.setSetting(PropNames.App.THEME_COLOR, it) }
                )
                GroupDivider()
                val marble = properties.getProperty(PropNames.App.MARBLE) ?: SettingsManager.MARBLE_APP
                ListPreference(
                    title = stringResource(Res.string.marbled_paper),
                    currentValue = marble,
                    entries = mapOf(SettingsManager.MARBLE_APP to stringResource(Res.string.marbled_paper_app)) +
                        SUPPORTED_THEME_COLORS.associate { it.code to stringResource(it.nameResId) } +
                        mapOf(SettingsManager.MARBLE_NONE to stringResource(Res.string.marbled_paper_none)),
                    onValueChange = { viewModel.setSetting(PropNames.App.MARBLE, it) }
                )
                if (SettingsManager.ThemeColor.CUSTOM.code in listOf(themeColor, marble)) {
                    GroupDivider()
                    ThemeSeedColorPicker(
                        seedHex = properties.getProperty(PropNames.App.CUSTOM_SEED_COLOR) ?: "FF000000",
                        onSeedHexChange = { viewModel.setSetting(PropNames.App.CUSTOM_SEED_COLOR, it) }
                    )
                }
            }

            ChapterSection(stringResource(Res.string.settings_section_more))
            SettingsGroup {
                ClickablePreference(
                    title = stringResource(Res.string.home_customize),
                    summary = stringResource(Res.string.home_customize_summary),
                    onClick = { onNavigate(SettingsSubScreen.Home) }
                )
                GroupDivider()
                ClickablePreference(
                    title = stringResource(Res.string.app_icon),
                    summary = stringResource(AppIcon.of(properties.getProperty(PropNames.App.APP_ICON)).title),
                    isHighlighted = true,
                    onClick = { onNavigate(SettingsSubScreen.Icon) }
                )
                GroupDivider()
                SegmentedPreference(
                    title = stringResource(Res.string.opening_animation),
                    currentValue = SettingsManager.OpeningAnimation.fromCode(properties.getProperty(PropNames.App.OPENING_ANIMATION)).code,
                    entries = SettingsManager.OpeningAnimation.entries.associate { it.code to stringResource(it.nameResId) },
                    onValueChange = { viewModel.setSetting(PropNames.App.OPENING_ANIMATION, it) }
                )
                GroupDivider()
                SegmentedPreference(
                    title = stringResource(Res.string.bookmark_width),
                    currentValue = SettingsManager.BookmarkWidth.fromCode(properties.getProperty(PropNames.App.BOOKMARK_WIDTH)).code,
                    entries = SettingsManager.BookmarkWidth.entries.associate { it.code to stringResource(it.nameResId) },
                    onValueChange = { viewModel.setSetting(PropNames.App.BOOKMARK_WIDTH, it) }
                )
                if (hasMouse) {
                    GroupDivider()
                    ListPreference(
                        title = stringResource(Res.string.interface_scale),
                        currentValue = properties.getProperty(PropNames.App.INTERFACE_SCALE) ?: "100",
                        entries = INTERFACE_SCALES.associate { it.toString() to "$it %" },
                        onValueChange = { viewModel.setSetting(PropNames.App.INTERFACE_SCALE, it) }
                    )
                    GroupDivider()
                    SwitchPreference(
                        title = stringResource(Res.string.system_title_bar),
                        summary = stringResource(Res.string.system_title_bar_summary),
                        checked = properties.getBool(PropNames.App.SYSTEM_TITLE_BAR, false),
                        onCheckedChange = { viewModel.setSetting(PropNames.App.SYSTEM_TITLE_BAR, if (it) "1" else "0") }
                    )
                }
            }

            ChapterSection(stringResource(Res.string.incognito_mode))
            SettingsGroup {
                // The sidebar always has the switch
                if (!hasMouse) {
                    SegmentedPreference(
                        title = stringResource(Res.string.incognito_eye),
                        currentValue = if (properties.getBool(PropNames.App.INCOGNITO_EYE_EVERYWHERE, true)) "1" else "0",
                        entries = mapOf("0" to stringResource(Res.string.incognito_eye_home), "1" to stringResource(Res.string.incognito_eye_everywhere)),
                        onValueChange = { viewModel.setSetting(PropNames.App.INCOGNITO_EYE_EVERYWHERE, it) }
                    )
                    GroupDivider()
                    SwitchPreference(
                        title = stringResource(Res.string.incognito_eye_always),
                        summary = stringResource(Res.string.incognito_eye_always_summary),
                        checked = properties.getBool(PropNames.App.INCOGNITO_EYE_ALWAYS, false),
                        onCheckedChange = { viewModel.setSetting(PropNames.App.INCOGNITO_EYE_ALWAYS, if (it) "1" else "0") }
                    )
                    GroupDivider()
                }
                SwitchPreference(
                    title = stringResource(Res.string.incognito_gray),
                    summary = stringResource(Res.string.incognito_gray_summary),
                    checked = properties.getBool(PropNames.App.INCOGNITO_GRAY, true),
                    onCheckedChange = { viewModel.setSetting(PropNames.App.INCOGNITO_GRAY, if (it) "1" else "0") }
                )
            }
        }
    }
}

private val INTERFACE_SCALES = listOf(75, 90, 100, 110, 125, 150, 175, 200)

@Composable
private fun ControlsSettings(
    viewModel: SettingsModel,
    parts: SettingsParts,
    showIncognitoStrip: Boolean,
    onNavigate: (SettingsSubScreen) -> Unit,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(Res.string.control), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ChapterSection(stringResource(if (hasMouse) Res.string.settings_section_clicks else Res.string.settings_section_taps))
            SettingsGroup {
                if (!hasMouse) {
                    val doubleTapActions = properties.getBool(PropNames.App.DOUBLE_TAP_ACTIONS, false)
                    val doubleTapSelection = properties.getBool(PropNames.App.DOUBLE_TAP_SELECTION, false)
                    val doubleTapMode = when {
                        doubleTapActions -> "2"
                        doubleTapSelection -> "1"
                        else -> "0"
                    }
                    SegmentedPreference(
                        title = stringResource(Res.string.double_tap_mode),
                        currentValue = doubleTapMode,
                        entries = SettingChoices.doubleTap.names(),
                        onValueChange = { value ->
                            val (actions, selection) = when (value) {
                                "2" -> "1" to "0"
                                "1" -> "0" to "1"
                                else -> "0" to "0"
                            }
                            viewModel.setSetting(PropNames.App.DOUBLE_TAP_ACTIONS, actions)
                            viewModel.setSetting(PropNames.App.DOUBLE_TAP_SELECTION, selection)
                        }
                    )
                    GroupDivider()
                    val longTapActions = properties.getBool(PropNames.App.LONG_TAP_ACTIONS, false)
                    val longTapSelection = properties.getBool(PropNames.App.LONG_TAP_SELECTION, false)
                    val longTapMode = when {
                        longTapActions -> "2"
                        longTapSelection -> "1"
                        else -> "0"
                    }
                    SegmentedPreference(
                        title = stringResource(Res.string.long_tap_mode),
                        currentValue = longTapMode,
                        entries = SettingChoices.longTap.names(),
                        onValueChange = { value ->
                            val (actions, selection) = when (value) {
                                "2" -> "1" to "0"
                                "1" -> "0" to "1"
                                else -> "0" to "0"
                            }
                            viewModel.setSetting(PropNames.App.LONG_TAP_ACTIONS, actions)
                            viewModel.setSetting(PropNames.App.LONG_TAP_SELECTION, selection)
                        }
                    )
                    GroupDivider()
                }
                SegmentedPreference(
                    title = stringResource(if (hasMouse) Res.string.library_item_click_action else Res.string.library_item_single_tap_action),
                    currentValue = properties.getProperty(PropNames.App.LIBRARY_ITEM_TAP_ACTION, "1"),
                    entries = SettingChoices.libraryItemTap.names(),
                    onValueChange = { viewModel.setSetting(PropNames.App.LIBRARY_ITEM_TAP_ACTION, it) }
                )
                if (!hasMouse) {
                    GroupDivider()
                    SegmentedPreference(
                        title = stringResource(Res.string.adjust_screen_brightness_by_sliding_along_the_edge_of_the_screen),
                        currentValue = properties.getProperty(PropNames.App.FLICK_BACKLIGHT_CONTROL) ?: "0",
                        entries = SettingChoices.brightnessControl.names(),
                        onValueChange = { viewModel.setSetting(PropNames.App.FLICK_BACKLIGHT_CONTROL, it) }
                    )
                }
            }

            if (!hasMouse) {
                ChapterSection(stringResource(Res.string.settings_section_selection))
                SettingsGroup {
                    ListPreference(
                        title = stringResource(Res.string.dictionary),
                        currentValue = properties.getProperty(PropNames.App.DICTIONARY),
                        entries = parts.dictionaries,
                        onValueChange = { viewModel.setSetting(PropNames.App.DICTIONARY, it) }
                    )
                }
            }
            if (parts.has(SettingsSubScreen.Dictionary)) {
                ChapterSection(stringResource(Res.string.settings_section_selection))
                SettingsGroup {
                    ClickablePreference(
                        title = stringResource(Res.string.dictionary),
                        summary = stringResource(Res.string.dictionary_hint),
                        onClick = { onNavigate(SettingsSubScreen.Dictionary) }
                    )
                }
            }
            // With a mouse there is only left, right and the menu
            if (!hasMouse) {
                ChapterSection(stringResource(Res.string.settings_section_zones))
                SettingsGroup {
                    if (properties.getBool(PropNames.App.DOUBLE_TAP_ACTIONS, false)) {
                        ClickablePreference(
                            title = stringResource(Res.string.touch_screen_actions_double_tap),
                            onClick = { onNavigate(SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.DOUBLE)) }
                        )
                        GroupDivider()
                    }
                    ClickablePreference(
                        title = stringResource(Res.string.touch_screen_actions_single_tap),
                        onClick = { onNavigate(SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.NORMAL)) }
                    )
                    if (properties.getBool(PropNames.App.LONG_TAP_ACTIONS, false)) {
                        GroupDivider()
                        ClickablePreference(
                            title = stringResource(Res.string.touch_screen_actions_long_tap),
                            onClick = { onNavigate(SettingsSubScreen.TapActions(SettingsManager.PressOrTapType.LONG)) }
                        )
                    }
                    GroupDivider()
                    SwitchPreference(
                        title = stringResource(Res.string.show_tap_zones_on_open),
                        checked = properties.getBool(PropNames.App.SHOW_TAP_ZONES_ON_OPEN, false),
                        onCheckedChange = { viewModel.setSetting(PropNames.App.SHOW_TAP_ZONES_ON_OPEN, if (it) "1" else "0") }
                    )
                    GroupDivider()
                    SwitchPreference(
                        title = stringResource(Res.string.tap_zones_keep_until_tapped),
                        summary = stringResource(Res.string.tap_zones_keep_until_tapped_summary),
                        checked = properties.getBool(PropNames.App.TAP_ZONES_KEEP_UNTIL_TAPPED, false),
                        onCheckedChange = { viewModel.setSetting(PropNames.App.TAP_ZONES_KEEP_UNTIL_TAPPED, if (it) "1" else "0") }
                    )
                }
            }
            if (parts.has(SettingsSubScreen.KeyActions)) {
                ChapterSection(stringResource(Res.string.settings_section_menu))
                SettingsGroup {
                    ClickablePreference(
                        title = stringResource(Res.string.keys_actions),
                        onClick = { onNavigate(SettingsSubScreen.KeyActions) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DebugSettings(viewModel: SettingsModel, parts: SettingsParts, showIncognitoStrip: Boolean, onNavigate: (SettingsSubScreen) -> Unit, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(Res.string.title_debug), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ChapterSection(stringResource(Res.string.settings_section_logs))
            SettingsGroup {
                ListPreference(
                    title = stringResource(Res.string.program_logging_level),
                    currentValue = properties.getProperty(PropNames.App.LOGGING_LEVEL),
                    entries = SettingsManager.LoggingLevel.values().associate { it.code.toString() to stringResource(it.nameResId) },
                    onValueChange = { viewModel.setSetting(PropNames.App.LOGGING_LEVEL, it) }
                )
                GroupDivider()
                SwitchPreference(
                    title = stringResource(if (hasMouse) Res.string.program_log_files else Res.string.enable_program_logging),
                    summary = stringResource(if (hasMouse) Res.string.program_log_files_summary else Res.string.enable_program_logging_summary),
                    checked = properties.getBool(PropNames.App.LOGGING_FILE_ENABLED, false),
                    onCheckedChange = { viewModel.setSetting(PropNames.App.LOGGING_FILE_ENABLED, if (it) "1" else "0") }
                )
                if (parts.has(SettingsSubScreen.ProgramLog)) {
                    GroupDivider()
                    ClickablePreference(
                        title = stringResource(Res.string.program_log),
                        summary = stringResource(Res.string.program_log_hint),
                        onClick = { onNavigate(SettingsSubScreen.ProgramLog) }
                    )
                }
            }
            ChapterSection(stringResource(Res.string.settings_section_caches))
            SettingsGroup {
                ClickablePreference(
                    title = stringResource(Res.string.pref_clear_cover_cache_title),
                    summary = stringResource(Res.string.pref_clear_cover_cache_summary),
                    onClick = viewModel::clearCoverCache
                )
                GroupDivider()
                ClickablePreference(
                    title = stringResource(Res.string.pref_clear_overview_cache_title),
                    summary = stringResource(Res.string.pref_clear_overview_cache_summary),
                    onClick = viewModel::clearOverviewCache
                )
                parts.rescanAudiobooks?.let { rescan ->
                    GroupDivider()
                    ClickablePreference(
                        title = stringResource(Res.string.debug_rescan_audiobooks),
                        summary = stringResource(Res.string.debug_rescan_audiobooks_summary),
                        onClick = rescan
                    )
                }
            }
        }
    }
}

@Composable
private fun GenericFontsSettings(viewModel: SettingsModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val properties by viewModel.properties.collectAsState()
    val fontFamilies by viewModel.fontFamilies.collectAsState()
    val monoFontFamilies by viewModel.monospaceFontFamilies.collectAsState()
    val fonts = fontFamilies.associate { it to it }
    val monoFonts = monoFontFamilies.associate { it to it }

    ChapterScreen(stringResource(Res.string.generic_font_families), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            SettingsGroup(modifier = Modifier.padding(top = 8.dp)) {
                ListPreference(
                    title = stringResource(Res.string.serif_font),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_SERIF_FONT_FACE),
                    entries = fonts,
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_SERIF_FONT_FACE, it) }
                )
                GroupDivider()
                ListPreference(
                    title = stringResource(Res.string.sans_serif_font),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_SANS_SERIF_FONT_FACE),
                    entries = fonts,
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_SANS_SERIF_FONT_FACE, it) }
                )
                GroupDivider()
                ListPreference(
                    title = stringResource(Res.string.cursive_font),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_CURSIVE_FONT_FACE),
                    entries = fonts,
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_CURSIVE_FONT_FACE, it) }
                )
                GroupDivider()
                ListPreference(
                    title = stringResource(Res.string.fantasy_font),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_FANTASY_FONT_FACE),
                    entries = fonts,
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_FANTASY_FONT_FACE, it) }
                )
                GroupDivider()
                ListPreference(
                    title = stringResource(Res.string.monospace_font),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_GENERIC_MONOSPACE_FONT_FACE),
                    entries = monoFonts,
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_GENERIC_MONOSPACE_FONT_FACE, it) }
                )
            }
        }
    }
}

@Composable
private fun RenderingSettings(
    viewModel: SettingsModel,
    showIncognitoStrip: Boolean,
    onNavigate: (SettingsSubScreen) -> Unit,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(Res.string.rendering), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            TypographyPreview(properties)

            ChapterSection(title = stringResource(Res.string.settings_section_layout))
            SettingsGroup {
                SegmentedPreference(
                    title = stringResource(Res.string.view_mode),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_PAGE_VIEW_MODE) ?: "1",
                    entries = SettingChoices.viewMode.names(),
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_PAGE_VIEW_MODE, it) }
                )
                if (properties.getInt(PropNames.Engine.PROP_PAGE_VIEW_MODE, 1) == 1) {
                    GroupDivider()
                    ListPreference(
                        title = stringResource(Res.string.page_flip_animation),
                        currentValue = properties.getProperty(PropNames.App.PAGE_ANIM_TYPE),
                        entries = SettingChoices.pageAnimation.names(),
                        onValueChange = { viewModel.setSetting(PropNames.App.PAGE_ANIM_TYPE, it) }
                    )
                }
                GroupDivider()
                SegmentedPreference(
                    title = stringResource(Res.string.pages_in_landscape),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_LANDSCAPE_PAGES) ?: "2",
                    entries = mapOf("1" to "1", "2" to "2"),
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_LANDSCAPE_PAGES, it) }
                )
                GroupDivider()
                SwitchPreference(
                    title = stringResource(Res.string.show_footnotes_at_bottom_of_page),
                    checked = properties.getBool(PropNames.Engine.PROP_FOOTNOTES, true),
                    onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_FOOTNOTES, if (it) "1" else "0") }
                )
            }

            ChapterSection(title = stringResource(Res.string.settings_section_publisher))
            SettingsGroup {
                SwitchPreference(
                    title = stringResource(Res.string.allow_embedded_document_styles),
                    summary = stringResource(Res.string.allow_embedded_document_styles_summary),
                    checked = properties.getInt(PropNames.App.PROP_DOC_EMBEDDED_STYLES_DEF, -1) != 0,
                    onCheckedChange = {
                        viewModel.setSetting(PropNames.App.PROP_DOC_EMBEDDED_STYLES_DEF, if (it) "1" else "0")
                    }
                )
                GroupDivider()
                SwitchPreference(
                    title = stringResource(Res.string.allow_embedded_document_fonts),
                    summary = stringResource(Res.string.allow_embedded_document_fonts_summary),
                    checked = properties.getInt(PropNames.App.PROP_DOC_EMBEDDED_FONTS_DEF, -1) != 0,
                    onCheckedChange = {
                        viewModel.setSetting(PropNames.App.PROP_DOC_EMBEDDED_FONTS_DEF, if (it) "1" else "0")
                    }
                )
            }

            ChapterSection(title = stringResource(Res.string.settings_section_text))
            SettingsGroup {
                SwitchPreference(
                    title = stringResource(Res.string.allow_hyphenations),
                    checked = properties.getBool(PropNames.Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, true),
                    onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, if (it) "1" else "0") }
                )
                GroupDivider()
                SwitchPreference(
                    title = stringResource(Res.string.avoid_single_lines),
                    summary = stringResource(Res.string.avoid_single_lines_summary),
                    checked = properties.getBool(PropNames.Engine.PROP_AVOID_SINGLE_LINES, true),
                    onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_AVOID_SINGLE_LINES, if (it) "1" else "0") }
                )
                GroupDivider()
                SegmentedPreference(
                    title = stringResource(Res.string.show_bookmarks),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS) ?: "1",
                    entries = SettingChoices.bookmarkHighlight.names(),
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS, it) }
                )
            }

            ChapterSection(title = stringResource(Res.string.settings_section_more))
            SettingsGroup {
                ClickablePreference(
                    title = stringResource(Res.string.advanced_typography),
                    summary = stringResource(Res.string.advanced_typography_summary),
                    onClick = { onNavigate(SettingsSubScreen.AdvancedTypography) }
                )
                GroupDivider()
                ClickablePreference(
                    title = stringResource(Res.string.generic_font_families),
                    summary = stringResource(Res.string.generic_font_families_summary),
                    onClick = { onNavigate(SettingsSubScreen.GenericFonts) }
                )
            }
        }
    }
}

@Composable
private fun AdvancedTypographySettings(
    viewModel: SettingsModel,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()

    ChapterScreen(stringResource(Res.string.advanced_typography), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            TypographyPreview(properties)

            ChapterSection(title = stringResource(Res.string.settings_section_spacing_edges))
            SettingsGroup {
                SwitchPreference(
                    title = stringResource(Res.string.kerning),
                    summary = stringResource(Res.string.kerning_summary),
                    checked = properties.getBool(PropNames.Engine.PROP_FONT_KERNING_ENABLED, true),
                    onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_KERNING_ENABLED, if (it) "1" else "0") }
                )
                GroupDivider()
                SwitchPreference(
                    title = stringResource(Res.string.hanging_punctuation),
                    summary = stringResource(Res.string.hanging_punctuation_summary),
                    checked = properties.getBool(PropNames.Engine.PROP_FLOATING_PUNCTUATION, true),
                    onCheckedChange = { viewModel.setSetting(PropNames.Engine.PROP_FLOATING_PUNCTUATION, if (it) "1" else "0") }
                )
                GroupDivider()
                SegmentedPreference(
                    title = stringResource(Res.string.text_shaping),
                    summary = stringResource(Res.string.text_shaping_summary),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_FONT_SHAPING) ?: "2",
                    entries = SettingChoices.textShaping.names(),
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_SHAPING, it) }
                )
                GroupDivider()
                SliderPreference(
                    title = stringResource(Res.string.minimum_space_width),
                    summary = stringResource(Res.string.minimum_space_width_summary),
                    value = properties.getInt(PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT, 75).toFloat(),
                    valueRange = 25f..100f,
                    step = 5f,
                    formatValue = { "${it.roundToInt()} %" },
                    onValueCommit = {
                        viewModel.setSetting(PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT, it.roundToInt().toString())
                    }
                )
                GroupDivider()
                SliderPreference(
                    title = stringResource(Res.string.max_letter_spacing),
                    summary = stringResource(Res.string.max_letter_spacing_summary),
                    value = properties.getInt(PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT, 3).toFloat(),
                    valueRange = 0f..10f,
                    step = 1f,
                    formatValue = { "${it.roundToInt()} %" },
                    onValueCommit = {
                        viewModel.setSetting(PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT, it.roundToInt().toString())
                    }
                )
            }

            ChapterSection(title = stringResource(Res.string.settings_section_drawing))
            SettingsGroup {
                ListPreference(
                    title = stringResource(Res.string.font_hinting),
                    summary = stringResource(Res.string.font_hinting_summary),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_FONT_HINTING) ?: "0",
                    entries = SettingChoices.fontHinting.names(),
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_HINTING, it) }
                )
                GroupDivider()
                SliderPreference(
                    title = stringResource(Res.string.font_gamma),
                    summary = stringResource(Res.string.font_gamma_summary),
                    value = properties.getFloat(PropNames.Engine.PROP_FONT_GAMMA, 1.0f),
                    valueRange = 0.5f..2.0f,
                    step = 0.1f,
                    formatValue = { String.format(Locale.US, "%.2f", it) },
                    onValueCommit = {
                        viewModel.setSetting(PropNames.Engine.PROP_FONT_GAMMA, String.format(Locale.US, "%.2f", it))
                    }
                )
                GroupDivider()
                SegmentedPreference(
                    title = stringResource(Res.string.font_antialiasing),
                    summary = stringResource(Res.string.font_antialiasing_summary),
                    currentValue = properties.getProperty(PropNames.Engine.PROP_FONT_ANTIALIASING) ?: "2",
                    entries = mapOf(
                        "0" to stringResource(Res.string.disabled),
                        "2" to stringResource(Res.string.antialiasing_gray),
                        "4" to "LCD RGB",
                        "5" to "LCD BGR"
                    ),
                    onValueChange = { viewModel.setSetting(PropNames.Engine.PROP_FONT_ANTIALIASING, it) }
                )
            }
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
            text = stringResource(Res.string.theme_seed_color),
            style = MaterialTheme.typography.titleMedium
        )
        val scroll = rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .wheelToTheSide(scroll)
                .horizontalScroll(scroll),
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
                    contentDescription = stringResource(Res.string.theme_seed_color),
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
                    text = stringResource(Res.string.theme_seed_color),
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
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                    Button(onClick = { onColorSelected((0xFF shl 24) or (r shl 16) or (g shl 8) or b) }, shape = MaterialTheme.shapes.small) {
                        Text(stringResource(Res.string.ok))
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
        hex.toLong(16).toInt()
    } catch (_: Exception) {
        0xFF000000.toInt()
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
    viewModel: SettingsModel,
    type: SettingsManager.PressOrTapType,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit
) {
    val title = when (type) {
        SettingsManager.PressOrTapType.NORMAL -> Res.string.tap_zones_single
        SettingsManager.PressOrTapType.LONG -> Res.string.tap_zones_long
        SettingsManager.PressOrTapType.DOUBLE -> Res.string.tap_zones_double
    }
    ChapterScreen(stringResource(title), onBack, subtitle = stringResource(Res.string.tap_zones_hint), showIncognitoStrip = showIncognitoStrip) {
        if (type == SettingsManager.PressOrTapType.NORMAL) item {
            TapPresets(viewModel, Modifier.padding(horizontal = CHAPTER_MARGIN).padding(top = 12.dp))
        }
        item {
            TapActionsEditor(viewModel = viewModel, type = type, modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp))
        }
    }
}
