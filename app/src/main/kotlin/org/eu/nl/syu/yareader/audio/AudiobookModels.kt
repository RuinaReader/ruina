/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

data class AudioSeries(
    val id: Long? = null,
    val rootPath: String,
    val name: String,
    val displayName: String? = null,
    val scannerDisplayName: String? = null,
    val lastScanTime: Long = 0L,
)

data class AudioChapter(
    val id: Long? = null,
    val audiobookId: Long? = null,
    val title: String,
    val fileName: String,
    val uri: String,
    val sortOrder: Int = 0,
    val trackNumber: Int? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L,
)

data class AudioChapterOrdering(
    val uri: String,
    val sortOrder: Int,
)

data class AudiobookProgress(
    val audiobookId: Long,
    val chapterIndex: Int,
    val positionMs: Long,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class AudiobookInfo(
    val id: Long? = null,
    val folderPath: String,
    val folderName: String,
    val title: String,
    val scannerTitle: String? = null,
    val description: String? = null,
    val scannerDescription: String? = null,
    val coverUri: String? = null,
    val scannerCoverUri: String? = null,
    val series: AudioSeries? = null,
    val scannerSeries: AudioSeries? = null,
    val artist: String? = null,
    val scannerArtist: String? = null,
    val album: String? = null,
    val scannerAlbum: String? = null,
    val totalDurationMs: Long = 0L,
    val chapters: List<AudioChapter> = emptyList(),
    val progress: AudiobookProgress? = null,
    val lastScanTime: Long = 0L,
)

fun AudiobookInfo.orderedChapters(): List<AudioChapter> =
    chapters.sortedWith(
        compareBy<AudioChapter> { it.sortOrder }
            .thenBy { it.trackNumber ?: Int.MAX_VALUE }
            .thenBy { it.fileName.lowercase() }
            .thenBy { it.uri }
    )

fun AudiobookInfo.chapterCount(): Int = chapters.size

fun AudiobookInfo.isSeriesBook(): Boolean = series != null

fun AudiobookInfo.resumeChapterIndex(): Int {
    val chapterCount = chapterCount()
    if (chapterCount == 0) return 0
    return progress?.chapterIndex?.coerceIn(0, chapterCount - 1) ?: 0
}

fun AudiobookInfo.resumePositionMs(): Long = progress?.positionMs?.coerceAtLeast(0L) ?: 0L

fun AudiobookInfo.chapterForIndex(index: Int): AudioChapter? = orderedChapters().getOrNull(index)

fun AudioSeries.effectiveDisplayName(): String =
    displayName?.takeIf { it.isNotBlank() }
        ?: scannerDisplayName?.takeIf { it.isNotBlank() }
        ?: name

fun AudioSeries.mergeWithScannedSeries(scanned: AudioSeries): AudioSeries {
    val preserveDisplayName = shouldPreserveValue(displayName, scannerDisplayName, scanned.displayName)
    return copy(
        id = id ?: scanned.id,
        rootPath = scanned.rootPath,
        name = scanned.name,
        displayName = if (preserveDisplayName) displayName else scanned.displayName,
        scannerDisplayName = scanned.displayName,
        lastScanTime = scanned.lastScanTime
    )
}

fun AudiobookInfo.mergeWithScannedAudiobook(scanned: AudiobookInfo): AudiobookInfo {
    val mergedSeries = when {
        series == null -> scanned.series
        scanned.series == null -> series
        else -> series.mergeWithScannedSeries(scanned.series)
    }

    return copy(
        id = id ?: scanned.id,
        folderPath = scanned.folderPath,
        folderName = scanned.folderName,
        title = if (shouldPreserveValue(title, scannerTitle, scanned.title)) title else scanned.title,
        scannerTitle = scanned.title,
        description = if (shouldPreserveValue(description, scannerDescription, scanned.description)) description else scanned.description,
        scannerDescription = scanned.description,
        coverUri = if (shouldPreserveValue(coverUri, scannerCoverUri, scanned.coverUri)) coverUri else scanned.coverUri,
        scannerCoverUri = scanned.coverUri,
        series = mergedSeries,
        scannerSeries = scanned.series,
        artist = if (shouldPreserveValue(artist, scannerArtist, scanned.artist)) artist else scanned.artist,
        scannerArtist = scanned.artist,
        album = if (shouldPreserveValue(album, scannerAlbum, scanned.album)) album else scanned.album,
        scannerAlbum = scanned.album,
        totalDurationMs = scanned.totalDurationMs,
        chapters = mergeChapters(chapters, scanned.chapters),
        progress = progress ?: scanned.progress,
        lastScanTime = scanned.lastScanTime
    )
}

private fun shouldPreserveValue(current: String?, baseline: String?, scanned: String?): Boolean {
    val currentValue = current?.trim().orEmpty()
    val baselineValue = baseline?.trim().orEmpty()
    val scannedValue = scanned?.trim().orEmpty()
    return if (baseline == null) {
        currentValue.isNotEmpty() && currentValue != scannedValue
    } else {
        currentValue != baselineValue
    }
}

private fun mergeChapters(existing: List<AudioChapter>, scanned: List<AudioChapter>): List<AudioChapter> {
    if (existing.isEmpty()) {
        return scanned.mapIndexed { index, chapter -> chapter.copy(sortOrder = index) }
    }

    val existingByUri = existing.associateBy { it.uri }
    val scannedByUri = scanned.associateBy { it.uri }
    val existingSharedUris = existing.map { it.uri }.filter { uri -> scannedByUri.containsKey(uri) }
    val scannedSharedUris = scanned.map { it.uri }.filter { uri -> existingByUri.containsKey(uri) }
    val preserveExistingOrder = existingSharedUris != scannedSharedUris

    val orderedUris = if (preserveExistingOrder) {
        buildList {
            addAll(existingSharedUris)
            scanned.map { it.uri }.filterNot { uri -> existingByUri.containsKey(uri) }.forEach(::add)
        }
    } else {
        scanned.map { it.uri }
    }

    return orderedUris.mapIndexedNotNull { index, uri ->
        scannedByUri[uri]?.copy(sortOrder = index)
    }
}
