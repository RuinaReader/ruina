/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.runtime.Composable
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.desktop.library.DesktopBackupFiles
import org.eu.nl.syu.yareader.desktop.platform.ProgramLog
import org.eu.nl.syu.yareader.engine.EngineFontFamily
import org.eu.nl.syu.yareader.engine.ReaderEngine
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsModel
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsParts
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsSubScreen
import org.eu.nl.syu.yareader.ui.screens.settings.backup.BackupPage
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ImportSummary
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ReadingInfoExportScreen
import org.eu.nl.syu.yareader.ui.screens.settings.backup.staysOn
import org.eu.nl.syu.yareader.ui.screens.settings.sync.ConnectDeviceScreen
import org.eu.nl.syu.yareader.ui.screens.settings.sync.DeviceSyncSettings
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.BackupTransfer
import org.eu.nl.syu.yareader.viewmodel.MainViewModel
import org.jetbrains.compose.resources.StringResource

/** The settings as the window shows them. A change is there at once: there are no buttons that apply it. */
class DesktopSettings(
    private val program: DesktopProgram, private val engine: ReaderEngine, private val main: MainViewModel,
    /** @return false if it can't be used */
    private val useFolder: suspend (String) -> Boolean
) : SettingsModel {
    override val properties: StateFlow<SRProperties> = main.settings

    private val fonts = MutableStateFlow(emptyList<String>())
    override val fontFamilies = fonts.asStateFlow()
    private val evenFonts = MutableStateFlow(emptyList<String>())
    override val monospaceFontFamilies = evenFonts.asStateFlow()

    init {
        BackgroundThread.postBackground {
            fonts.value = engine.getFontFaceList().toList()
            evenFonts.value = engine.getFontFaceListFiltered(EngineFontFamily.MONOSPACE, "").toList()
        }
    }

    override fun setSetting(name: String, value: String) {
        main.updateSetting(name, value)
        if (name in ProgramLog.SETTINGS) BackgroundThread.postBackground { program.logBook.apply(program.settings) }
        if (value != "1") FORGOTTEN[name]?.let { program.settings.change(it to null) }
    }

    private val scope = CoroutineScope(Dispatchers.Main)

    val backups = BackupTransfer(
        scope, program.backup, program.library,
        DesktopBackupFiles({ program.libraryFolder }, program.folders.documents(), program.services::showMessage),
        onRestored = {
            main.getSettingsManager().reloadSettings(true)
            program.services.libraryImports.tryEmit(Unit)
        }
    )

    override fun chooseFolder(address: String) {
        scope.launch { if (useFolder(address)) program.imports.searchLibrary() else program.services.showMessage(textOf(Res.string.folder_not_usable)) }
    }

    override fun nameOfFolder(address: String): String = File(address).name

    override fun onBooksArrived() {
        program.imports.searchLibrary()
    }

    override fun clearCoverCache() = program.library.withLibrary { library ->
        library.clearAllBookCovers { isDone ->
            TaskQueues.main.post {
                if (isDone) {
                    BookCovers.clearMemory()
                    BookLooks.clear()
                }
                tell(isDone, Res.string.cover_cache_cleared, Res.string.cover_cache_clear_failed)
            }
        }
    }

    override fun clearOverviewCache() = program.library.withLibrary { library ->
        library.clearOverviewCache { isDone ->
            TaskQueues.main.post {
                if (isDone) BookOverviewCache.clearMemoryCache()
                tell(isDone, Res.string.overview_cache_cleared, Res.string.overview_cache_clear_failed)
            }
        }
    }

    val log get() = program.logBook

    fun tryDictionary(word: String) {
        Dictionary.lookUp(program, properties.value, word)
    }

    private fun tell(isDone: Boolean, done: StringResource, failed: StringResource) = program.services.showMessage(textOf(if (isDone) done else failed))

    /** What Linux doesn't have yet has no entry. */
    class Parts(private val model: () -> DesktopSettings) : SettingsParts {
        override val version: String = System.getProperty("ruina.version").orEmpty()
        override val rescanAudiobooks = null

        override fun page(screen: SettingsSubScreen, showIncognitoStrip: Boolean, onNavigate: (SettingsSubScreen) -> Unit, onBack: () -> Unit): (@Composable () -> Unit)? = when (screen) {
            is SettingsSubScreen.DeviceSync -> ({
                DeviceSyncSettings(model(), showIncognitoStrip, { onNavigate(SettingsSubScreen.SyncQuestions) }, { onNavigate(SettingsSubScreen.ConnectDevice) }, onBack)
            })
            is SettingsSubScreen.ConnectDevice -> ({ ConnectDeviceScreen(showIncognitoStrip, onBack) })
            is SettingsSubScreen.BackupRestore -> ({
                BackupPage(model(), model().backups, showIncognitoStrip, { onNavigate(SettingsSubScreen.ExportReadingInfo) }, onBack)
            })
            is SettingsSubScreen.ExportReadingInfo -> ({ ReadingInfoExportScreen(model().backups, showIncognitoStrip, onBack) })
            is SettingsSubScreen.Dictionary -> ({ DictionarySettings(model(), model()::tryDictionary, showIncognitoStrip, onBack) })
            is SettingsSubScreen.ProgramLog -> ({ LogPage(model().log, version, showIncognitoStrip, onBack) })
            else -> null
        }

        override fun staysOn(screen: SettingsSubScreen): Boolean = model().backups.staysOn(screen)

        @Composable
        override fun Dialogs() = ImportSummary(model().backups)
    }

    private companion object {
        /** What is no longer remembered, by the setting that was turned off. */
        val FORGOTTEN = with(SettingsPrefs) {
            mapOf(
                PREF_KEY_LIBRARY_REMEMBER_FILTER to PREF_KEY_LIBRARY_FILTERS,
                PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY to PREF_KEY_LIBRARY_SEARCH_QUERY,
                PREF_KEY_LIBRARY_REMEMBER_LAST_TAB to PREF_KEY_LIBRARY_LAST_TAB
            )
        }
    }
}
