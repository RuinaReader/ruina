/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import java.util.concurrent.ConcurrentHashMap
import org.eu.nl.syu.yareader.models.BookInfo

internal data class BookOverviewSnapshot(
    val coverColorArgb: Int,
    val coverBitmap: Bitmap?,
    val chapters: List<BookOverviewChapterUi>
)

internal object BookOverviewCache {
    private val cache = ConcurrentHashMap<String, BookOverviewSnapshot>()

    fun get(bookInfo: BookInfo): BookOverviewSnapshot? {
        return cache[bookKey(bookInfo)]
    }

    fun put(bookInfo: BookInfo, snapshot: BookOverviewSnapshot) {
        cache[bookKey(bookInfo)] = snapshot
    }

    private fun bookKey(bookInfo: BookInfo): String {
        val fileInfo = bookInfo.fileInfo
        return buildString {
            append(bookInfo.id?.toString() ?: "no-id")
            append('|')
            append(fileInfo.pathNameWA ?: fileInfo.pathName ?: fileInfo.fileName ?: "unknown")
            append('|')
            append(fileInfo.modificationTime)
        }
    }
}
