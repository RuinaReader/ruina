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

package org.eu.nl.syu.yareader.backup

import java.io.File
import java.io.IOException
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitGlobalReadingHistory
import org.eu.nl.syu.yareader.db.awaitLoadAllReadingInfo
import org.eu.nl.syu.yareader.db.awaitLoadSeriesIcons
import org.eu.nl.syu.yareader.db.awaitLoadSeriesPicture
import org.eu.nl.syu.yareader.db.awaitRestoreReadingInfo
import org.eu.nl.syu.yareader.db.awaitSaveSeriesIcon
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.normalizeSeriesName
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.sync.DeviceSync

/**
 * Makes backups of the library and restores them.
 *
 * @param pendingFile where icons of series are kept until their books are in the library
 */
class Backup(
    private val library: LibraryAccess,
    private val settings: KeyValueStore,
    private val device: BackupDevice,
    private val sync: DeviceSync,
    private val pendingFile: File,
) {
    /** Stands in the names of the automatic backups: devices with the same folder must not delete those of each other. */
    suspend fun deviceMark(): String = sync.ownId().take(MARK_LENGTH)

    /** All that a backup can contain. What of it gets into a file is decided when that is written. */
    suspend fun make(): BackupContents {
        val books = library.awaitLoadAllReadingInfo()
        val fingerprints = books.mapNotNull { book -> book.fileInfo.fingerprint?.ifBlank { null }?.let { book.id to it } }.toMap()
        val sessions = library.awaitGlobalReadingHistory().mapNotNull { session ->
            fingerprints[session.bookId]?.let { ReadingHistoryEntry(it, session.startTime, session.duration, session.words, session.wordsTime) }
        }
        return BackupContents(books, sessions, BackupSettings.of(settings, device), seriesIcons())
    }

    /**
     * Takes over everything from [contents], as one change: no exchange with other devices sees half of it.
     *
     * @param mergeMode bookmarks that aren't in the backup stay
     * @return false if the books could not be saved. Then nothing else has been changed either
     */
    suspend fun restore(contents: BackupContents, mergeMode: Boolean): Boolean = withContext(TaskQueues.main.asDispatcher()) {
        sync.holdingAll {
            // While the library is held, the work itself doesn't have to be on the main thread
            withContext(Dispatchers.IO) {
                if (contents.books.isNotEmpty() && !library.awaitRestoreReadingInfo(contents.books, contents.sessions, mergeMode)) return@withContext false
                contents.settings?.let { settings.change(it.changesFor(device)) }
                pendingLock.withLock { addIcons(contents.seriesIcons + readPending()) }
                true
            }
        }
    }

    /** After books were added: some of them may belong to a series whose icon has waited for them. */
    suspend fun addPendingIcons() = pendingLock.withLock {
        val pending = readPending()
        if (pending.isEmpty()) return@withLock
        withContext(TaskQueues.main.asDispatcher()) { sync.holdingAll { withContext(Dispatchers.IO) { addIcons(pending) } } }
    }

    private suspend fun allBooks(): List<BookInfo> = library.awaitBookList(BooksSorting(), BookFilters()).toList()

    /** The later choices first, as long as there is room for their pictures. */
    private suspend fun seriesIcons(): List<SeriesIconEntry> {
        val icons = library.awaitLoadSeriesIcons() ?: return emptyList<SeriesIconEntry>().also { log.error("the icons of series are not in the backup") }
        val pending = pendingLock.withLock { readPending() }
        if (icons.isEmpty() && pending.isEmpty()) return emptyList()
        val books = allBooks()
        val fingerprints = books.associate { it.id to it.fileInfo.fingerprint?.ifEmpty { null } }
        val series = books.groupBy { normalizeSeriesName(it.series) }
        var room = MAX_PICTURES_SIZE
        fun hasRoomFor(size: Int, name: String): Boolean {
            if (size > room) return false.also { log.warn("no room for the picture of '$name'") }
            room -= size
            return true
        }
        val here = icons.entries.sortedByDescending { it.value.changed }.mapNotNull { (name, icon) ->
            val entry = SeriesIconEntry(name, icon.changed, series[name].orEmpty().mapNotNull { fingerprints[it.id] })
            when {
                icon.isDefault -> entry
                icon.isPicture -> library.awaitLoadSeriesPicture(name)?.takeIf { hasRoomFor(it.size, name) }?.let { entry.copy(picture = Base64.encode(it)) }
                else -> fingerprints[icon.bookId]?.let { entry.copy(cover = it) }
            }
        }
        val names = here.mapTo(HashSet()) { it.name }
        return here + pending.filter { it.name !in names && hasRoomFor(it.picture.orEmpty().length / 4 * 3, it.name) }
    }

    /** What can't be used yet is remembered. Call it with [pendingLock], and while the library is held. */
    private suspend fun addIcons(entries: List<SeriesIconEntry>) {
        if (entries.isEmpty()) return
        val here = library.awaitLoadSeriesIcons() ?: return writePending(entries)
        // The database doesn't know those yet that came from other devices without their book or picture
        val fromOthers = sync.iconChoices()
        val books = allBooks()
        val chosen = here.mapValues { it.value.changed }.toMutableMap()
        val pending = ArrayList<SeriesIconEntry>()
        for (entry in latest(entries)) {
            val name = seriesOf(entry, books)
            if (name == null) {
                pending += entry
                continue
            }
            // An old backup must not replace what was chosen since
            if (maxOf(chosen[name] ?: Long.MIN_VALUE, fromOthers[name] ?: Long.MIN_VALUE) >= entry.changed) continue
            val cover = entry.cover?.let { wanted -> books.firstOrNull { it.fileInfo.fingerprint == wanted }?.id }
            val picture = entry.picture?.let(::decode)
            when {
                entry.cover != null && cover == null -> pending += entry
                entry.picture != null && picture == null -> log.warn("the picture of '$name' is damaged")
                library.awaitSaveSeriesIcon(name, cover, picture, entry.changed) -> chosen[name] = entry.changed
                else -> pending += entry
            }
        }
        writePending(pending)
        log.info("${entries.size} icons of series, ${pending.size} wait for their books")
    }

    /** The series that an icon belongs to now, null if it isn't here. */
    private fun seriesOf(entry: SeriesIconEntry, books: List<BookInfo>): String? {
        val name = normalizeSeriesName(entry.name)
        if (name.isEmpty() || books.any { normalizeSeriesName(it.series) == name }) return name.ifEmpty { null }
        // It may have another name now: then its books are together in one that has hardly any others
        val known = entry.books.toSet()
        val now = books.filter { it.fileInfo.fingerprint in known }.map { normalizeSeriesName(it.series) }.distinct().singleOrNull()?.ifEmpty { null } ?: return null
        val inSeries = books.filter { normalizeSeriesName(it.series) == now }
        return now.takeIf { inSeries.count { it.fileInfo.fingerprint in known } * 2 > inSeries.size }
    }

    private fun decode(picture: String): ByteArray? = try {
        Base64.decode(picture).takeIf { it.isNotEmpty() && it.size <= MAX_PICTURE_SIZE }
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun latest(entries: List<SeriesIconEntry>) =
        entries.groupBy { normalizeSeriesName(it.name) }.values.map { same -> same.maxBy { it.changed } }.sortedByDescending { it.changed }

    private suspend fun readPending(): List<SeriesIconEntry> = withContext(Dispatchers.IO) {
        try {
            if (pendingFile.exists()) Json.decodeFromString<List<SeriesIconEntry>>(pendingFile.readText()) else emptyList()
        } catch (e: IOException) {
            log.error("cannot read the icons that wait for their books", e)
            emptyList()
        } catch (e: IllegalArgumentException) {
            log.error("the icons that wait for their books are damaged", e)
            emptyList()
        }
    }

    private suspend fun writePending(entries: List<SeriesIconEntry>) = withContext(Dispatchers.IO) {
        try {
            if (entries.isEmpty()) {
                pendingFile.delete()
                return@withContext
            }
            pendingFile.parentFile?.mkdirs()
            val part = File("${pendingFile.path}.tmp")
            part.writeText(Json.encodeToString(latest(entries)))
            if (!part.renameTo(pendingFile)) throw IOException("cannot replace $pendingFile")
        } catch (e: IOException) {
            log.error("icons whose books aren't here are lost", e)
        }
    }

    companion object {
        const val MARK_LENGTH = 6
        private val log = SRLog.create("backup")

        /** Of all pictures together, before they are written as text. */
        const val MAX_PICTURES_SIZE = 10 * 1024 * 1024

        /** More can't be read from the database in one piece. */
        private const val MAX_PICTURE_SIZE = 1_500_000

        // There is one file, also if several parts of the app make a Backup
        private val pendingLock = Mutex()
    }
}
