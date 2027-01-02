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

@file:Suppress("DEPRECATION")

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

package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.net.toUri
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.backup.AndroidBackupFiles
import org.eu.nl.syu.yareader.backup.AutoBackupWorker
import org.eu.nl.syu.yareader.backup.folderName
import org.eu.nl.syu.yareader.backup.BackupFileNames
import org.eu.nl.syu.yareader.backup.backup
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsModel
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.engine.EngineFontFamily
import org.eu.nl.syu.yareader.core.ProgramLogging
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.tts.OnTTSCreatedListener
import org.eu.nl.syu.yareader.tts.TTSControlBinder
import org.eu.nl.syu.yareader.tts.TTSControlService
import org.eu.nl.syu.yareader.tts.TTSControlServiceAccessor
import androidx.work.*
import java.io.*
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.library.path
import org.eu.nl.syu.yareader.library.knownSignature
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.ImportError
import org.eu.nl.syu.yareader.library.ImportObserver
import org.eu.nl.syu.yareader.library.bookStorageIn
import org.eu.nl.syu.yareader.library.signature
import org.eu.nl.syu.yareader.library.SyncFolderWatcher
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.library.bookStorage
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs

class SettingsViewModel(application: Application) : AndroidViewModel(application), SettingsModel {
    private val log = SRLog.create("settings.viewmodel")

    private companion object {
        private const val FIRST_SYNC_CHECK_DELAY_MS = 5_000L
        private const val SYNC_CHECK_INTERVAL_MS = 5 * 60_000L
        private const val MIN_SYNC_CHECK_INTERVAL_MS = 10_000L
    }

    private val _properties = MutableStateFlow(SRProperties())
    override val properties: StateFlow<SRProperties> = _properties.asStateFlow()

    private val _ttsEngines = MutableStateFlow<Map<String, String>>(emptyMap())
    val ttsEngines: StateFlow<Map<String, String>> = _ttsEngines.asStateFlow()

    private val _ttsLanguages = MutableStateFlow<Map<String, String>>(emptyMap())
    val ttsLanguages: StateFlow<Map<String, String>> = _ttsLanguages.asStateFlow()

    private val _ttsVoices = MutableStateFlow<Map<String, String>>(emptyMap())
    val ttsVoices: StateFlow<Map<String, String>> = _ttsVoices.asStateFlow()

    private val _fontFamilies = MutableStateFlow<List<String>>(emptyList())
    override val fontFamilies: StateFlow<List<String>> = _fontFamilies.asStateFlow()

    private val _monospaceFontFamilies = MutableStateFlow<List<String>>(emptyList())
    override val monospaceFontFamilies: StateFlow<List<String>> = _monospaceFontFamilies.asStateFlow()

    private val _dictionarySize = MutableStateFlow(0)
    val dictionarySize: StateFlow<Int> = _dictionarySize.asStateFlow()

    private val _audioRescanInProgress = MutableStateFlow(false)
    val audioRescanInProgress: StateFlow<Boolean> = _audioRescanInProgress.asStateFlow()

    private val dbServiceAccessor = DBServiceAccessor(application)
    /** Backups in files, and what is asked about them. */
    val backups = BackupTransfer(
        viewModelScope, backup(application, dbServiceAccessor), dbServiceAccessor,
        AndroidBackupFiles(application) { _properties.value.getProperty(PropNames.App.SYNC_DIR, "") }, onRestored = ::refreshSettings
    )
    private val ttsControlServiceAccessor = TTSControlServiceAccessor(application)
    private val libraryProcessingAccessor = LibraryProcessingAccessor(application)
    private val syncRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    private var syncMonitorJob: Job? = null
    private var syncPollJob: Job? = null
    @Volatile
    private var syncWatcher: SyncFolderWatcher? = null
    @Volatile
    private var lastSyncCheck = SystemClock.elapsedRealtime()
    private var programLoggingJob: Job? = null
    private var ttsBinder: TTSControlBinder? = null

    init {
        loadSettings()
        applyMissingDefaults(SettingsManager.Defaults.ALL_PREFS)
        syncProgramLogging(_properties.value)
        dbServiceAccessor.bind()
        viewModelScope.launch {
            // Starting the speech engine takes a lot of memory: do it when some screen shows its options
            combine(
                _ttsEngines.subscriptionCount,
                _ttsLanguages.subscriptionCount,
                _ttsVoices.subscriptionCount
            ) { counts -> counts.sum() }.first { it > 0 }
            bindTTSService()
        }
        libraryProcessingAccessor.bind()
        scheduleAutoBackup()
        startSyncMonitoring()
    }

    private fun loadSettings() {
        val appPrefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        val props = SRProperties()
        for ((key, value) in appPrefs.all) {
            props.setProperty(key, value.toString())
        }
        _properties.value = props
    }

    fun refreshSettings() {
        loadSettings()
        syncProgramLogging(_properties.value)
    }

    override fun setSetting(name: String, value: String) {
        val current = _properties.value
        if (current.getProperty(name) == value) return
        // Otherwise the library couldn't tell the books of both
        if (name == PropNames.App.SYNC_DIR) current.getProperty(name)?.let { last -> dbServiceAccessor.withLibrary { it.rememberLibraryFolder(last) } }

        val newProps = SRProperties(current)
        newProps.setProperty(name, value)
        _properties.value = newProps
        // Only this one: the others may have been changed elsewhere since they were read
        saveSettings(SRProperties().apply { setProperty(name, value) })

        if (name == SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER && value != "1") {
            getApplication<Application>()
                .getSharedPreferences("settings", Context.MODE_PRIVATE)
                .edit()
                .remove(SettingsPrefs.PREF_KEY_LIBRARY_FILTERS)
                .apply()
        }

        if (name == SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY && value != "1") {
            getApplication<Application>()
                .getSharedPreferences("settings", Context.MODE_PRIVATE)
                .edit()
                .remove(SettingsPrefs.PREF_KEY_LIBRARY_SEARCH_QUERY)
                .apply()
        }

        if (name == SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB && value != "1") {
            getApplication<Application>()
                .getSharedPreferences("settings", Context.MODE_PRIVATE)
                .edit()
                .remove(SettingsPrefs.PREF_KEY_LIBRARY_LAST_TAB)
                .apply()
        }

        if (name == PropNames.App.SYNC_BACKUP_FREQUENCY) {
            scheduleAutoBackup()
        }

        if (name == PropNames.App.SYNC_BOOKS) DeviceSync.current.direct.onBookModeChanged()

        if (name == PropNames.App.SYNC_AUTO_IMPORT) {
            restartSyncMonitoring()
        }

        if (name == PropNames.App.SYNC_DIR) {
            restartSyncMonitoring()
            syncProgramLogging(newProps)
        }

        if (name == PropNames.App.LOGGING_LEVEL || name == PropNames.App.LOGGING_FILE_ENABLED || name == PropNames.App.LOGGING_ALWAYS) {
            syncProgramLogging(newProps)
        }
    }

    private fun syncProgramLogging(props: SRProperties) {
        programLoggingJob?.cancel()
        programLoggingJob = viewModelScope.launch(Dispatchers.IO) {
            ProgramLogging.syncFromProperties(props)
        }
    }

    @OptIn(FlowPreview::class)
    private fun startSyncMonitoring() {
        if (syncMonitorJob == null) {
            syncMonitorJob = viewModelScope.launch {
                syncRequests
                    .debounce(1500)
                    .collectLatest {
                        val forceImport = syncForceImportRequested.getAndSet(false)
                        performSyncNow(forceImport)
                    }
            }
        }
        // The user has asked for them, so they are taken into the library even if new files aren't
        viewModelScope.launch { DeviceSync.current.direct.arrivedBooks.collect { requestSync(false) } }
        restartSyncMonitoring()
    }

    /** Looks for new books by itself, unless the user has turned that off. */
    private fun restartSyncMonitoring() {
        syncWatcher?.stop()
        syncWatcher = null
        syncPollJob?.cancel()
        syncPollJob = null

        val context = getApplication<Application>()
        val syncDirUriString = _properties.value.getProperty(PropNames.App.SYNC_DIR, "")
        if (syncDirUriString.isEmpty()) return
        val syncDirUri = runCatching { Uri.parse(syncDirUriString) }.getOrNull() ?: return
        val isAutomatic = _properties.value.getBool(PropNames.App.SYNC_AUTO_IMPORT, true)

        syncPollJob = viewModelScope.launch(Dispatchers.IO) {
            // Reading a large folder is slow: do not compete with the startup
            delay(FIRST_SYNC_CHECK_DELAY_MS)
            context.bookStorage.run { trash?.clean(this) }
            SyncFolder.path(context, syncDirUri)?.let { root ->
                val watcher = SyncFolderWatcher(
                    root,
                    onBooksChanged = { if (isAutomatic) requestSync(false) },
                    onStatusChanged = { DeviceSync.current.request() }
                )
                syncWatcher = watcher
                watcher.start()
                if (!isActive) watcher.stop()
            }
            // Not every change is reported: some storage does not support it, and none is while the app is closed
            while (isAutomatic) {
                checkSyncFolder(syncDirUri)
                delay(SYNC_CHECK_INTERVAL_MS)
            }
        }
    }

    /** The app is in front again: something may have arrived while it was not running. */
    fun onAppShown() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSyncCheck < MIN_SYNC_CHECK_INTERVAL_MS) return
        if (!_properties.value.getBool(PropNames.App.SYNC_AUTO_IMPORT, true)) return
        val syncDirUriString = _properties.value.getProperty(PropNames.App.SYNC_DIR, "").ifEmpty { return }
        viewModelScope.launch(Dispatchers.IO) { checkSyncFolder(Uri.parse(syncDirUriString)) }
    }

    private fun checkSyncFolder(syncDirUri: Uri) {
        lastSyncCheck = SystemClock.elapsedRealtime()
        val context = getApplication<Application>()
        val scan = context.bookStorageIn(syncDirUri).scan() ?: return
        if (scan.isComplete && scan.signature(syncDirUri.toString()) != SyncFolder.knownSignature(context))
            requestSync(false)
    }

    private val syncForceImportRequested = AtomicBoolean(false)

    override fun chooseFolder(address: String) = setSyncDirectory(address.toUri())

    override fun nameOfFolder(address: String): String = folderName(address)

    override fun onBooksArrived() = requestSync(false)

    private fun requestSync(forceImport: Boolean) {
        if (forceImport) {
            syncForceImportRequested.set(true)
        }
        syncRequests.tryEmit(Unit)
    }

    private fun scheduleAutoBackup() =
        AutoBackupWorker.schedule(getApplication(), _properties.value.getProperty(PropNames.App.SYNC_BACKUP_FREQUENCY, "0"))

    private fun saveSettings(props: SRProperties) {
        val appPrefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        val editor = appPrefs.edit()
        for (entry in props.entries) {
            editor.putString(entry.key.toString(), entry.value.toString())
        }
        editor.apply()
    }

    fun setSyncDirectory(uri: Uri) {
        val context = getApplication<Application>()
        try {
            // Take persistable URI permission
            val takeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, takeFlags)

            // Create folder structure
            val root = DocumentFile.fromTreeUri(context, uri)
            if (root != null && root.isDirectory) {
                val folders = listOf("files", "removed", "backup", "autobackup", "images", "audio")
                val created = mutableListOf<String>()
                folders.forEach { name ->
                    val existing = root.findFile(name)
                    if (existing == null || !existing.isDirectory) {
                        root.createDirectory(name)
                        created.add(name)
                    } else {
                        created.add(name)
                    }
                }
                
                setSetting(PropNames.App.SYNC_DIR, uri.toString())
                // At once: until then, the library shows the books of the last folder
                performSyncNow(forceImport = false)

                Toast.makeText(context, textOf(Res.string.sync_folders_created, created.joinToString(", ")), Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to set sync directory: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun resetToDefaults(defaults: Map<String, String>) {
        val newProps = SRProperties()
        for ((key, value) in defaults) {
            newProps.setProperty(key, value)
        }
        _properties.value = newProps
        saveSettings(newProps)
    }

    fun applyMissingDefaults(defaults: Map<String, String>) {
        val current = _properties.value
        val updated = SRProperties(current)
        var changed = false

        for ((key, value) in defaults) {
            if (current.getProperty(key) == null) {
                updated.setProperty(key, value)
                changed = true
            }
        }

        if (changed) {
            _properties.value = updated
            saveSettings(updated)
        }
    }

    // --- TTS Logic ---

    private fun bindTTSService() {
        ttsControlServiceAccessor.bind(object : TTSControlServiceAccessor.Callback {
            override fun run(ttsbinder: TTSControlBinder) {
                ttsBinder = ttsbinder
                initTTS()
            }
        })
    }

    private fun initTTS() {
        val engine = _properties.value.getProperty(PropNames.App.TTS_ENGINE)
        ttsBinder?.initTTS(engine, object : OnTTSCreatedListener {
            override fun onCreated() {
                updateEngines()
                updateDictionarySize()
            }
            override fun onFailed() {}
            override fun onTimedOut() {}
        })
    }

    fun updateTTSEngine(engine: String) {
        setSetting(PropNames.App.TTS_ENGINE, engine)
        ttsBinder?.initTTS(engine, object : OnTTSCreatedListener {
            override fun onCreated() {
                updateLanguages()
            }
            override fun onFailed() {}
            override fun onTimedOut() {}
        })
    }

    private fun updateEngines() {
        ttsBinder?.retrieveAvailableEngines(object : TTSControlService.RetrieveEnginesListCallback {
            override fun onResult(list: List<TextToSpeech.EngineInfo>?) {
                list?.let {
                    val map = it.associate { engine -> engine.name to engine.label }
                    _ttsEngines.value = map
                    updateLanguages()
                }
            }
        })
    }

    private fun updateLanguages() {
        ttsBinder?.retrieveAvailableLocales(object : TTSControlService.RetrieveLocalesListCallback {
            override fun onResult(list: List<Locale>?) {
                list?.let {
                    val map = it.associate { locale -> locale.toLanguageTag() to locale.displayName }
                    _ttsLanguages.value = map
                    
                    val currentLang = _properties.value.getProperty(PropNames.App.TTS_FORCE_LANGUAGE) ?: ""
                    if (currentLang.isNotEmpty()) {
                        updateVoices(Locale.forLanguageTag(currentLang))
                    }
                }
            }
        })
    }

    fun updateTTSLanguage(languageTag: String) {
        setSetting(PropNames.App.TTS_FORCE_LANGUAGE, languageTag)
        val locale = Locale.forLanguageTag(languageTag)
        ttsBinder?.setLanguage(languageTag, object : TTSControlService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                if (result) updateVoices(locale)
            }
        })
    }

    private fun updateVoices(locale: Locale) {
        ttsBinder?.retrieveAvailableVoices(locale, object : TTSControlService.RetrieveVoicesListCallback {
            override fun onResult(list: List<android.speech.tts.Voice>?) {
                list?.let {
                    val map = it.associate { voice -> voice.name to voice.name }
                    _ttsVoices.value = map
                }
            }
        })
    }

    /**
     * Must be called when the engine is set up, otherwise the fonts added by the user are missing.
     */
    fun loadFontFamilies() {
        viewModelScope.launch(Dispatchers.IO) {
            val engineAcc = ReaderEngineObjectsAccessor.leaseEngineObjects()
            val fonts = engineAcc.engine?.getFontFaceList()?.toList() ?: emptyList()
            val monoFonts = engineAcc.engine?.getFontFaceListFiltered(
                EngineFontFamily.MONOSPACE,
                ""
            )?.toList() ?: emptyList()
            ReaderEngineObjectsAccessor.releaseEngineObject(engineAcc)
            
            _fontFamilies.value = fonts
            _monospaceFontFamilies.value = monoFonts
        }
    }

    fun updateTTSVoice(voiceName: String) {
        setSetting(PropNames.App.TTS_VOICE, voiceName)
        ttsBinder?.setVoice(voiceName, object : TTSControlService.BooleanResultCallback {
            override fun onResult(result: Boolean) {}
        })
    }

    fun importTTSDictionary(uri: Uri) {
        ttsBinder?.importDictionary(uri, object : TTSControlService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                updateDictionarySize()
                BackgroundThread.postGUI {
                    val messageResId = if (result) Res.string.the_file_was_imported_successfully else Res.string.failed_to_import_file_
                    Toast.makeText(getApplication(), textOf(messageResId), Toast.LENGTH_LONG).show()
                }
            }
        })
    }

    private fun updateDictionarySize() {
        ttsBinder?.retrieveDictionarySize(object : TTSControlService.IntResultCallback {
            override fun onResult(result: Int) {
                _dictionarySize.value = result
            }
        })
    }

    fun rescanAudiobooks() {
        if (_audioRescanInProgress.value) return
        
        viewModelScope.launch {
            _audioRescanInProgress.value = true
            try {
                AppServices.current.audioLibrary.scan(isThorough = true)
                BackgroundThread.postGUI {
                    Toast.makeText(getApplication(), textOf(Res.string.done), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                log.error("rescanAudiobooks() failed", e)
                BackgroundThread.postGUI {
                    Toast.makeText(getApplication(), textOf(Res.string.error), Toast.LENGTH_SHORT).show()
                }
            } finally {
                _audioRescanInProgress.value = false
            }
        }
    }

    /** The first start restores the whole library, without asking about single books. */
    fun restoreReadingInfoBackup(uri: Uri, onFinished: (() -> Unit)? = null) = backups.restore(uri.toString(), onFinished)

    override fun clearCoverCache() {
        dbServiceAccessor.withLibrary { binder ->
            binder.clearAllBookCovers { result ->
                BackgroundThread.postGUI {
                    if (result) {
                        BookCovers.clearMemory()
                        BookLooks.clear()
                        Toast.makeText(getApplication(), textOf(Res.string.cover_cache_cleared), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(getApplication(), textOf(Res.string.cover_cache_clear_failed), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    override fun clearOverviewCache() {
        dbServiceAccessor.withLibrary { binder ->
            binder.clearOverviewCache { result ->
                BackgroundThread.postGUI {
                    if (result) {
                        BookOverviewCache.clearMemoryCache()
                        Toast.makeText(getApplication(), textOf(Res.string.overview_cache_cleared), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(getApplication(), textOf(Res.string.overview_cache_clear_failed), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    /**
     * Start synchronization immediately, without waiting for further changes in the folder.
     */
    fun syncNow(forceImport: Boolean = false) {
        performSyncNow(forceImport)
    }

    /**
     * Looks through the sync folder for new, moved and lost books, and returns when that is done.
     * @return false if the folder could not be searched
     */
    suspend fun searchSyncFolder(): Boolean {
        val folder = _properties.value.getProperty(PropNames.App.SYNC_DIR, "").ifEmpty { return false }
        return suspendCancellableCoroutine { waiting ->
            var isFailed = false
            fun finish(isDone: Boolean) {
                if (waiting.isActive) waiting.resume(isDone)
            }
            libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                override fun run(binder: LibraryProcessingBinder) {
                    binder.registerProgressCallback(object : ImportObserver {

                        override fun onError(error: ImportError) {
                            isFailed = error != ImportError.None
                            // Something else is running, and this search has not even begun
                            if (error == ImportError.Busy) finish(false)
                        }

                        override fun onDone() {
                            binder.unregisterProgressCallback()
                            finish(!isFailed)
                        }
                    }, TaskQueues.main)
                    binder.syncFolder(folder.toUri(), false)
                }
            })
        }
    }

    private fun performSyncNow(forceImport: Boolean) {
        val syncDirUriString = _properties.value.getProperty(PropNames.App.SYNC_DIR, "")
        if (syncDirUriString.isEmpty())
            return
        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
            override fun run(binder: LibraryProcessingBinder) {
                binder.syncFolder(Uri.parse(syncDirUriString), forceImport)
            }
        })
    }

    /**
     * @param startSync false if the caller starts the synchronization itself
     * @return true if the folder can be used
     */
    fun setupSyncFolder(uri: Uri, startSync: Boolean = true): Boolean {
        val context = getApplication<Application>()
        try {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, takeFlags)
        } catch (e: Exception) {
            log.warn("Failed to persist sync directory permission", e)
        }

        val root = DocumentFile.fromTreeUri(context, uri) ?: return false
        if (!root.isDirectory) return false

        val files = root.findFile("files") ?: root.createDirectory("files")
        val removed = root.findFile("removed") ?: root.createDirectory("removed")
        val backup = root.findFile(BackupFileNames.BACKUP_DIR_NAME) ?: root.createDirectory(BackupFileNames.BACKUP_DIR_NAME)
        val autoBackup = root.findFile(BackupFileNames.AUTO_BACKUP_DIR_NAME) ?: root.createDirectory(BackupFileNames.AUTO_BACKUP_DIR_NAME)
        val images = root.findFile("images") ?: root.createDirectory("images")
        val audio = root.findFile("audio") ?: root.createDirectory("audio")

        if (files != null && removed != null && backup != null && autoBackup != null && images != null && audio != null) {
            setSetting(PropNames.App.SYNC_DIR, uri.toString())
            root.findFile("logs") ?: root.createDirectory("logs")
            if (startSync) performSyncNow(forceImport = false)
            BackgroundThread.postGUI {
                Toast.makeText(getApplication(), textOf(Res.string.sync_folder_setup_successful), Toast.LENGTH_SHORT).show()
            }
            return true
        } else {
            BackgroundThread.postGUI {
                Toast.makeText(getApplication(), textOf(Res.string.failed_to_setup_sync_folder), Toast.LENGTH_LONG).show()
            }
            return false
        }
    }

    suspend fun importLegacyBooksIntoSyncFolder(sourceRoot: File, files: Collection<File>): Int {
        if (files.isEmpty()) return 0

        val context = getApplication<Application>()
        val syncDirUriString = _properties.value.getProperty(PropNames.App.SYNC_DIR, "")
        if (syncDirUriString.isEmpty()) return 0

        return withContext(Dispatchers.IO) {
            val storage = context.bookStorageIn(Uri.parse(syncDirUriString))
            // The files keep their place below the folder for books
            val sourceFiles = File(sourceRoot, "files")
            files.count { source ->
                val place = source.relativeToOrNull(sourceFiles)?.parentFile?.invariantSeparatorsPath.orEmpty()
                try {
                    source.isFile && storage.add(source, source.name, BookStorage.Target.Library(if (place.startsWith("..")) "" else place)).isInLibrary
                } catch (e: IOException) {
                    log.error("cannot copy '$source'", e)
                    false
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        syncPollJob?.cancel()
        syncWatcher?.stop()
        syncMonitorJob?.cancel()
        dbServiceAccessor.unbind()
        ttsControlServiceAccessor.unbind()
        libraryProcessingAccessor.unbind()
    }
}
