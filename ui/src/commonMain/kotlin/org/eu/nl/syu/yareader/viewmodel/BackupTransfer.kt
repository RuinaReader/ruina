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

package org.eu.nl.syu.yareader.viewmodel

import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.backup.Backup
import org.eu.nl.syu.yareader.backup.BackupContents
import org.eu.nl.syu.yareader.backup.BackupFile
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
import org.eu.nl.syu.yareader.backup.RestorableBooks
import org.eu.nl.syu.yareader.backup.furthest
import org.eu.nl.syu.yareader.backup.keepFurther
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitLoadAllReadingInfo
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

/** The files of backups. An address is what the dialogs of the system return. */
interface BackupFiles {
    /** Where an export goes if the user doesn't choose, for the user to read. */
    val defaultDestination: String

    fun nameOf(address: String): String

    /**
     * Takes a while.
     *
     * @param destination null for the default
     * @return where it is now, for the user to read; null if that didn't work
     */
    fun write(contents: BackupContents, destination: String?, options: ReadingInfoExportOptions): String?

    @Throws(IOException::class)
    fun open(address: String): InputStream?

    /** Says it in passing. */
    fun say(text: String, isLong: Boolean)
}

/**
 * Exports backups and takes them over, and knows what the user has chosen for that.
 *
 * @param onRestored the settings may be other ones now
 */
class BackupTransfer(
    private val scope: CoroutineScope,
    private val backup: Backup,
    private val library: LibraryAccess,
    val files: BackupFiles,
    private val onRestored: () -> Unit
) {
    private val importInProgress = AtomicBoolean(false)

    private val _summary = MutableStateFlow<String?>(null)

    /** What there is to say after an import. */
    val summary: StateFlow<String?> = _summary.asStateFlow()

    private val _importPreview = MutableStateFlow(ReadingInfoImportPreview())
    val importPreview: StateFlow<ReadingInfoImportPreview> = _importPreview.asStateFlow()

    private val _exportState = MutableStateFlow(ReadingInfoExportState())
    val exportState: StateFlow<ReadingInfoExportState> = _exportState.asStateFlow()

    private var pendingImport: BackupContents? = null
    private var pendingImportLocalByFingerprint: Map<String, BookInfo> = emptyMap()
    private var pendingImportSessionToken = 0L

    fun export(destination: String?, options: ReadingInfoExportOptions) {
        _exportState.value = ReadingInfoExportState(inProgress = true)
        scope.launch {
            try {
                val contents = backup.make()
                if (contents.books.isEmpty()) {
                    _exportState.value = ReadingInfoExportState(
                        errorMessage = textOf(Res.string.no_reading_info_to_export)
                    )
                    return@launch
                }

                val written = withContext(Dispatchers.IO) { files.write(contents, destination, options) } ?: throw IOException("Failed to write export file")

                _exportState.value = ReadingInfoExportState(success = true, destinationLabel = written)
            } catch (e: Exception) {
                log.error("export() failed", e)
                _exportState.value = ReadingInfoExportState(
                    errorMessage = textOf(Res.string.failed_to_export_reading_info)
                )
            }
        }
    }

    fun resetExport() {
        _exportState.value = ReadingInfoExportState()
    }

    fun exportFileName(compressed: Boolean): String = BackupFileNames.fileName(false, compressed)

    private suspend fun restore(contents: BackupContents, mergeMode: Boolean, notes: List<String> = emptyList()) {
        val isDone = backup.restore(contents, mergeMode)
        onRestored()
        val message = if (isDone) Res.string.reading_info_imported_successfully else Res.string.failed_to_import_reading_info
        files.say(textOf(message), isLong = false)
        _summary.value = if (notes.isEmpty()) {
            textOf(Res.string.import_summary_no_skips)
        } else {
            notes.joinToString("\n", textOf(Res.string.import_summary_title) + "\n\n") { "- $it" }
        }
    }

    /** What is said about books that aren't restored as they are in the backup. */
    private fun notesAbout(result: RestorableBooks): List<String> {
        fun name(book: BookInfo) = book.fileInfo.fileName ?: book.title ?: textOf(Res.string.untitled)
        return result.unknown.map { "${name(it)}: skipped (missing fingerprint)" } + result.kept.map { (book, fields) ->
            "${name(book)}: " + fields.joinToString { field ->
                when (field) {
                    ReadingInfoImportField.ReadingTime -> "reading time kept local"
                    ReadingInfoImportField.PercentRead -> "position kept local"
                    ReadingInfoImportField.Rating -> "rating kept local"
                    else -> "status kept local"
                }
            }
        }
    }

    fun choose(fingerprint: String, choice: ReadingInfoImportChoice) {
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

    fun choose(choice: ReadingInfoImportChoice) {
        val current = _importPreview.value
        if (current.choiceByFingerprint.isEmpty()) return
        _importPreview.value = when (choice) {
            ReadingInfoImportChoice.Local -> {
                val allLocal = current.choiceByFieldKey + current.conflicts.flatMap { conflict ->
                    conflict.changes.mapNotNull { change ->
                        change.field.let { ReadingInfoImportChoiceKey(conflict.fingerprint, it) to ReadingInfoImportChoice.Local }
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

    fun choose(fingerprint: String, field: ReadingInfoImportField, choice: ReadingInfoImportChoice) {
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

    fun setMode(mode: ReadingInfoImportMode) {
        val current = _importPreview.value
        if (current.mode == mode) return
        _importPreview.value = current.copy(mode = mode)
    }

    fun confirmImport() {
        val preview = _importPreview.value
        val contents = pendingImport ?: return
        val importedBooks = contents.books
        if (preview.loading) return
        if (!importInProgress.get() && !importInProgress.compareAndSet(false, true)) {
            files.say(textOf(Res.string.failed_to_import_reading_info), isLong = false)
            return
        }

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

        scope.launch {
            try {
                restore(
                    BackupContents(finalBooks, contents.sessions, contents.settings, contents.seriesIcons),
                    mergeMode = preview.mode == ReadingInfoImportMode.Merge
                )
                _importPreview.value = ReadingInfoImportPreview()
                forgetPendingImport()
                importInProgress.set(false)
            } catch (e: Exception) {
                log.error("confirmImport() failed", e)
                importInProgress.set(false)
                BackgroundThread.postGUI {
                    _importPreview.value = preview.copy(
                        committing = false,
                        loading = false,
                        errorMessage = textOf(Res.string.failed_to_import_reading_info)
                    )
                    files.say(textOf(Res.string.failed_to_import_reading_info), isLong = true)
                }
            }
        }
    }

    fun cancelImport() {
        pendingImportSessionToken++
        importInProgress.set(false)
        forgetPendingImport()
        _importPreview.value = ReadingInfoImportPreview()
    }

    private fun forgetPendingImport() {
        pendingImport = null
        pendingImportLocalByFingerprint = emptyMap()
    }

    /** Shows first what it would change. */
    fun import(address: String) {
        if (!importInProgress.compareAndSet(false, true)) {
            files.say(textOf(Res.string.failed_to_import_reading_info), isLong = false)
            return
        }

        _importPreview.value = ReadingInfoImportPreview(loading = true, mode = ReadingInfoImportMode.Merge)
        val sessionToken = ++pendingImportSessionToken

        scope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    files.open(address)?.use { BackupFile.read(it) }
                } ?: run {
                    importInProgress.set(false)
                    _importPreview.value = ReadingInfoImportPreview()
                    return@launch
                }

                if (parsed.version > BackupFile.VERSION) log.warn("the backup is from a newer app, version ${parsed.version}")

                pendingImport = parsed

                library.withLibrary { binder ->
                    binder.loadAllReadingInfo { books ->
                        if (sessionToken != pendingImportSessionToken) return@loadAllReadingInfo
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
                            val local = localCandidates?.let(::furthest)
                            if (local != null) {
                                localByFingerprint[fp] = local
                                val changes = buildImportChanges(local, imported)
                                if (changes.isNotEmpty()) {
                                    conflicts.add(
                                        ReadingInfoImportConflict(
                                            fingerprint = fp,
                                            displayName = importedDisplayName(imported),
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
                                confirmImport()
                            } else {
                                importInProgress.set(false)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                log.error("import() failed", e)
                importInProgress.set(false)
                BackgroundThread.postGUI {
                    if (sessionToken != pendingImportSessionToken) return@postGUI
                    _importPreview.value = ReadingInfoImportPreview(
                        loading = false,
                        committing = false,
                        mode = ReadingInfoImportMode.Merge,
                        errorMessage = textOf(Res.string.failed_to_import_reading_info)
                    )
                    files.say(textOf(Res.string.failed_to_import_reading_info), isLong = true)
                }
            }
        }
    }

    /** Without asking. What was read further here stays. */
    fun restore(address: String, onFinished: (() -> Unit)? = null) {
        if (!importInProgress.compareAndSet(false, true)) {
            files.say(textOf(Res.string.failed_to_import_reading_info), isLong = false)
            return
        }

        scope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    files.open(address)?.use { BackupFile.read(it) }
                } ?: run {
                    importInProgress.set(false)
                    return@launch
                }

                if (parsed.version > BackupFile.VERSION) log.warn("the backup is from a newer app, version ${parsed.version}")

                val books = keepFurther(parsed.books, library.awaitLoadAllReadingInfo())
                restore(BackupContents(books.books, parsed.sessions, parsed.settings, parsed.seriesIcons), mergeMode = false, notesAbout(books))
                importInProgress.set(false)
                onFinished?.invoke()
            } catch (e: Exception) {
                log.error("restore() failed", e)
                importInProgress.set(false)
                BackgroundThread.postGUI {
                    files.say(textOf(Res.string.failed_to_import_reading_info), isLong = true)
                }
            }
        }
    }

    private fun buildImportChanges(local: BookInfo, imported: BookInfo): List<ReadingInfoImportChange> {
        val changes = ArrayList<ReadingInfoImportChange>()

        if (local.title != imported.title) {
            changes.add(ReadingInfoImportChange(local.title.orEmpty(), imported.title.orEmpty(), ReadingInfoImportField.Title))
        }

        val localAuthors = local.authors?.joinToString(", ").orEmpty()
        val importedAuthors = imported.authors?.joinToString(", ").orEmpty()
        if (localAuthors != importedAuthors) {
            changes.add(ReadingInfoImportChange(localAuthors, importedAuthors, ReadingInfoImportField.Authors))
        }

        if (local.series != imported.series) {
            changes.add(ReadingInfoImportChange(local.series.orEmpty(), imported.series.orEmpty(), ReadingInfoImportField.Series))
        }

        if (local.readingStatus != imported.readingStatus) {
            changes.add(
                ReadingInfoImportChange(
                    readingStatusLabel(local.readingStatus),
                    readingStatusLabel(imported.readingStatus),
                    ReadingInfoImportField.ReadingStatus
                )
            )
        }

        if (local.rating != imported.rating) {
            changes.add(ReadingInfoImportChange(local.rating.toString(), imported.rating.toString(), ReadingInfoImportField.Rating))
        }

        val localLast = local.lastPosition
        val importedLast = imported.lastPosition
        if (localLast?.percent != importedLast?.percent) {
            changes.add(
                ReadingInfoImportChange(
                    formatPercent(localLast?.percent),
                    formatPercent(importedLast?.percent),
                    ReadingInfoImportField.PercentRead
                )
            )
        }

        if (localLast?.readingTime != importedLast?.readingTime) {
            changes.add(
                ReadingInfoImportChange(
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
                    local.bookmarkCount.toString(),
                    imported.bookmarkCount.toString(),
                    ReadingInfoImportField.Bookmarks
                )
            )
        }

        return changes
    }

    private fun importedDisplayName(book: BookInfo): String {
        return book.title
            ?: book.fileInfo.fileName
            ?: textOf(Res.string.untitled)
    }

    private fun readingStatusLabel(status: BookInfo.ReadingStatus): String {
        return when (status) {
            BookInfo.ReadingStatus.NONE -> textOf(Res.string.unspecified)
            BookInfo.ReadingStatus.IN_READING -> textOf(Res.string.in_reading)
            BookInfo.ReadingStatus.DONE -> textOf(Res.string.finished_reading)
            BookInfo.ReadingStatus.PLANNED -> textOf(Res.string.planned)
        }
    }

    private fun formatPercent(percent: Int?): String {
        if (percent == null) return textOf(Res.string.import_review_empty_value)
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

    fun dismissSummary() {
        _summary.value = null
    }

    private companion object {
        val log = SRLog.create("backups")
    }
}
