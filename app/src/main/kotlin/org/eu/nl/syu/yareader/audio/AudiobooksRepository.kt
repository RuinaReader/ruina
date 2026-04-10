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

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitLoadAudiobooks
import org.eu.nl.syu.yareader.db.awaitLoadAudiobookProgress
import org.eu.nl.syu.yareader.db.awaitSaveAudiobookProgress
import org.eu.nl.syu.yareader.db.awaitSaveAudiobooks
import org.eu.nl.syu.yareader.db.awaitSaveAudiobookSeries

class AudiobooksRepository(private val application: Application) {
    private val dbAccessor = DBServiceAccessor(application)
    private val scanner = AudiobookScanner(application)
    private var cachedAudiobooks: List<AudiobookInfo>? = null
    private var cachedAudiobooksById: Map<Long, AudiobookInfo> = emptyMap()
    private var cachedProgressById: MutableMap<Long, AudiobookProgress?> = mutableMapOf()

    private val prefs
        get() = application.getSharedPreferences("settings", Context.MODE_PRIVATE)

    suspend fun refreshLibrary(): List<AudiobookInfo> {
        val syncDir = prefs.getString(PropNames.App.SYNC_DIR, "").orEmpty()
        if (syncDir.isBlank()) return emptyList()
        val existing = loadAll()
        val existingByPath = existing.associateBy { it.folderPath }
        val result = scanner.scan(syncDir)
        val merged = result.audiobooks.map { scanned ->
            existingByPath[scanned.folderPath]?.mergeWithScannedAudiobook(scanned) ?: scanned
        }
        dbAccessor.awaitSaveAudiobooks(merged)
        return reloadCache()
    }

    fun ensureAudioRoot(): Boolean = currentAudioRoot() != null

    suspend fun loadAll(): List<AudiobookInfo> = cachedAudiobooks ?: reloadCache()

    suspend fun loadById(audiobookId: Long): AudiobookInfo? {
        cachedAudiobooksById[audiobookId]?.let { return it }
        return reloadCache().firstOrNull { it.id == audiobookId }
    }

    suspend fun loadOrderedChapters(audiobookId: Long): List<AudioChapter> {
        return loadById(audiobookId)?.orderedChapters().orEmpty()
    }

    suspend fun loadProgress(audiobookId: Long): AudiobookProgress? {
        if (cachedProgressById.containsKey(audiobookId)) return cachedProgressById[audiobookId]
        val progress = dbAccessor.awaitLoadAudiobookProgress(audiobookId)
        cachedProgressById[audiobookId] = progress
        return progress
    }

    suspend fun saveProgress(progress: AudiobookProgress): Boolean {
        val saved = dbAccessor.awaitSaveAudiobookProgress(progress)
        if (saved) cachedProgressById[progress.audiobookId] = progress
        return saved
    }

    suspend fun saveSeries(series: AudioSeries): Long? {
        val result = dbAccessor.awaitSaveAudiobookSeries(series)
        if (result != null) invalidateCache()
        return result
    }

    suspend fun renameSeries(seriesId: Long?, displayName: String): Boolean {
        val all = loadAll()
        val target = all.firstOrNull { it.series?.id == seriesId }?.series ?: return false
        return saveSeries(target.copy(displayName = displayName)) != null
    }

    suspend fun updateChapterOrder(audiobookId: Long, orderedChapterUris: List<String>): Boolean {
        val audiobook = loadById(audiobookId) ?: return false
        val byUri = audiobook.chapters.associateBy { it.uri }
        val reordered = orderedChapterUris.mapIndexedNotNull { index, uri ->
            byUri[uri]?.copy(sortOrder = index)
        }
        if (reordered.size != audiobook.chapters.size) return false
        val saved = dbAccessor.awaitSaveAudiobooks(listOf(audiobook.copy(chapters = reordered)))
        if (saved) invalidateCache()
        return saved
    }

    suspend fun saveAudiobook(audiobook: AudiobookInfo): Boolean {
        val saved = dbAccessor.awaitSaveAudiobooks(listOf(audiobook))
        if (saved) invalidateCache()
        return saved
    }

    fun currentAudioRoot(): DocumentFile? {
        val syncDir = prefs.getString(PropNames.App.SYNC_DIR, "").orEmpty()
        if (syncDir.isBlank()) return null
        val root = DocumentFile.fromTreeUri(application, Uri.parse(syncDir)) ?: return null
        return root.findFile("audio") ?: root.createDirectory("audio")
    }

    fun close() {
        dbAccessor.unbind()
    }

    private suspend fun reloadCache(): List<AudiobookInfo> {
        val items = dbAccessor.awaitLoadAudiobooks()
        cachedAudiobooks = items
        cachedAudiobooksById = items.mapNotNull { it.id?.let { id -> id to it } }.toMap()
        cachedProgressById = mutableMapOf<Long, AudiobookProgress?>().apply {
            items.forEach { audiobook ->
                audiobook.id?.let { id -> put(id, audiobook.progress) }
            }
        }
        return items
    }

    private fun invalidateCache() {
        cachedAudiobooks = null
        cachedAudiobooksById = emptyMap()
        cachedProgressById.clear()
    }
}
