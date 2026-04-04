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
    val durationMs: Long = 0L,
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
    val chapters: List<AudioChapter> = emptyList(),
    val progress: AudiobookProgress? = null,
    val lastScanTime: Long = 0L,
)
