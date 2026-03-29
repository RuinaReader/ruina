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
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.*
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.tts.OnTTSCreatedListener
import org.eu.nl.syu.yareader.tts.TTSControlBinder
import org.eu.nl.syu.yareader.tts.TTSControlService
import org.eu.nl.syu.yareader.tts.TTSControlServiceAccessor
import org.json.JSONArray
import org.json.JSONObject
import androidx.work.*
import java.io.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val log = SRLog.create("settings.viewmodel")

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

    private val dbServiceAccessor = DBServiceAccessor(application)
    private val ttsControlServiceAccessor = TTSControlServiceAccessor(application)
    private val libraryProcessingAccessor = LibraryProcessingAccessor(application)
    private var ttsBinder: TTSControlBinder? = null

    init {
        loadSettings()
        dbServiceAccessor.bind()
        ttsControlServiceAccessor.bind(object : TTSControlServiceAccessor.Callback {
            override fun run(ttsbinder: TTSControlBinder) {
                ttsBinder = ttsbinder
                initTTS()
            }
        })
        libraryProcessingAccessor.bind()
        loadFontFamilies()
        scheduleAutoBackup()
        
        // Auto import on start if configured
        if (_properties.value.getBool(PropNames.App.SYNC_AUTO_IMPORT, false)) {
            syncNow()
        }
    }

    private fun loadSettings() {
        val appPrefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        val props = SRProperties()
        props.putAll(appPrefs.all)
        _properties.value = props
    }

    fun refreshSettings() {
        loadSettings()
    }

    fun setSetting(name: String, value: String) {
        val current = _properties.value
        if (current.getProperty(name) == value) return
        
        val newProps = SRProperties(current)
        newProps.setProperty(name, value)
        _properties.value = newProps
        saveSettings(newProps)

        if (name == PropNames.App.SYNC_BACKUP_FREQUENCY) {
            scheduleAutoBackup()
        }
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
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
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
                val folders = listOf("files", "removed", "backup", "autobackup", "images")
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

    // --- TTS Logic ---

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

    private fun loadFontFamilies() {
        viewModelScope.launch {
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

    // --- Backup & Restore Logic ---

    fun exportReadingInfo(uri: Uri) {
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadAllReadingInfo(object : DBService.BooksLoadingCallback {
                    override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                        if (books != null) {
                            try {
                                val jsonArray = JSONArray()
                                for (book in books) {
                                    val bookJson = JSONObject()
                                    bookJson.put("fingerprint", book.fileInfo.fingerprint)
                                    bookJson.put("fileName", book.fileInfo.fileName)
                                    bookJson.put("title", book.title)
                                    bookJson.put("authors", book.authors?.joinToString("|"))
                                    bookJson.put("status", book.readingStatus.ordinal)
                                    bookJson.put("rating", book.rating)

                                    val bookmarksArray = JSONArray()
                                    for (bm in book.allBookmarks) {
                                        val bmJson = JSONObject()
                                        bmJson.put("type", bm.type)
                                        bmJson.put("percent", bm.percent)
                                        bmJson.put("timeStamp", bm.timeStamp)
                                        bmJson.put("startPos", bm.startPos)
                                        bmJson.put("endPos", bm.endPos)
                                        bmJson.put("titleText", bm.titleText)
                                        bmJson.put("posText", bm.posText)
                                        bmJson.put("commentText", bm.commentText)
                                        bmJson.put("readingTime", bm.readingTime)
                                        bookmarksArray.put(bmJson)
                                    }
                                    bookJson.put("bookmarks", bookmarksArray)
                                    jsonArray.put(bookJson)
                                }

                                    val settingsJson = exportSettingsJson()

                                    val rootJson = JSONObject()
                                    rootJson.put("books", jsonArray)
                                    rootJson.put("settings", settingsJson)

                                    val outputString = rootJson.toString(2)

                                    val application = getApplication<Application>()
                                    application.contentResolver.openOutputStream(uri)?.use { os ->
                                        BufferedWriter(OutputStreamWriter(os)).use { writer ->
                                            writer.write(outputString)
                                        }
                                    }

                                    // Also copy to sync directory if configured
                                    val syncDirUriString = _properties.value.getProperty(PropNames.App.SYNC_DIR, "")
                                    if (syncDirUriString.isNotEmpty()) {
                                        val syncDirUri = Uri.parse(syncDirUriString)
                                        val root = DocumentFile.fromTreeUri(application, syncDirUri)
                                        val backupDir = root?.findFile("backup")
                                        if (backupDir != null && backupDir.isDirectory) {
                                            val fileName = "manual-backup-${SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US).format(Date())}.json"
                                            val file = backupDir.createFile("application/json", fileName)
                                            if (file != null) {
                                                application.contentResolver.openOutputStream(file.uri)?.use { os ->
                                                    BufferedWriter(OutputStreamWriter(os)).use { writer ->
                                                        writer.write(outputString)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    BackgroundThread.postGUI {
                                        Toast.makeText(application, R.string.reading_info_exported_successfully, Toast.LENGTH_SHORT).show()
                                    }
                            } catch (e: Exception) {
                                BackgroundThread.postGUI {
                                    Toast.makeText(getApplication(), R.string.failed_to_export_reading_info, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                })
            }
        })
    }

    private fun exportSettingsJson(): JSONObject {
        val appPrefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        val settingsJson = JSONObject()
        for ((key, value) in appPrefs.all) {
            settingsJson.put(key, value)
        }
        return settingsJson
    }

    private fun importSettingsJson(settingsJson: JSONObject) {
        val appPrefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        val editor = appPrefs.edit()
        for (key in settingsJson.keys()) {
            val value = settingsJson.get(key)
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putString(key, value.toString())
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                else -> editor.putString(key, value.toString())
            }
        }
        editor.apply()
        loadSettings()
    }

    fun importReadingInfo(uri: Uri, mergeMode: Boolean = true) {
        viewModelScope.launch {
            try {
                val jsonString = getApplication<Application>().contentResolver.openInputStream(uri)?.use { `is` ->
                    BufferedReader(InputStreamReader(`is`)).readText()
                } ?: return@launch

                // Support both old format (JSONArray root) and new format (JSONObject with "books" key)
                val booksArray: JSONArray
                val importedSettings: JSONObject?

                val trimmed = jsonString.trim()
                if (trimmed.startsWith("{")) {
                    val rootJson = JSONObject(trimmed)
                    booksArray = rootJson.getJSONArray("books")
                    importedSettings = rootJson.optJSONObject("settings")
                } else {
                    booksArray = JSONArray(trimmed)
                    importedSettings = null
                }

                if (importedSettings != null) {
                    importSettingsJson(importedSettings)
                }

                val importedBooks = ArrayList<BookInfo>()
                val importWarnings = ArrayList<String>()
                for (i in 0 until booksArray.length()) {
                    val bookJson = booksArray.getJSONObject(i)
                    val book = BookInfo()
                    book.fileInfo.fingerprint = bookJson.optString("fingerprint")
                    book.title = bookJson.optString("title")
                    val fileName = bookJson.optString("fileName")
                    book.fileInfo.fileName = fileName
                    book.format = DocumentFormat.byExtension(fileName) ?: DocumentFormat.NONE
                    val authors = bookJson.optString("authors")
                    if (authors.isNotEmpty()) {
                        book.authors = authors.split("|").toHashSet()
                    }
                    book.readingStatus = BookInfo.ReadingStatus.byOrdinal(bookJson.optInt("status", 0))
                    book.rating = bookJson.optInt("rating", 0)

                    val bookmarksArray = bookJson.optJSONArray("bookmarks")
                    if (bookmarksArray != null) {
                        val bookmarks = ArrayList<Bookmark>()
                        for (j in 0 until bookmarksArray.length()) {
                            val bmJson = bookmarksArray.getJSONObject(j)
                            val bm = Bookmark()
                            bm.type = bmJson.optInt("type")
                            bm.percent = bmJson.optInt("percent")
                            bm.timeStamp = bmJson.optLong("timeStamp")
                            bm.startPos = bmJson.optString("startPos")
                            bm.endPos = bmJson.optString("endPos")
                            bm.titleText = bmJson.optString("titleText")
                            bm.posText = bmJson.optString("posText")
                            bm.setCommentText(bmJson.optString("commentText"))
                            bm.readingTime = bmJson.optLong("readingTime")
                            bookmarks.add(bm)
                        }
                        book.setBookmarks(bookmarks)
                    }
                    importedBooks.add(book)
                }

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
                                        ?: getApplication<Application>().getString(R.string.untitled)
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
                                        compareBy<BookInfo> {
                                            it.lastPosition?.readingTime ?: 0L
                                        }.thenBy {
                                            it.lastPosition?.percent ?: 0
                                        }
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
                                            if (bm.startPos.isNullOrEmpty()) {
                                                bm.startPos = ""
                                            }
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

                                binder.restoreReadingInfo(mergedBooks, mergeMode, object : DBService.BooleanResultCallback {
                                    override fun onResult(result: Boolean) {
                                        BackgroundThread.postGUI {
                                            val messageResId = if (result) R.string.reading_info_imported_successfully else R.string.failed_to_import_reading_info
                                            Toast.makeText(getApplication(), messageResId, Toast.LENGTH_SHORT).show()

                                            val summary = if (importWarnings.isEmpty()) {
                                                getApplication<Application>().getString(R.string.import_summary_no_skips)
                                            } else {
                                                buildString {
                                                    append(getApplication<Application>().getString(R.string.import_summary_title))
                                                    append("\n\n")
                                                    importWarnings.forEach { warn ->
                                                        append("- ")
                                                        append(warn)
                                                        append('\n')
                                                    }
                                                }.trimEnd()
                                            }
                                            _importInfoDialogMessage.value = summary
                                        }
                                    }
                                })
                            }
                        })
                    }
                })
            } catch (e: Exception) {
                BackgroundThread.postGUI {
                    Toast.makeText(getApplication(), R.string.failed_to_import_reading_info, Toast.LENGTH_LONG).show()
                }
            }
        }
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

    fun syncNow(forceImport: Boolean = false) {
        val syncDirUriString = _properties.value.getProperty(PropNames.App.SYNC_DIR, "")
        if (syncDirUriString.isNotEmpty()) {
            try {
                val syncDirUri = Uri.parse(syncDirUriString)
                val root = DocumentFile.fromTreeUri(getApplication(), syncDirUri)
                val filesDir = root?.findFile("files")
                if (filesDir != null && filesDir.isDirectory) {
                    libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                        override fun run(binder: LibraryProcessingBinder) {
                            binder.indexFolderUri(filesDir.uri, forceImport)
                        }
                    })
                } else {
                    log.error("Sync directory 'files' folder not found")
                }
            } catch (e: Exception) {
                log.error("Failed to start sync: $e")
            }
        }
    }

    fun setupSyncFolder(uri: Uri) {
        val root = DocumentFile.fromTreeUri(getApplication(), uri) ?: return
        if (!root.isDirectory) return
        
        val files = root.findFile("files") ?: root.createDirectory("files")
        val removed = root.findFile("removed") ?: root.createDirectory("removed")
        val backup = root.findFile("backup") ?: root.createDirectory("backup")
        
        if (files != null && removed != null && backup != null) {
            setSetting(PropNames.App.SYNC_DIR, uri.toString())
            BackgroundThread.postGUI {
                Toast.makeText(getApplication(), R.string.sync_folder_setup_successful, Toast.LENGTH_SHORT).show()
            }
        } else {
            BackgroundThread.postGUI {
                Toast.makeText(getApplication(), R.string.failed_to_setup_sync_folder, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        dbServiceAccessor.unbind()
        ttsControlServiceAccessor.unbind()
        libraryProcessingAccessor.unbind()
    }
}
