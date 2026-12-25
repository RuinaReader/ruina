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
import android.os.FileObserver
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.backup.AutoBackupWorker
import org.eu.nl.syu.yareader.backup.BackupFileNames
import org.eu.nl.syu.yareader.backup.ReadingInfoExportOptions
import org.eu.nl.syu.yareader.backup.ReadingInfoExportState
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChange
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChoice
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChoiceKey
import org.eu.nl.syu.yareader.backup.ReadingInfoImportConflict
import org.eu.nl.syu.yareader.backup.ReadingInfoImportField
import org.eu.nl.syu.yareader.backup.ReadingInfoImportMode
import org.eu.nl.syu.yareader.backup.ReadingInfoImportPreview
import org.eu.nl.syu.yareader.backup.ReadingInfoBackup
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.ui.screens.settings.backup.folderName
import org.eu.nl.syu.yareader.ui.screens.library.clearBookOverviewMemoryCache
import org.eu.nl.syu.yareader.ui.components.overview.clearOverviewPaletteCache
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.engine.CREngineNGBinding
import org.eu.nl.syu.yareader.core.ProgramLogging
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.tts.OnTTSCreatedListener
import org.eu.nl.syu.yareader.tts.TTSControlBinder
import org.eu.nl.syu.yareader.tts.TTSControlService
import org.eu.nl.syu.yareader.tts.TTSControlServiceAccessor
import androidx.work.*
import java.io.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import org.eu.nl.syu.yareader.library.SyncFolderScanner
import org.eu.nl.syu.yareader.audio.AudiobooksRepository
import org.eu.nl.syu.yareader.db.awaitLoadAllReadingInfo
import org.eu.nl.syu.yareader.db.awaitGlobalReadingHistory
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val log = SRLog.create("settings.viewmodel")
    private val importInProgress = AtomicBoolean(false)

    private companion object {
        private const val FIRST_SYNC_CHECK_DELAY_MS = 15_000L
        private const val SYNC_CHECK_INTERVAL_MS = 5 * 60_000L
        const val MAX_IMPORT_BYTES = 50L * 1024L * 1024L
    }

    private val _properties = MutableStateFlow(SRProperties())
    val properties: StateFlow<SRProperties> = _properties.asStateFlow()

    private val _ttsEngines = MutableStateFlow<Map<String, String>>(emptyMap())
    val ttsEngines: StateFlow<Map<String, String>> = _ttsEngines.asStateFlow()

    private val _ttsLanguages = MutableStateFlow<Map<String, String>>(emptyMap())
    val ttsLanguages: StateFlow<Map<String, String>> = _ttsLanguages.asStateFlow()

    private val _ttsVoices = MutableStateFlow<Map<String, String>>(emptyMap())
    val ttsVoices: StateFlow<Map<String, String>> = _ttsVoices.asStateFlow()

    private val _fontFamilies = MutableStateFlow<List<String>>(emptyList())
    val fontFamilies: StateFlow<List<String>> = _fontFamilies.asStateFlow()

    private val _monospaceFontFamilies = MutableStateFlow<List<String>>(emptyList())
    val monospaceFontFamilies: StateFlow<List<String>> = _monospaceFontFamilies.asStateFlow()

    private val _dictionarySize = MutableStateFlow(0)
    val dictionarySize: StateFlow<Int> = _dictionarySize.asStateFlow()

    private val _importInfoDialogMessage = MutableStateFlow<String?>(null)
    val importInfoDialogMessage: StateFlow<String?> = _importInfoDialogMessage.asStateFlow()

    private val _importPreview = MutableStateFlow(ReadingInfoImportPreview())
    val importPreview: StateFlow<ReadingInfoImportPreview> = _importPreview.asStateFlow()

    private val _readingInfoExportState = MutableStateFlow(ReadingInfoExportState())
    val readingInfoExportState: StateFlow<ReadingInfoExportState> = _readingInfoExportState.asStateFlow()

    private val _audioRescanInProgress = MutableStateFlow(false)
    val audioRescanInProgress: StateFlow<Boolean> = _audioRescanInProgress.asStateFlow()

    private val dbServiceAccessor = DBServiceAccessor(application)
    private val ttsControlServiceAccessor = TTSControlServiceAccessor(application)
    private val libraryProcessingAccessor = LibraryProcessingAccessor(application)
    private val audiobooksRepository = AudiobooksRepository(application)
    private val syncRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    private var syncMonitorJob: Job? = null
    private var syncPollJob: Job? = null
    private var syncObserver: FileObserver? = null
    private var syncDirectorySignature: String? = null
    private var programLoggingJob: Job? = null
    private var ttsBinder: TTSControlBinder? = null
    private var pendingImportBooks: List<BookInfo> = emptyList()
    private var pendingImportLocalByFingerprint: Map<String, BookInfo> = emptyMap()
    private var pendingImportSettings: org.json.JSONObject? = null
    private var pendingImportSessions: List<ReadingInfoBackup.ReadingHistoryEntry> = emptyList()
    private var pendingImportSessionToken = 0L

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

        // Auto import on start if configured
        if (_properties.value.getBool(PropNames.App.SYNC_AUTO_IMPORT, false)) {
            syncNow()
        }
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

    fun setSetting(name: String, value: String) {
        val current = _properties.value
        if (current.getProperty(name) == value) return
        
        val newProps = SRProperties(current)
        newProps.setProperty(name, value)
        _properties.value = newProps
        saveSettings(newProps)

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
            ProgramLogging.syncFromProperties(getApplication(), props)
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
        restartSyncMonitoring()
    }

    @Suppress("DEPRECATION")
    private fun restartSyncMonitoring() {
        syncObserver?.stopWatching()
        syncObserver = null
        syncPollJob?.cancel()
        syncPollJob = null
        syncDirectorySignature = null

        val syncDirUriString = _properties.value.getProperty(PropNames.App.SYNC_DIR, "")
        if (syncDirUriString.isEmpty()) return

        val syncDirUri = runCatching { Uri.parse(syncDirUriString) }.getOrNull() ?: return
        val nativeFile = Utils.getNativeFile(syncDirUri, true)
        if (nativeFile != null && nativeFile.isDirectory) {
            syncObserver = object : FileObserver(nativeFile.absolutePath, CLOSE_WRITE or MOVED_TO or CREATE or DELETE or MOVED_FROM) {
                override fun onEvent(event: Int, path: String?) {
                    requestSync(false)
                }
            }.also { it.startWatching() }
        } else {
            syncPollJob = viewModelScope.launch {
                // Reading a large folder is slow: do not compete with the startup
                delay(FIRST_SYNC_CHECK_DELAY_MS)
                syncDirectorySignature = buildSyncSignature(syncDirUri)
                while (true) {
                    delay(SYNC_CHECK_INTERVAL_MS)
                    val signature = buildSyncSignature(syncDirUri)
                    if (signature.isNotEmpty() && syncDirectorySignature != null && signature != syncDirectorySignature) {
                        syncDirectorySignature = signature
                        requestSync(false)
                    } else if (syncDirectorySignature == null && signature.isNotEmpty()) {
                        syncDirectorySignature = signature
                    }
                }
            }
        }
    }

    private suspend fun buildSyncSignature(syncDirUri: Uri): String {
        return withContext(Dispatchers.IO) {
            val scan = runCatching {
                SyncFolderScanner(getApplication<Application>().contentResolver).scan(syncDirUri)
            }.getOrNull()
            if (scan == null || !scan.isComplete) return@withContext ""
            scan.books
                .sortedBy { it.relativePath }
                .joinToString("|") { "${it.relativePath}:${it.lastModified}:${it.size}" }
        }
    }

    private val syncForceImportRequested = AtomicBoolean(false)

    private fun requestSync(forceImport: Boolean) {
        if (forceImport) {
            syncForceImportRequested.set(true)
        }
        syncRequests.tryEmit(Unit)
    }

    private fun scheduleAutoBackup() {
        val context = getApplication<Application>()
        val workManager = WorkManager.getInstance(context)
        val frequency = _properties.value.getProperty(PropNames.App.SYNC_BACKUP_FREQUENCY, "0")
            .toIntOrNull()
            ?: 0
        
        workManager.cancelUniqueWork("auto_backup")

        if (frequency == 0) return

        val intervalMinutes = when (frequency) {
            1 -> 6 * 60L
            2 -> 12 * 60L
            3 -> 24 * 60L
            4 -> 2 * 24 * 60L
            5 -> 7 * 24 * 60L
            else -> 0L
        }

        if (intervalMinutes > 0) {
            val backupRequest = PeriodicWorkRequestBuilder<AutoBackupWorker>(intervalMinutes, TimeUnit.MINUTES)
                .build()
            
            workManager.enqueueUniquePeriodicWork(
                "auto_backup",
                ExistingPeriodicWorkPolicy.UPDATE,
                backupRequest
            )
        }
    }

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
                requestSync(true)

                Toast.makeText(context, context.getString(R.string.sync_folders_created, created.joinToString(", ")), Toast.LENGTH_SHORT).show()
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
            val fonts = engineAcc.crEngineNGBinding?.getFontFaceList()?.toList() ?: emptyList()
            val monoFonts = engineAcc.crEngineNGBinding?.getFontFaceListFiltered(
                CREngineNGBinding.FontFamily.MONOSPACE,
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
                    val messageResId = if (result) R.string.the_file_was_imported_successfully else R.string.failed_to_import_file_
                    Toast.makeText(getApplication(), messageResId, Toast.LENGTH_LONG).show()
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
                withContext(Dispatchers.IO) {
                    audiobooksRepository.refreshLibrary()
                }
                BackgroundThread.postGUI {
                    Toast.makeText(getApplication(), R.string.done, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                log.error("rescanAudiobooks() failed", e)
                BackgroundThread.postGUI {
                    Toast.makeText(getApplication(), R.string.error, Toast.LENGTH_SHORT).show()
                }
            } finally {
                _audioRescanInProgress.value = false
            }
        }
    }

    // --- Backup & Restore Logic ---

    /** In the folder of the user, if there is one. The folder of the app is deleted together with the app. */
    fun defaultReadingInfoExportPath(): String {
        val syncDir = _properties.value.getProperty(PropNames.App.SYNC_DIR, "")
        return if (syncDir.isNotEmpty()) {
            "${folderName(syncDir)}/${BackupFileNames.BACKUP_DIR_NAME}"
        } else {
            BackupFileNames.defaultExportPath(getApplication(), true)
        }
    }

    private fun writeExportToSyncFolder(rootJson: JSONObject, compressed: Boolean): String? {
        val syncDir = _properties.value.getProperty(PropNames.App.SYNC_DIR, "").ifEmpty { return null }
        val application = getApplication<Application>()
        return try {
            val root = DocumentFile.fromTreeUri(application, Uri.parse(syncDir))
            val folder = root?.findFile(BackupFileNames.BACKUP_DIR_NAME) ?: root?.createDirectory(BackupFileNames.BACKUP_DIR_NAME)
            val file = folder?.createFile(if (compressed) "application/gzip" else "application/json", BackupFileNames.fileName(false, compressed))
            if (file == null || !ReadingInfoBackup.writeJson(application, file.uri, rootJson, compressed)) return null
            "${defaultReadingInfoExportPath()}/${file.name}"
        } catch (e: Exception) {
            log.error("can't export to the sync folder", e)
            null
        }
    }

    fun exportReadingInfo(
        destination: Uri? = null,
        file: File? = null,
        options: ReadingInfoExportOptions = ReadingInfoExportOptions(),
    ) {
        val application = getApplication<Application>()
        _readingInfoExportState.value = ReadingInfoExportState(inProgress = true)
        viewModelScope.launch {
            try {
                val books = dbServiceAccessor.awaitLoadAllReadingInfo()
                if (books.isEmpty()) {
                    _readingInfoExportState.value = ReadingInfoExportState(
                        errorMessage = application.getString(R.string.no_reading_info_to_export)
                    )
                    return@launch
                }

                val sessions = if (options.readingHistory) {
                    dbServiceAccessor.awaitGlobalReadingHistory().mapNotNull { session ->
                        val fingerprint = books.firstOrNull { it.id == session.bookId }?.fileInfo?.fingerprint
                        if (fingerprint.isNullOrBlank()) null else ReadingInfoBackup.ReadingHistoryEntry(fingerprint, session.startTime, session.duration)
                    }
                } else {
                    emptyList()
                }

                val rootJson = ReadingInfoBackup.toJson(
                    books,
                    sessions,
                    if (options.appSettings) {
                        ReadingInfoBackup.settingsToJson(
                            application.getSharedPreferences("settings", Context.MODE_PRIVATE)
                        )
                    } else {
                        null
                    },
                    options
                )

                val written = withContext(Dispatchers.IO) {
                    val copy = writeExportToSyncFolder(rootJson, options.compressionEnabled)
                    when {
                        file != null ->
                            file.absolutePath.takeIf { ReadingInfoBackup.writeJson(file, rootJson, options.compressionEnabled) }
                        destination != null ->
                            (DocumentFile.fromSingleUri(application, destination)?.name ?: destination.toString())
                                .takeIf { ReadingInfoBackup.writeJson(application, destination, rootJson, options.compressionEnabled) }
                        copy != null -> copy
                        else -> BackupFileNames.defaultExportFile(application, options.compressionEnabled).let { own ->
                            own.absolutePath.takeIf { ReadingInfoBackup.writeJson(own, rootJson, options.compressionEnabled) }
                        }
                    }
                } ?: throw IOException("Failed to write export file")

                _readingInfoExportState.value = ReadingInfoExportState(success = true, destinationLabel = written)
            } catch (e: Exception) {
                log.error("exportReadingInfo() failed", e)
                _readingInfoExportState.value = ReadingInfoExportState(
                    errorMessage = application.getString(R.string.failed_to_export_reading_info)
                )
            }
        }
    }

    fun resetReadingInfoExportState() {
        _readingInfoExportState.value = ReadingInfoExportState()
    }

    fun exportReadingInfoFileName(compressed: Boolean = true): String {
        return BackupFileNames.fileName(false, compressed)
    }

    private fun importSettingsJson(settingsJson: JSONObject) {
        val appPrefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        val editor = appPrefs.edit()
        log.info("importSettingsJson(): keys=${settingsJson.keys().asSequence().toList()}")
        ReadingInfoBackup.applySettings(editor, settingsJson)
        editor.apply()
        loadSettings()
    }

    private fun restoreReadingInfoFromJson(
        parsed: ReadingInfoBackup.ReadingBackup,
        mergeMode: Boolean,
        onFinished: (() -> Unit)? = null,
    ) {
        val application = getApplication<Application>()
        val importedBooks = ArrayList<BookInfo>(parsed.books)
        val importWarnings = ArrayList<String>()

        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadAllReadingInfo(object : DBService.BooksLoadingCallback {
                    override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                        val existingByFingerprint = HashMap<String, MutableList<BookInfo>>()
                        books?.forEach { existing ->
                            val fp = existing.fileInfo.fingerprint
                            if (!fp.isNullOrEmpty()) {
                                existingByFingerprint.getOrPut(fp) { mutableListOf() }.add(existing)
                            }
                        }

                        val mergedBooks = ArrayList<BookInfo>(importedBooks.size)
                        for (imported in importedBooks) {
                            val fp = imported.fileInfo.fingerprint
                            val displayName = imported.fileInfo.fileName
                                ?: imported.title
                                ?: application.getString(R.string.untitled)
                            if (fp.isNullOrEmpty()) {
                                importWarnings.add("$displayName: skipped (missing fingerprint)")
                                continue
                            }

                            val existingCandidates = existingByFingerprint[fp]
                            if (existingCandidates.isNullOrEmpty()) {
                                mergedBooks.add(imported)
                                continue
                            }

                            val bestExisting = existingCandidates.maxWithOrNull(
                                compareBy<BookInfo> { it.lastPosition?.readingTime ?: 0L }
                                    .thenBy { it.lastPosition?.percent ?: 0 }
                            ) ?: existingCandidates.first()

                            val importedLast = imported.lastPosition
                            val importedTime = importedLast?.readingTime ?: 0L
                            val importedPercent = importedLast?.percent ?: 0
                            val existingTime = bestExisting.lastPosition?.readingTime ?: 0L
                            val existingPercent = bestExisting.lastPosition?.percent ?: 0

                            val reasons = ArrayList<String>()

                            if (importedTime < existingTime || importedPercent < existingPercent) {
                                if (imported.lastPosition == null && bestExisting.lastPosition != null) {
                                    imported.setLastPosition(Bookmark(bestExisting.lastPosition!!))
                                }
                                imported.lastPosition?.let { bm ->
                                    if (bm.startPos.isNullOrEmpty()) bm.startPos = ""
                                    if (bm.readingTime < existingTime) {
                                        bm.readingTime = existingTime
                                        reasons.add("reading time kept local")
                                    }
                                    if (bm.percent < existingPercent) {
                                        bm.percent = existingPercent
                                        reasons.add("position kept local")
                                    }
                                }
                            }

                            if (imported.rating < bestExisting.rating) {
                                imported.rating = bestExisting.rating
                                reasons.add("rating kept local")
                            }

                            if (readingStatusRank(imported.readingStatus) < readingStatusRank(bestExisting.readingStatus)) {
                                imported.readingStatus = bestExisting.readingStatus
                                reasons.add("status kept local")
                            }

                            if (reasons.isNotEmpty()) {
                                importWarnings.add("$displayName: ${reasons.joinToString(", ")}")
                            }
                            mergedBooks.add(imported)
                        }

                        binder.restoreReadingInfo(mergedBooks, mergeMode, parsed.sessions, object : DBService.BooleanResultCallback {
                            override fun onResult(result: Boolean) {
                                BackgroundThread.postGUI {
                                    val messageResId = if (result) R.string.reading_info_imported_successfully else R.string.failed_to_import_reading_info
                                    Toast.makeText(getApplication(), messageResId, Toast.LENGTH_SHORT).show()

                                    val summary = if (importWarnings.isEmpty()) {
                                        application.getString(R.string.import_summary_no_skips)
                                    } else {
                                        buildString {
                                            append(application.getString(R.string.import_summary_title))
                                            append("\n\n")
                                            importWarnings.forEach { warn ->
                                                append("- ")
                                                append(warn)
                                                append('\n')
                                            }
                                        }.trimEnd()
                                    }
                                    _importInfoDialogMessage.value = summary
                                    importInProgress.set(false)
                                    onFinished?.invoke()
                                }
                            }
                        })
                    }
                })
            }
        })
    }

    fun importReadingInfo(uri: Uri, mode: ReadingInfoImportMode = ReadingInfoImportMode.Review) {
        when (mode) {
            ReadingInfoImportMode.Review -> prepareReadingInfoImport(uri)
            ReadingInfoImportMode.Merge -> runImportedReadingInfoImport(uri, mergeMode = true)
            ReadingInfoImportMode.Overwrite -> runImportedReadingInfoImport(uri, mergeMode = false)
        }
    }

    fun importReadingInfo(uri: Uri, mergeMode: Boolean) {
        importReadingInfo(uri, if (mergeMode) ReadingInfoImportMode.Merge else ReadingInfoImportMode.Overwrite)
    }

    fun restoreReadingInfoBackup(uri: Uri, onFinished: (() -> Unit)? = null) {
        runImportedReadingInfoImport(uri, mergeMode = false, onFinished = onFinished)
    }

    fun restoreReadingInfoFromBackup(uri: Uri) {
        runImportedReadingInfoImport(uri, mergeMode = false)
    }

    fun setReadingInfoImportChoice(fingerprint: String, choice: ReadingInfoImportChoice) {
        val current = _importPreview.value
        val conflict = current.conflicts.firstOrNull { it.fingerprint == fingerprint } ?: return
        val fieldKeys = conflict.changes.mapNotNull { it.field }.distinct()
        val updated = when (choice) {
            ReadingInfoImportChoice.Local -> {
                val updatedFieldChoices = current.choiceByFieldKey + fieldKeys.associate { ReadingInfoImportChoiceKey(fingerprint, it) to ReadingInfoImportChoice.Local }
                current.copy(
                    choiceByFieldKey = updatedFieldChoices,
                    choiceByFingerprint = current.choiceByFingerprint + (fingerprint to ReadingInfoImportChoice.Local)
                )
            }
            ReadingInfoImportChoice.Imported -> {
                val updatedFieldChoices = current.choiceByFieldKey.filterKeys { it.fingerprint != fingerprint }
                current.copy(
                    choiceByFieldKey = updatedFieldChoices,
                    choiceByFingerprint = current.choiceByFingerprint + (fingerprint to ReadingInfoImportChoice.Imported)
                )
            }
            ReadingInfoImportChoice.Custom -> current.copy(
                choiceByFingerprint = current.choiceByFingerprint + (fingerprint to ReadingInfoImportChoice.Custom)
            )
        }
        _importPreview.value = updated
    }

    fun setReadingInfoImportChoice(choice: ReadingInfoImportChoice) {
        val current = _importPreview.value
        if (current.choiceByFingerprint.isEmpty()) return
        _importPreview.value = when (choice) {
            ReadingInfoImportChoice.Local -> {
                val allLocal = current.choiceByFieldKey + current.conflicts.flatMap { conflict ->
                    conflict.changes.mapNotNull { change ->
                        change.field?.let { ReadingInfoImportChoiceKey(conflict.fingerprint, it) to ReadingInfoImportChoice.Local }
                    }
                }
                current.copy(
                    choiceByFingerprint = current.conflicts.associate { it.fingerprint to ReadingInfoImportChoice.Local },
                    choiceByFieldKey = allLocal
                )
            }
            ReadingInfoImportChoice.Imported -> current.copy(
                choiceByFingerprint = current.conflicts.associate { it.fingerprint to ReadingInfoImportChoice.Imported },
                choiceByFieldKey = emptyMap()
            )
            ReadingInfoImportChoice.Custom -> current.copy(
                choiceByFingerprint = current.conflicts.associate { it.fingerprint to ReadingInfoImportChoice.Custom },
                choiceByFieldKey = current.choiceByFieldKey
            )
        }
    }

    fun setReadingInfoImportChoice(fingerprint: String, field: ReadingInfoImportField, choice: ReadingInfoImportChoice) {
        val current = _importPreview.value
        val key = ReadingInfoImportChoiceKey(fingerprint, field)
        val conflict = current.conflicts.firstOrNull { it.fingerprint == fingerprint } ?: return
        val updatedFieldChoices = when (choice) {
            ReadingInfoImportChoice.Local -> current.choiceByFieldKey + (key to ReadingInfoImportChoice.Local)
            ReadingInfoImportChoice.Imported -> current.choiceByFieldKey - key
            ReadingInfoImportChoice.Custom -> current.choiceByFieldKey
        }
        val topChoice = if (updatedFieldChoices.keys.any { it.fingerprint == fingerprint }) {
            ReadingInfoImportChoice.Custom
        } else {
            ReadingInfoImportChoice.Imported
        }

        _importPreview.value = current.copy(
            choiceByFieldKey = updatedFieldChoices,
            choiceByFingerprint = current.choiceByFingerprint + (fingerprint to topChoice)
        )
    }

    fun setReadingInfoImportMode(mode: ReadingInfoImportMode) {
        val current = _importPreview.value
        if (current.mode == mode) return
        _importPreview.value = current.copy(mode = mode)
    }

    fun getReadingInfoImportPreview(): ReadingInfoImportPreview {
        return _importPreview.value
    }

    fun confirmReadingInfoImport() {
        val preview = _importPreview.value
        val importedBooks = pendingImportBooks
        if (preview.loading || importedBooks.isEmpty()) return
        if (!importInProgress.get() && !importInProgress.compareAndSet(false, true)) {
            Toast.makeText(getApplication(), R.string.failed_to_import_reading_info, Toast.LENGTH_SHORT).show()
            return
        }

        val application = getApplication<Application>()
        _importPreview.value = preview.copy(committing = true)
        val finalBooks = ArrayList<BookInfo>(importedBooks.size)
        for (imported in importedBooks) {
            val fingerprint = imported.fileInfo.fingerprint.orEmpty()
            val choice = preview.choiceByFingerprint[fingerprint] ?: ReadingInfoImportChoice.Imported
            val local = pendingImportLocalByFingerprint[fingerprint]
            val selected = if (choice == ReadingInfoImportChoice.Local && local != null) BookInfo(local) else BookInfo(imported)
            if (local != null) {
                val localLast = local.lastPosition
                val importedLast = imported.lastPosition
                val selectedLast = selected.lastPosition ?: (localLast?.let { Bookmark(it) } ?: importedLast?.let { Bookmark(it) })
                if (selectedLast != null) {
                    val fieldChoices = preview.choiceByFieldKey
                    when (fieldChoices[ReadingInfoImportChoiceKey(fingerprint, ReadingInfoImportField.PercentRead)]) {
                        ReadingInfoImportChoice.Local -> localLast?.let { selectedLast.percent = it.percent }
                        ReadingInfoImportChoice.Imported -> importedLast?.let { selectedLast.percent = it.percent }
                        ReadingInfoImportChoice.Custom,
                        null -> Unit
                    }
                    when (fieldChoices[ReadingInfoImportChoiceKey(fingerprint, ReadingInfoImportField.ReadingTime)]) {
                        ReadingInfoImportChoice.Local -> localLast?.let { selectedLast.readingTime = it.readingTime }
                        ReadingInfoImportChoice.Imported -> importedLast?.let { selectedLast.readingTime = it.readingTime }
                        ReadingInfoImportChoice.Custom,
                        null -> Unit
                    }
                    when (fieldChoices[ReadingInfoImportChoiceKey(fingerprint, ReadingInfoImportField.Title)]) {
                        ReadingInfoImportChoice.Local -> selected.title = local.title
                        ReadingInfoImportChoice.Imported -> selected.title = imported.title
                        ReadingInfoImportChoice.Custom,
                        null -> Unit
                    }
                    when (fieldChoices[ReadingInfoImportChoiceKey(fingerprint, ReadingInfoImportField.Authors)]) {
                        ReadingInfoImportChoice.Local -> local.authors?.let { selected.authors = HashSet(it) }
                        ReadingInfoImportChoice.Imported -> imported.authors?.let { selected.authors = HashSet(it) }
                        ReadingInfoImportChoice.Custom,
                        null -> Unit
                    }
                    when (fieldChoices[ReadingInfoImportChoiceKey(fingerprint, ReadingInfoImportField.ReadingStatus)]) {
                        ReadingInfoImportChoice.Local -> selected.readingStatus = local.readingStatus
                        ReadingInfoImportChoice.Imported -> selected.readingStatus = imported.readingStatus
                        ReadingInfoImportChoice.Custom,
                        null -> Unit
                    }
                    when (fieldChoices[ReadingInfoImportChoiceKey(fingerprint, ReadingInfoImportField.Series)]) {
                        ReadingInfoImportChoice.Local -> selected.series = local.series
                        ReadingInfoImportChoice.Imported -> selected.series = imported.series
                        ReadingInfoImportChoice.Custom,
                        null -> Unit
                    }
                    when (fieldChoices[ReadingInfoImportChoiceKey(fingerprint, ReadingInfoImportField.Rating)]) {
                        ReadingInfoImportChoice.Local -> selected.rating = local.rating
                        ReadingInfoImportChoice.Imported -> selected.rating = imported.rating
                        ReadingInfoImportChoice.Custom,
                        null -> Unit
                    }
                    when (fieldChoices[ReadingInfoImportChoiceKey(fingerprint, ReadingInfoImportField.Bookmarks)]) {
                        ReadingInfoImportChoice.Local -> selected.setBookmarks(local.allBookmarks)
                        ReadingInfoImportChoice.Imported -> selected.setBookmarks(imported.allBookmarks)
                        ReadingInfoImportChoice.Custom,
                        null -> Unit
                    }
                    selected.setLastPosition(selectedLast)
                }
            }
            finalBooks.add(selected)
        }

        viewModelScope.launch {
            try {
                pendingImportSettings?.let { importSettingsJson(it) }
                restoreImportedReadingInfo(
                    finalBooks,
                    pendingImportSessions,
                    importWarnings = emptyList(),
                    mergeMode = preview.mode == ReadingInfoImportMode.Merge
                )
                BackgroundThread.postGUI {
                    _importPreview.value = ReadingInfoImportPreview()
                    pendingImportBooks = emptyList()
                    pendingImportLocalByFingerprint = emptyMap()
                    pendingImportSettings = null
                    pendingImportSessions = emptyList()
                }
            } catch (e: Exception) {
                log.error("confirmReadingInfoImport() failed", e)
                importInProgress.set(false)
                BackgroundThread.postGUI {
                    _importPreview.value = preview.copy(
                        committing = false,
                        loading = false,
                        errorMessage = application.getString(R.string.failed_to_import_reading_info)
                    )
                    Toast.makeText(application, R.string.failed_to_import_reading_info, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun cancelReadingInfoImport() {
        pendingImportSessionToken++
        importInProgress.set(false)
        pendingImportBooks = emptyList()
        pendingImportLocalByFingerprint = emptyMap()
        pendingImportSettings = null
        pendingImportSessions = emptyList()
        _importPreview.value = ReadingInfoImportPreview()
    }

    private fun prepareReadingInfoImport(uri: Uri) {
        if (!importInProgress.compareAndSet(false, true)) {
            Toast.makeText(getApplication(), R.string.failed_to_import_reading_info, Toast.LENGTH_SHORT).show()
            return
        }

        _importPreview.value = ReadingInfoImportPreview(loading = true, mode = ReadingInfoImportMode.Merge)
        val sessionToken = ++pendingImportSessionToken

        viewModelScope.launch {
            try {
                val application = getApplication<Application>()
                val parsed = withContext(Dispatchers.IO) {
                    application.contentResolver.openInputStream(uri)?.use { input ->
                        ReadingInfoBackup.parse(input, MAX_IMPORT_BYTES)
                    }
                } ?: run {
                    importInProgress.set(false)
                    _importPreview.value = ReadingInfoImportPreview()
                    return@launch
                }

                if (parsed.version > ReadingInfoBackup.CURRENT_SCHEMA_VERSION) {
                    log.warn(
                        "Import backup schema version ${parsed.version} is newer than supported ${ReadingInfoBackup.CURRENT_SCHEMA_VERSION}"
                    )
                }

                pendingImportBooks = parsed.books
                pendingImportSettings = parsed.settings
                pendingImportSessions = parsed.sessions

                dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                    override fun run(binder: DBServiceBinder) {
                        binder.loadAllReadingInfo(object : DBService.BooksLoadingCallback {
                            override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                                if (sessionToken != pendingImportSessionToken) return
                                val existingByFingerprint = HashMap<String, MutableList<BookInfo>>()
                                books?.forEach { existing ->
                                    val fp = existing.fileInfo.fingerprint
                                    if (!fp.isNullOrEmpty()) {
                                        existingByFingerprint.getOrPut(fp) { mutableListOf() }.add(existing)
                                    }
                                }

                                val importedCount = parsed.books.size
                                val conflicts = ArrayList<ReadingInfoImportConflict>()
                                val localByFingerprint = HashMap<String, BookInfo>()

                                for (imported in parsed.books) {
                                    val fp = imported.fileInfo.fingerprint.orEmpty()
                                    if (fp.isEmpty()) continue

                                    val localCandidates = existingByFingerprint[fp]
                                    val local = selectBestExistingBook(localCandidates)
                                    if (local != null) {
                                        localByFingerprint[fp] = local
                                        val changes = buildImportChanges(local, imported)
                                        if (changes.isNotEmpty()) {
                                            conflicts.add(
                                                ReadingInfoImportConflict(
                                                    fingerprint = fp,
                                                    displayName = importedDisplayName(application, imported),
                                                    localBook = local,
                                                    importedBook = imported,
                                                    changes = changes
                                                )
                                            )
                                        }
                                    }
                                }

                                pendingImportLocalByFingerprint = localByFingerprint

                                val preview = ReadingInfoImportPreview(
                                    loading = false,
                                    committing = false,
                                    mode = ReadingInfoImportMode.Merge,
                                    conflicts = conflicts.sortedBy { it.displayName.lowercase(Locale.getDefault()) },
                                    choiceByFingerprint = conflicts.associate { it.fingerprint to ReadingInfoImportChoice.Imported },
                                    importedCount = importedCount,
                                    conflictCount = conflicts.size,
                                    settingsIncluded = parsed.settings != null,
                                    historyIncluded = parsed.sessions.isNotEmpty(),
                                    errorMessage = null
                                )

                                BackgroundThread.postGUI {
                                    if (sessionToken != pendingImportSessionToken) return@postGUI
                                    _importPreview.value = preview
                                    if (conflicts.isEmpty()) {
                                        confirmReadingInfoImport()
                                    } else {
                                        importInProgress.set(false)
                                    }
                                }
                            }
                        })
                    }
                })
            } catch (e: Exception) {
                log.error("prepareReadingInfoImport() failed", e)
                importInProgress.set(false)
                BackgroundThread.postGUI {
                    if (sessionToken != pendingImportSessionToken) return@postGUI
                    _importPreview.value = ReadingInfoImportPreview(
                        loading = false,
                        committing = false,
                        mode = ReadingInfoImportMode.Merge,
                        errorMessage = getApplication<Application>().getString(R.string.failed_to_import_reading_info)
                    )
                    Toast.makeText(getApplication(), R.string.failed_to_import_reading_info, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun runImportedReadingInfoImport(
        uri: Uri,
        mergeMode: Boolean,
        onFinished: (() -> Unit)? = null,
    ) {
        if (!importInProgress.compareAndSet(false, true)) {
            Toast.makeText(getApplication(), R.string.failed_to_import_reading_info, Toast.LENGTH_SHORT).show()
            return
        }

        viewModelScope.launch {
            try {
                val application = getApplication<Application>()
                val parsed = withContext(Dispatchers.IO) {
                    application.contentResolver.openInputStream(uri)?.use { input ->
                        ReadingInfoBackup.parse(input, MAX_IMPORT_BYTES)
                    }
                } ?: run {
                    importInProgress.set(false)
                    return@launch
                }

                if (parsed.version > ReadingInfoBackup.CURRENT_SCHEMA_VERSION) {
                    log.warn(
                        "Import backup schema version ${parsed.version} is newer than supported ${ReadingInfoBackup.CURRENT_SCHEMA_VERSION}"
                    )
                }

                parsed.settings?.let { importSettingsJson(it) }
                restoreReadingInfoFromJson(parsed, mergeMode, onFinished)
            } catch (e: Exception) {
                log.error("runImportedReadingInfoImport() failed", e)
                importInProgress.set(false)
                BackgroundThread.postGUI {
                    Toast.makeText(getApplication(), R.string.failed_to_import_reading_info, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun restoreImportedReadingInfo(
        importedBooks: Collection<BookInfo>,
        sessions: List<ReadingInfoBackup.ReadingHistoryEntry>,
        importWarnings: List<String>,
        mergeMode: Boolean
    ) {
        val application = getApplication<Application>()
        if (importedBooks.isEmpty()) {
            BackgroundThread.postGUI {
                Toast.makeText(getApplication(), R.string.reading_info_imported_successfully, Toast.LENGTH_SHORT).show()
                val summary = if (importWarnings.isEmpty()) {
                    application.getString(R.string.import_summary_no_skips)
                } else {
                    buildString {
                        append(application.getString(R.string.import_summary_title))
                        append("\n\n")
                        importWarnings.forEach { warn ->
                            append("- ")
                            append(warn)
                            append('\n')
                        }
                    }.trimEnd()
                }
                _importInfoDialogMessage.value = summary
                _importPreview.value = ReadingInfoImportPreview()
                pendingImportBooks = emptyList()
                pendingImportLocalByFingerprint = emptyMap()
                pendingImportSettings = null
                pendingImportSessions = emptyList()
                importInProgress.set(false)
            }
            return
        }
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.restoreReadingInfo(importedBooks, mergeMode, sessions, object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        BackgroundThread.postGUI {
                            val messageResId = if (result) R.string.reading_info_imported_successfully else R.string.failed_to_import_reading_info
                            Toast.makeText(getApplication(), messageResId, Toast.LENGTH_SHORT).show()

                            val summary = if (importWarnings.isEmpty()) {
                                application.getString(R.string.import_summary_no_skips)
                            } else {
                                buildString {
                                    append(application.getString(R.string.import_summary_title))
                                    append("\n\n")
                                    importWarnings.forEach { warn ->
                                        append("- ")
                                        append(warn)
                                        append('\n')
                                    }
                                }.trimEnd()
                            }
                            _importInfoDialogMessage.value = summary
                            importInProgress.set(false)
                        }
                    }
                })
            }
        })
    }

    private fun selectBestExistingBook(candidates: List<BookInfo>?): BookInfo? {
        if (candidates.isNullOrEmpty()) return null
        return candidates.maxWithOrNull(
            compareBy<BookInfo> {
                it.lastPosition?.readingTime ?: 0L
            }.thenBy {
                it.lastPosition?.percent ?: 0
            }
        ) ?: candidates.first()
    }

    private fun buildImportChanges(local: BookInfo, imported: BookInfo): List<ReadingInfoImportChange> {
        val changes = ArrayList<ReadingInfoImportChange>()

        if (local.title != imported.title) {
            changes.add(ReadingInfoImportChange(R.string.title, local.title.orEmpty(), imported.title.orEmpty(), ReadingInfoImportField.Title))
        }

        val localAuthors = local.authors?.joinToString(", ").orEmpty()
        val importedAuthors = imported.authors?.joinToString(", ").orEmpty()
        if (localAuthors != importedAuthors) {
            changes.add(ReadingInfoImportChange(R.string.authors, localAuthors, importedAuthors, ReadingInfoImportField.Authors))
        }

        if (local.series != imported.series) {
            changes.add(ReadingInfoImportChange(R.string.series, local.series.orEmpty(), imported.series.orEmpty(), ReadingInfoImportField.Series))
        }

        if (local.readingStatus != imported.readingStatus) {
            changes.add(
                ReadingInfoImportChange(
                    R.string.reading_status,
                    readingStatusLabel(local.readingStatus),
                    readingStatusLabel(imported.readingStatus),
                    ReadingInfoImportField.ReadingStatus
                )
            )
        }

        if (local.rating != imported.rating) {
            changes.add(ReadingInfoImportChange(R.string.rating, local.rating.toString(), imported.rating.toString(), ReadingInfoImportField.Rating))
        }

        val localLast = local.lastPosition
        val importedLast = imported.lastPosition
        if (localLast?.percent != importedLast?.percent) {
            changes.add(
                ReadingInfoImportChange(
                    R.string.import_review_percent_read,
                    formatPercent(localLast?.percent),
                    formatPercent(importedLast?.percent),
                    ReadingInfoImportField.PercentRead
                )
            )
        }

        if (localLast?.readingTime != importedLast?.readingTime) {
            changes.add(
                ReadingInfoImportChange(
                    R.string.import_review_reading_time,
                    formatReadingTime(localLast?.readingTime ?: 0L),
                    formatReadingTime(importedLast?.readingTime ?: 0L),
                    ReadingInfoImportField.ReadingTime
                )
            )
        }

        // Not the last position, which is compared above, and not what is only known to one database, like ids
        fun marks(book: BookInfo) = book.allBookmarks.filter { it.type != Bookmark.TYPE_LAST_POSITION }
            .mapTo(HashSet()) { it.uniqueKey to it.commentText.orEmpty() }
        if (marks(local) != marks(imported)) {
            changes.add(
                ReadingInfoImportChange(
                    R.string.action_bookmarks,
                    local.bookmarkCount.toString(),
                    imported.bookmarkCount.toString(),
                    ReadingInfoImportField.Bookmarks
                )
            )
        }

        return changes
    }

    private fun importedDisplayName(application: Application, book: BookInfo): String {
        return book.title
            ?: book.fileInfo.fileName
            ?: application.getString(R.string.untitled)
    }

    private fun readingStatusLabel(status: BookInfo.ReadingStatus): String {
        val app = getApplication<Application>()
        return when (status) {
            BookInfo.ReadingStatus.NONE -> app.getString(R.string.unspecified)
            BookInfo.ReadingStatus.IN_READING -> app.getString(R.string.in_reading)
            BookInfo.ReadingStatus.DONE -> app.getString(R.string.finished_reading)
            BookInfo.ReadingStatus.PLANNED -> app.getString(R.string.planned)
        }
    }

    private fun formatBookmarkSummary(lastPosition: Bookmark?, bookmarkCount: Int): String {
        val last = lastPosition?.let { bm ->
            val percent = formatPercent(bm.percent)
            val time = formatReadingTime(bm.readingTime)
            if (time.isEmpty()) percent else "$percent, $time"
        }.orEmpty()
        return if (last.isNotEmpty()) {
            "$last ($bookmarkCount bookmarks)"
        } else {
            "$bookmarkCount bookmarks"
        }
    }

    private fun formatPercent(percent: Int?): String {
        if (percent == null) return getApplication<Application>().getString(R.string.import_review_empty_value)
        return String.format(Locale.getDefault(), "%.2f%%", (percent / 100f).coerceAtLeast(0f))
    }

    private fun formatReadingTime(readingTimeMillis: Long): String {
        if (readingTimeMillis <= 0L) return ""
        var totalSeconds = readingTimeMillis / 1000L
        val hours = totalSeconds / 3600L
        totalSeconds %= 3600L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return buildString {
            if (hours > 0) append("${hours}h ")
            if (minutes > 0 || hours > 0) append("${minutes}m ")
            if (seconds > 0 || (hours == 0L && minutes == 0L)) append("${seconds}s")
        }.trim()
    }

    fun dismissImportInfoDialog() {
        _importInfoDialogMessage.value = null
    }

    private fun readingStatusRank(status: BookInfo.ReadingStatus): Int {
        return when (status) {
            BookInfo.ReadingStatus.NONE -> 0
            BookInfo.ReadingStatus.PLANNED -> 1
            BookInfo.ReadingStatus.IN_READING -> 2
            BookInfo.ReadingStatus.DONE -> 3
        }
    }

    fun clearCoverCache(onSuccess: () -> Unit) {
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.clearAllBookCovers(object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        BackgroundThread.postGUI {
                            if (result) {
                                BookCoverManager.clearMemoryCache()
                                BookLooks.clear()
                                Toast.makeText(getApplication(), R.string.cover_cache_cleared, Toast.LENGTH_SHORT).show()
                                onSuccess()
                            } else {
                                Toast.makeText(getApplication(), R.string.cover_cache_clear_failed, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                })
            }
        })
    }

    fun clearOverviewCache(onSuccess: () -> Unit) {
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.clearOverviewCache(object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        BackgroundThread.postGUI {
                            if (result) {
                                clearBookOverviewMemoryCache()
                                Toast.makeText(getApplication(), R.string.overview_cache_cleared, Toast.LENGTH_SHORT).show()
                                onSuccess()
                            } else {
                                Toast.makeText(getApplication(), R.string.overview_cache_clear_failed, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                })
            }
        })
    }

    fun clearOverviewPaletteCache(onSuccess: () -> Unit) {
        clearOverviewPaletteCache()
        Toast.makeText(getApplication(), R.string.overview_palette_cache_cleared, Toast.LENGTH_SHORT).show()
        onSuccess()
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
                    binder.registerProgressCallback(object : LibraryProcessingBinder.ProcessingProgressCallback {
                        override fun onStarted() {}
                        override fun onItemProcessing(item: String) {}
                        override fun onItemProcessed(item: String, status: LibraryProcessingBinder.ItemStatus) {}
                        override fun onProgress(percent: Int, addedCount: Int, skippedCount: Int, totalFiles: Int) {}

                        override fun onError(errorStatus: LibraryProcessingBinder.ErrorStatus) {
                            isFailed = errorStatus != LibraryProcessingBinder.ErrorStatus.None
                            // Something else is running, and this search has not even begun
                            if (errorStatus == LibraryProcessingBinder.ErrorStatus.Busy) finish(false)
                        }

                        override fun onDone() {
                            binder.unregisterProgressCallback()
                            finish(!isFailed)
                        }
                    }, Handler(Looper.getMainLooper()))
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
            if (startSync)
                requestSync(true)
            BackgroundThread.postGUI {
                Toast.makeText(getApplication(), R.string.sync_folder_setup_successful, Toast.LENGTH_SHORT).show()
            }
            return true
        } else {
            BackgroundThread.postGUI {
                Toast.makeText(getApplication(), R.string.failed_to_setup_sync_folder, Toast.LENGTH_LONG).show()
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
            try {
                val syncDirUri = Uri.parse(syncDirUriString)
                val root = DocumentFile.fromTreeUri(context, syncDirUri) ?: return@withContext 0
                val filesDir = root.findFile("files") ?: root.createDirectory("files") ?: return@withContext 0
                // The files keep their place below the folder for books
                val sourceFiles = File(sourceRoot, "files")
                var copiedCount = 0

                for (source in files) {
                    if (!source.exists() || !source.isFile) continue
                    val fileName = source.name.takeIf { it.isNotBlank() } ?: continue
                    val relativePath = runCatching { source.relativeTo(sourceFiles).path }.getOrNull().orEmpty()
                    val relativeParts = relativePath.split(File.separatorChar).filter { it.isNotBlank() }
                    var destinationDir = filesDir
                    for (part in relativeParts.dropLast(1)) {
                        destinationDir = destinationDir.findFile(part) ?: destinationDir.createDirectory(part) ?: destinationDir
                    }
                    val destination = destinationDir.createFile("application/octet-stream", fileName) ?: continue
                    source.inputStream().use { input ->
                        context.contentResolver.openOutputStream(destination.uri)?.use { output ->
                            Utils.copyStreamData(input, output)
                            copiedCount++
                        }
                    }
                }

                copiedCount
            } catch (e: Exception) {
                log.error("importLegacyBooksIntoSyncFolder() failed", e)
                0
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        syncObserver?.stopWatching()
        syncPollJob?.cancel()
        syncMonitorJob?.cancel()
        dbServiceAccessor.unbind()
        ttsControlServiceAccessor.unbind()
        libraryProcessingAccessor.unbind()
        audiobooksRepository.close()
    }
}
