/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 */

package org.eu.nl.syu.yareader.audio

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.eu.nl.syu.yareader.PropNames
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitLoadAudiobookById
import org.eu.nl.syu.yareader.db.awaitLoadAudiobooks
import org.eu.nl.syu.yareader.db.awaitLoadAudiobookProgress
import org.eu.nl.syu.yareader.db.awaitSaveAudiobookProgress
import org.eu.nl.syu.yareader.db.awaitSaveAudiobooks
import org.eu.nl.syu.yareader.db.awaitSaveAudiobookSeries

class AudiobooksRepository(private val application: Application) {
    private val dbAccessor = DBServiceAccessor(application)
    private val scanner = AudiobookScanner(application)

    private val prefs
        get() = application.getSharedPreferences("settings", Context.MODE_PRIVATE)

    suspend fun refreshLibrary(): List<AudiobookInfo> {
        val syncDir = prefs.getString(PropNames.App.SYNC_DIR, "").orEmpty()
        if (syncDir.isBlank()) return emptyList()
        val result = scanner.scan(syncDir)
        dbAccessor.awaitSaveAudiobooks(result.audiobooks)
        return dbAccessor.awaitLoadAudiobooks()
    }

    fun ensureAudioRoot(): Boolean = currentAudioRoot() != null

    suspend fun loadAll(): List<AudiobookInfo> = dbAccessor.awaitLoadAudiobooks()

    suspend fun loadById(audiobookId: Long): AudiobookInfo? = dbAccessor.awaitLoadAudiobookById(audiobookId)

    suspend fun loadProgress(audiobookId: Long): AudiobookProgress? = dbAccessor.awaitLoadAudiobookProgress(audiobookId)

    suspend fun saveProgress(progress: AudiobookProgress): Boolean = dbAccessor.awaitSaveAudiobookProgress(progress)

    suspend fun saveSeries(series: AudioSeries): Long? = dbAccessor.awaitSaveAudiobookSeries(series)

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
        return dbAccessor.awaitSaveAudiobooks(listOf(audiobook.copy(chapters = reordered)))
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

    suspend fun saveAudiobook(audiobook: AudiobookInfo): Boolean =
        dbAccessor.awaitSaveAudiobooks(listOf(audiobook))
}
