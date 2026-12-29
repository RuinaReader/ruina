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

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow
import org.eu.nl.syu.yareader.settings.SRProperties

/** What the pages of the settings read and change. */
interface SettingsModel {
    val properties: StateFlow<SRProperties>
    val fontFamilies: StateFlow<List<String>>
    val monospaceFontFamilies: StateFlow<List<String>>

    fun setSetting(name: String, value: String)

    /** @param address as the picker for folders gives it. Tells the user by itself how it went. */
    fun chooseFolder(address: String)

    /** What the user calls the folder: its address says more than anybody wants to know. */
    fun nameOfFolder(address: String): String

    /** There is something new in the folder that the user wants to have in the library. */
    fun onBooksArrived()

    /** Tell the user by themselves how it went. */
    fun clearCoverCache()
    fun clearOverviewCache()
}

/** The settings that not every program has. */
interface SettingsParts {
    val version: String

    /** @return null if there is no such page here. Nothing leads to it then. */
    fun page(screen: SettingsSubScreen, showIncognitoStrip: Boolean, onNavigate: (SettingsSubScreen) -> Unit, onBack: () -> Unit): (@Composable () -> Unit)?

    /** @return true if the way back ended something on that page, or can't be gone now */
    fun staysOn(screen: SettingsSubScreen): Boolean = false

    /** Null where there are no audiobooks. */
    val rescanAudiobooks: (() -> Unit)?

    /** By their codes. */
    val dictionaries: Map<String, String> get() = emptyMap()

    /** What the search finds in the settings of the extensions. */
    @Composable
    fun findableExtensions(path: String): List<SettingsSearchEntry> = emptyList()

    /** What can be in front of all pages. */
    @Composable
    fun Dialogs() = Unit
}

/** Whether the page is there. Some are the same everywhere. */
internal fun SettingsParts.has(screen: SettingsSubScreen): Boolean = when (screen) {
    is SettingsSubScreen.BackupRestore, is SettingsSubScreen.ExportReadingInfo, is SettingsSubScreen.DeviceSync, is SettingsSubScreen.ConnectDevice,
    is SettingsSubScreen.Dictionary, is SettingsSubScreen.ProgramLog, is SettingsSubScreen.KeyActions, is SettingsSubScreen.TTS, is SettingsSubScreen.Extensions, is SettingsSubScreen.ExtensionDetails -> page(screen, false, {}, {}) != null
    else -> true
}
