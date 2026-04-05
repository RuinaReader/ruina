/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package org.eu.nl.syu.yareader.audio

data class AudioSeries(
    val id: Long? = null,
    val rootPath: String,
    val name: String,
    val displayName: String? = null,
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
    val coverUri: String? = null,
    val series: AudioSeries? = null,
    val artist: String? = null,
    val album: String? = null,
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
