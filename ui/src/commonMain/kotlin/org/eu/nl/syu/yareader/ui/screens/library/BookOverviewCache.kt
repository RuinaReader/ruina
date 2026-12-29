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

package org.eu.nl.syu.yareader.ui.screens.library

import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.OverviewCacheRecord
import org.eu.nl.syu.yareader.db.OverviewCacheTypes
import org.eu.nl.syu.yareader.db.awaitClearOverviewCacheByType
import org.eu.nl.syu.yareader.db.awaitLoadOverviewCacheRecord
import org.eu.nl.syu.yareader.models.BookInfo
import java.util.Collections
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** @property page counted from 1. */
data class BookOverviewChapterUi(
    val page: Int,
    val title: String,
    val level: Int
)

/** The chapters of books. They are only known when a book is opened, so they are kept for its page. */
object BookOverviewCache {
    private const val SCHEMA_VERSION = 2
    private const val CACHE_TYPE = "chapters"
    private const val BOOKS_IN_MEMORY = 30

    private val memoryCache: MutableMap<String, List<BookOverviewChapterUi>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, List<BookOverviewChapterUi>>(16, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<BookOverviewChapterUi>>?) = size > BOOKS_IN_MEMORY
        }
    )

    suspend fun load(accessor: LibraryAccess?, bookInfo: BookInfo): List<BookOverviewChapterUi>? {
        val cacheKey = key(bookInfo)
        memoryCache[cacheKey]?.let { return it }
        val record = accessor?.awaitLoadOverviewCacheRecord(cacheKey) ?: return null
        return decode(record)?.also { memoryCache[cacheKey] = it }
    }

    fun save(accessor: LibraryAccess, bookInfo: BookInfo, chapters: List<BookOverviewChapterUi>) {
        if (chapters.isEmpty() || memoryCache[key(bookInfo)] == chapters) return
        memoryCache[key(bookInfo)] = chapters
        val record = encode(bookInfo, chapters)
        accessor.withLibrary { binder ->
            binder.saveOverviewCacheRecord(record, null)
        }
    }

    /** For a book that has been deleted. */
    fun forget(accessor: LibraryAccess, bookInfo: BookInfo) {
        memoryCache.remove(key(bookInfo))
        accessor.withLibrary { binder ->
            binder.clearOverviewCacheByPathKey(pathKey(bookInfo))
        }
    }

    /** Covers and colours of book pages used to be kept here as well; they are not needed any more. */
    suspend fun dropOldRecords(accessor: LibraryAccess) {
        accessor.awaitClearOverviewCacheByType(OverviewCacheTypes.BOOK)
        accessor.awaitClearOverviewCacheByType(OverviewCacheTypes.SERIES)
    }

    fun clearMemoryCache() {
        memoryCache.clear()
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
        payload = buildJsonArray {
            for (chapter in chapters) addJsonObject {
                put("page", chapter.page)
                put("title", chapter.title)
                put("level", chapter.level)
            }
        }.toString(),
        bitmapData = null,
        updatedAt = System.currentTimeMillis()
    )

    private fun decode(record: OverviewCacheRecord): List<BookOverviewChapterUi>? {
        if (record.cacheType != CACHE_TYPE || record.schemaVersion != SCHEMA_VERSION) return null
        return try {
            Json.parseToJsonElement(record.payload).jsonArray.map {
                val chapter = it.jsonObject
                BookOverviewChapterUi(
                    page = chapter.getValue("page").jsonPrimitive.int,
                    title = chapter.getValue("title").jsonPrimitive.content,
                    level = chapter.getValue("level").jsonPrimitive.int
                )
            }
        } catch (_: IllegalArgumentException) {
            null // Not JSON, or something else
        } catch (_: NoSuchElementException) {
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
