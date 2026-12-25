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

package org.eu.nl.syu.yareader.audio

import android.content.Context
import android.content.ContextWrapper
import androidx.core.content.edit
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
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitLoadAudiobooks
import org.eu.nl.syu.yareader.db.awaitSaveAudiobookProgress
import org.eu.nl.syu.yareader.db.awaitSaveAudiobooks
import org.eu.nl.syu.yareader.settings.PropNames

/**
 * The audiobooks, the same ones for all screens and for the player: what is changed in one place, like
 * how far a book has been heard, is known everywhere at once.
 */
object AudioLibrary {
    private val log = SRLog.create("audiolibrary")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private var accessor: DBServiceAccessor? = null
    private var isScanned = false

    private val _books = MutableStateFlow<List<AudiobookInfo>?>(null)

    /** Null until they have been loaded. */
    val books: StateFlow<List<AudiobookInfo>?> = _books.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    @Synchronized
    private fun db(context: Context): DBServiceAccessor =
        accessor ?: DBServiceAccessor(ContextWrapper(context.applicationContext)).also {
            it.bind()
            accessor = it
        }

    /** Loads what is known, and the first time also looks for books that are new or gone. */
    fun open(context: Context) {
        scope.launch {
            lock.withLock { if (_books.value == null) reload(context) }
            if (!isScanned) scan(context, isThorough = false)
        }
    }

    suspend fun find(context: Context, id: Long): AudiobookInfo? = lock.withLock {
        if (_books.value == null) reload(context)
        _books.value?.firstOrNull { it.id == id }
    }

    fun rescan(context: Context, isThorough: Boolean = true) {
        scope.launch { scan(context, isThorough) }
    }

    /**
     * Looks for new audiobooks and returns when that is done.
     *
     * @param isThorough also reads the files that are known already, because their tags may have changed.
     */
    suspend fun scan(context: Context, isThorough: Boolean) {
        if (!_isScanning.compareAndSet(expect = false, update = true)) return
        try {
            val folder = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(PropNames.App.SYNC_DIR, "").orEmpty()
            if (folder.isEmpty()) return
            val known = db(context).awaitLoadAudiobooks().associateBy { it.folderPath }
            val found = withContext(Dispatchers.IO) {
                AudiobookScanner(context.applicationContext).scan(folder, if (isThorough) emptyMap() else known)
            } ?: return
            isScanned = true
            lock.withLock {
                val changed = found.mapNotNull { book ->
                    val before = known[book.folderPath] ?: return@mapNotNull book
                    if (before === book) null else before.mergeWithScannedAudiobook(book)
                }
                // Not the place in the book: it may be playing right now
                if (changed.isNotEmpty()) db(context).awaitSaveAudiobooks(changed.map { it.copy(progress = null) })
                // Where a book was left stays known, for when its folder is back
                val gone = known.keys - found.mapTo(HashSet()) { it.folderPath }
                prefs(context).edit { putStringSet(GONE, gone) }
                log.info("${found.size} audiobooks, ${changed.size} new or changed, ${gone.size} gone")
                reload(context)
            }
        } catch (e: Exception) {
            log.error("can't look for audiobooks", e)
        } finally {
            _isScanning.value = false
        }
    }

    private suspend fun reload(context: Context) {
        val gone = prefs(context).getStringSet(GONE, null).orEmpty()
        val heard = _books.value.orEmpty().associate { it.id to it.progress }
        _books.value = db(context).awaitLoadAudiobooks().filter { it.folderPath !in gone }.map { book ->
            val latest = heard[book.id]
            if (latest != null && latest.updatedAt > (book.progress?.updatedAt ?: 0L)) book.copy(progress = latest) else book
        }
    }

    suspend fun save(context: Context, book: AudiobookInfo): Boolean = lock.withLock {
        val isSaved = db(context).awaitSaveAudiobooks(listOf(book))
        if (isSaved) reload(context)
        isSaved
    }

    /** Puts the chapters of [book] in this order. The place in the book moves along with its chapter. */
    suspend fun reorder(context: Context, book: AudiobookInfo, uris: List<String>): Boolean {
        val before = book.orderedChapters()
        val chapters = uris.mapIndexedNotNull { index, uri -> before.firstOrNull { it.uri == uri }?.copy(sortOrder = index) }
        if (chapters.size != before.size) return false
        val progress = book.progress?.let { place ->
            val index = chapters.indexOfFirst { it.uri == before.getOrNull(place.chapterIndex)?.uri }
            place.copy(chapterIndex = index.coerceAtLeast(0), updatedAt = System.currentTimeMillis())
        }
        return save(context, book.copy(chapters = chapters, progress = progress))
    }

    fun saveProgress(context: Context, progress: AudiobookProgress) {
        _books.update { books -> books?.map { if (it.id == progress.audiobookId) it.copy(progress = progress) else it } }
        scope.launch { db(context).awaitSaveAudiobookProgress(progress) }
    }

    internal fun prefs(context: Context) = context.getSharedPreferences("audiobooks", Context.MODE_PRIVATE)

    private const val GONE = "gone"
}
