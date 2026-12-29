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

package org.eu.nl.syu.yareader.audio

import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitLoadAudiobooks
import org.eu.nl.syu.yareader.db.awaitSaveAudiobookProgress
import org.eu.nl.syu.yareader.db.awaitSaveAudiobooks
import org.eu.nl.syu.yareader.library.FolderAccess
import org.eu.nl.syu.yareader.library.FolderEntry
import org.eu.nl.syu.yareader.settings.KeyValueStore

/** The files of audiobooks, as this platform gets at them. */
interface AudiobookFiles {
    /** @return the folder of the library, null if there is none. */
    fun library(): FolderAccess?

    /** Without a program that can do that, only names are known. */
    val canReadTags: Boolean get() = true

    fun read(file: FolderEntry): AudioTrackMetadata

    /** @return the picture with this [AudiobookInfo.coverUri]. Takes a while. */
    fun openCover(address: String): InputStream?

    /** After a search that has found so many books. */
    fun onSearched(count: Int) = Unit
}

/**
 * The audiobooks, the same ones for all screens and for the player: what is changed in one place, like
 * how far a book has been heard, is known everywhere at once.
 *
 * @param connect is asked once, for a connection that stays.
 * @param memory a store of its own.
 */
class AudioLibrary(connect: () -> LibraryAccess, private val memory: KeyValueStore, private val files: AudiobookFiles) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val db by lazy(connect)
    private var isScanned = false

    private val _books = MutableStateFlow<List<AudiobookInfo>?>(null)

    /** Null until they have been loaded. */
    val books: StateFlow<List<AudiobookInfo>?> = _books.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    /** Loads what is known, and the first time also looks for books that are new or gone. */
    fun open() {
        scope.launch {
            lock.withLock { if (_books.value == null) reload() }
            if (!isScanned) scan(isThorough = false)
        }
    }

    suspend fun find(id: Long): AudiobookInfo? = lock.withLock {
        if (_books.value == null) reload()
        _books.value?.firstOrNull { it.id == id }
    }

    fun rescan(isThorough: Boolean = true) {
        scope.launch { scan(isThorough) }
    }

    /**
     * Looks for new audiobooks and returns when that is done.
     *
     * @param isThorough also reads the files that are known already, because their tags may have changed.
     */
    suspend fun scan(isThorough: Boolean) {
        if (!_isScanning.compareAndSet(expect = false, update = true)) return
        try {
            val folder = files.library() ?: return
            val known = db.awaitLoadAudiobooks().associateBy { it.folderPath }
            val scanner = AudiobookScanner(folder, files::read)
            val found = withContext(Dispatchers.IO) {
                scanner.scan(if (isThorough && files.canReadTags) emptyMap() else known)
            } ?: return
            isScanned = true
            lock.withLock {
                val changed = found.mapNotNull { book ->
                    val before = known[book.folderPath] ?: return@mapNotNull book
                    if (before === book) null else before.mergeWithScannedAudiobook(book)
                }
                // Not the place in the book: it may be playing right now
                if (changed.isNotEmpty()) db.awaitSaveAudiobooks(changed.map { it.copy(progress = null) })
                // Where a book was left stays known, for when its folder is back
                val gone = (known.keys - found.mapTo(HashSet()) { it.folderPath }).filterNotTo(HashSet(), scanner::isUnknown)
                memory.change(GONE to gone)
                log.info("${found.size} audiobooks, ${changed.size} new or changed, ${gone.size} gone")
                reload()
            }
            files.onSearched(found.size)
        } catch (e: Exception) {
            log.error("can't look for audiobooks", e)
        } finally {
            _isScanning.value = false
        }
    }

    private suspend fun reload() {
        val gone = (memory.all[GONE] as? Set<*>).orEmpty()
        val heard = _books.value.orEmpty().associate { it.id to it.progress }
        _books.value = db.awaitLoadAudiobooks().filter { it.folderPath !in gone }.map { book ->
            val latest = heard[book.id]
            if (latest != null && latest.updatedAt > (book.progress?.updatedAt ?: 0L)) book.copy(progress = latest) else book
        }
    }

    suspend fun save(book: AudiobookInfo): Boolean = lock.withLock {
        val isSaved = db.awaitSaveAudiobooks(listOf(book))
        if (isSaved) reload()
        isSaved
    }

    /** Puts the chapters of [book] in this order. The place in the book moves along with its chapter. */
    suspend fun reorder(book: AudiobookInfo, uris: List<String>): Boolean {
        val before = book.orderedChapters()
        val chapters = uris.mapIndexedNotNull { index, uri -> before.firstOrNull { it.uri == uri }?.copy(sortOrder = index) }
        if (chapters.size != before.size) return false
        val progress = book.progress?.let { place ->
            val index = chapters.indexOfFirst { it.uri == before.getOrNull(place.chapterIndex)?.uri }
            place.copy(chapterIndex = index.coerceAtLeast(0), updatedAt = System.currentTimeMillis())
        }
        return save(book.copy(chapters = chapters, progress = progress))
    }

    fun saveProgress(progress: AudiobookProgress) {
        remember(progress)
        scope.launch { db.awaitSaveAudiobookProgress(progress) }
    }

    /** As [saveProgress], and waits until it is done. */
    suspend fun keepProgress(progress: AudiobookProgress) {
        remember(progress)
        db.awaitSaveAudiobookProgress(progress)
    }

    private fun remember(progress: AudiobookProgress) =
        _books.update { books -> books?.map { if (it.id == progress.audiobookId) it.copy(progress = progress) else it } }

    fun openCover(address: String): InputStream? = files.openCover(address)

    /** How fast all books are read. */
    var speed: Float
        get() = memory.all[SPEED] as? Float ?: 1f
        set(value) = memory.changeSoon(SPEED to value)

    private companion object {
        val log = SRLog.create("audiolibrary")
        const val GONE = "gone"
        const val SPEED = "speed"
    }
}
