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

package org.eu.nl.syu.yareader.ui.screens.library

import android.util.LruCache
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.db.OverviewCacheRecord
import org.eu.nl.syu.yareader.db.OverviewCacheTypes
import org.eu.nl.syu.yareader.db.awaitClearOverviewCacheByType
import org.eu.nl.syu.yareader.db.awaitLoadOverviewCacheRecord
import org.eu.nl.syu.yareader.models.BookInfo
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The chapters of books. They are only known when a book is opened, so they are kept for its page. */
internal object BookOverviewCache {
    private const val SCHEMA_VERSION = 2
    private const val CACHE_TYPE = "chapters"
    private const val BOOKS_IN_MEMORY = 30

    private val memoryCache = LruCache<String, List<BookOverviewChapterUi>>(BOOKS_IN_MEMORY)

    suspend fun load(accessor: DBServiceAccessor?, bookInfo: BookInfo): List<BookOverviewChapterUi>? {
        val cacheKey = key(bookInfo)
        memoryCache.get(cacheKey)?.let { return it }
        val record = accessor?.awaitLoadOverviewCacheRecord(cacheKey) ?: return null
        return decode(record)?.also { memoryCache.put(cacheKey, it) }
    }

    fun save(accessor: DBServiceAccessor, bookInfo: BookInfo, chapters: List<BookOverviewChapterUi>) {
        if (chapters.isEmpty() || memoryCache.get(key(bookInfo)) == chapters) return
        memoryCache.put(key(bookInfo), chapters)
        val record = encode(bookInfo, chapters)
        accessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.saveOverviewCacheRecord(record, null)
            }
        })
    }

    /** For a book that has been deleted. */
    fun forget(accessor: DBServiceAccessor, bookInfo: BookInfo) {
        memoryCache.remove(key(bookInfo))
        accessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.clearOverviewCacheByPathKey(pathKey(bookInfo))
            }
        })
    }

    /** Covers and colours of book pages used to be kept here as well; they are not needed any more. */
    suspend fun dropOldRecords(accessor: DBServiceAccessor) {
        accessor.awaitClearOverviewCacheByType(OverviewCacheTypes.BOOK)
        accessor.awaitClearOverviewCacheByType(OverviewCacheTypes.SERIES)
    }

    fun clearMemoryCache() {
        memoryCache.evictAll()
    }

    private fun encode(bookInfo: BookInfo, chapters: List<BookOverviewChapterUi>) = OverviewCacheRecord(
        cacheKey = key(bookInfo),
        cacheType = CACHE_TYPE,
        // Records of a book are cleared whenever its position is saved. The chapters only depend on the
        // file, and that is in the key.
        bookId = null,
        pathKey = pathKey(bookInfo),
        modificationTime = bookInfo.fileInfo.modificationTime,
        isDarkTheme = false,
        swatchCode = "",
        brightnessCode = "",
        schemaVersion = SCHEMA_VERSION,
        payload = JSONArray().apply {
            chapters.forEach { chapter ->
                put(JSONObject().put("page", chapter.page).put("title", chapter.title).put("level", chapter.level))
            }
        }.toString(),
        bitmapData = null,
        updatedAt = System.currentTimeMillis()
    )

    private fun decode(record: OverviewCacheRecord): List<BookOverviewChapterUi>? {
        if (record.cacheType != CACHE_TYPE || record.schemaVersion != SCHEMA_VERSION) return null
        return try {
            val chapters = JSONArray(record.payload)
            List(chapters.length()) { i ->
                val chapter = chapters.getJSONObject(i)
                BookOverviewChapterUi(chapter.optInt("page"), chapter.optString("title"), chapter.optInt("level"))
            }
        } catch (_: JSONException) {
            null
        }
    }

    private fun key(bookInfo: BookInfo) =
        "$CACHE_TYPE|$SCHEMA_VERSION|${bookInfo.id ?: "no-id"}|${pathKey(bookInfo)}|${bookInfo.fileInfo.modificationTime}"

    private fun pathKey(bookInfo: BookInfo): String {
        val fileInfo = bookInfo.fileInfo
        return fileInfo.pathNameWA ?: fileInfo.pathName ?: fileInfo.fileName ?: "unknown"
    }
}

fun clearBookOverviewMemoryCache() {
    BookOverviewCache.clearMemoryCache()
}
