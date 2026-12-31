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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.desktop.library.DesktopBackupFiles
import org.eu.nl.syu.yareader.desktop.platform.ProgramLog
import org.eu.nl.syu.yareader.desktop.sound.DesktopSpeech
import org.eu.nl.syu.yareader.desktop.sound.SPEECH_RATE_RANGE
import org.eu.nl.syu.yareader.desktop.sound.SpeechService
import org.eu.nl.syu.yareader.engine.EngineFontFamily
import org.eu.nl.syu.yareader.engine.ReaderEngine
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.ui.screens.settings.ReadAloudSettings
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsModel
import org.eu.nl.syu.yareader.ui.screens.settings.extensions.ExtensionDetailsScreen
import org.eu.nl.syu.yareader.ui.screens.settings.extensions.ExtensionsScreen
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
import org.jetbrains.compose.resources.stringResource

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
        if (name == PropNames.App.SYNC_BOOKS) org.eu.nl.syu.yareader.sync.DeviceSync.current.direct.onBookModeChanged()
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

    private fun rescanAudiobooks() {
        scope.launch {
            program.audio.library.scan(isThorough = true)
            program.services.showMessage(textOf(Res.string.done))
        }
    }

    private fun tell(isDone: Boolean, done: StringResource, failed: StringResource) = program.services.showMessage(textOf(if (isDone) done else failed))

    @Composable
    private fun ReadAloudPart(showIncognitoStrip: Boolean, onBack: () -> Unit) {
        val settings by properties.collectAsState()
        val service = settings.getProperty(PropNames.App.TTS_SERVICE) ?: SpeechService.AUTOMATIC.name
        val language = settings.getProperty(PropNames.App.TTS_FORCE_LANGUAGE).orEmpty()
        var problem by remember { mutableStateOf<String?>(null) }
        val languages = remember { mutableStateMapOf<String, String>() }
        val voices by produceState(emptyMap<String, String>(), service, language) {
            val speech = program.speech
            speech.configure(null)
            problem = speech.engine.prepare()?.let(DesktopSpeech::textOf)
            val spoken = speech.engine.voices().map { it.language }.distinct()
            languages.clear()
            languages += spoken.associateWith { Locale.forLanguageTag(it).getDisplayName(SettingsManager.activeLang.locale).ifEmpty { it } }
            value = speech.engine.voices(language.ifEmpty { null }).associate { it.id to if (language.isEmpty()) "${it.name} (${it.language})" else it.name }
        }
        val scope = rememberCoroutineScope()
        ReadAloudSettings(
            properties = settings,
            engine = service,
            engines = mapOf(
                SpeechService.AUTOMATIC.name to stringResource(Res.string.speech_service_automatic),
                SpeechService.SYSTEM.name to stringResource(Res.string.speech_service_system),
                SpeechService.OWN.name to stringResource(Res.string.speech_service_own)
            ),
            languages = languages.toList().sortedBy { it.second }.toMap(),
            voices = voices,
            onEngine = { setSetting(PropNames.App.TTS_SERVICE, it) },
            onLanguage = {
                setSetting(PropNames.App.TTS_FORCE_LANGUAGE, it)
                setSetting(PropNames.App.TTS_VOICE, "")
            },
            onVoice = { setSetting(PropNames.App.TTS_VOICE, it) },
            onSetting = ::setSetting,
            onImport = {
                scope.launch {
                    val file = DesktopPickers.current.pick(DesktopPickers.Choice.PRONUNCIATIONS).firstOrNull() ?: return@launch
                    val isDone = withContext(Dispatchers.IO) { program.speech.importDictionary(File(file)) }
                    tell(isDone, Res.string.the_file_was_imported_successfully, Res.string.failed_to_import_file_)
                }
            },
            showIncognitoStrip = showIncognitoStrip,
            onBack = onBack,
            problem = problem,
            speeds = SPEECH_RATE_RANGE
        )
    }

    /** What Linux doesn't have yet has no entry. */
    class Parts(private val model: () -> DesktopSettings) : SettingsParts {
        override val version: String = System.getProperty("ruina.version").orEmpty()
        override val rescanAudiobooks = { model().rescanAudiobooks() }

        override fun page(screen: SettingsSubScreen, showIncognitoStrip: Boolean, onNavigate: (SettingsSubScreen) -> Unit, onBack: () -> Unit): (@Composable () -> Unit)? = when (screen) {
            is SettingsSubScreen.DeviceSync -> ({
                DeviceSyncSettings(model(), showIncognitoStrip, { onNavigate(SettingsSubScreen.SyncQuestions) }, { onNavigate(SettingsSubScreen.ConnectDevice) }, onBack)
            })
            is SettingsSubScreen.TTS -> ({ model().ReadAloudPart(showIncognitoStrip, onBack) })
            is SettingsSubScreen.ConnectDevice -> ({ ConnectDeviceScreen(showIncognitoStrip, onBack) })
            is SettingsSubScreen.BackupRestore -> ({
                BackupPage(model(), model().backups, showIncognitoStrip, { onNavigate(SettingsSubScreen.ExportReadingInfo) }, onBack)
            })
            is SettingsSubScreen.ExportReadingInfo -> ({ ReadingInfoExportScreen(model().backups, showIncognitoStrip, onBack) })
            is SettingsSubScreen.Dictionary -> ({ DictionarySettings(model(), model()::tryDictionary, showIncognitoStrip, onBack) })
            is SettingsSubScreen.ProgramLog -> ({ LogPage(model().log, version, showIncognitoStrip, onBack) })
            is SettingsSubScreen.Extensions -> if (!areExtensionsPossible()) null else ({ ExtensionsScreen(showIncognitoStrip, { onNavigate(SettingsSubScreen.ExtensionDetails(it)) }, onBack) })
            is SettingsSubScreen.ExtensionDetails -> if (!areExtensionsPossible()) null else ({ ExtensionDetailsScreen(screen.id, showIncognitoStrip, onBack) })
            else -> null
        }

        private fun areExtensionsPossible() = model().program.scriptHosts.isInstalled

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
