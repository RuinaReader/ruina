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

package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.db.OverviewCacheRecord
import org.eu.nl.syu.yareader.db.OverviewCacheTypes
import org.eu.nl.syu.yareader.db.awaitLoadOverviewCacheRecord
import org.eu.nl.syu.yareader.db.awaitLoadRecentOverviewCacheRecords
import org.eu.nl.syu.yareader.models.BookInfo
import org.json.JSONArray
import org.json.JSONObject

internal object BookOverviewCache {
    private const val SCHEMA_VERSION = 1
    private const val CACHE_TYPE = OverviewCacheTypes.BOOK

    private val memoryCache = ConcurrentHashMap<String, BookOverviewSnapshot>()

    fun get(
        bookInfo: BookInfo,
        isDarkTheme: Boolean,
        swatchCode: String,
        brightnessCode: String
    ): BookOverviewSnapshot? {
        return memoryCache[key(bookInfo, isDarkTheme, swatchCode, brightnessCode)]
    }

    suspend fun getOrLoad(
        accessor: DBServiceAccessor?,
        bookInfo: BookInfo,
        isDarkTheme: Boolean,
        swatchCode: String,
        brightnessCode: String
    ): BookOverviewSnapshot? {
        val cacheKey = key(bookInfo, isDarkTheme, swatchCode, brightnessCode)
        memoryCache[cacheKey]?.let { return it }
        if (accessor == null) return null
        val record = accessor.awaitLoadOverviewCacheRecord(cacheKey) ?: return null
        return withContext(Dispatchers.Default) {
            decode(record)
        }?.also { memoryCache[cacheKey] = it }
    }

    suspend fun put(
        accessor: DBServiceAccessor?,
        bookInfo: BookInfo,
        isDarkTheme: Boolean,
        swatchCode: String,
        brightnessCode: String,
        snapshot: BookOverviewSnapshot
    ) {
        val cacheKey = key(bookInfo, isDarkTheme, swatchCode, brightnessCode)
        memoryCache[cacheKey] = snapshot
        accessor ?: return
        val record = withContext(Dispatchers.Default) {
            encode(bookInfo, isDarkTheme, swatchCode, brightnessCode, snapshot)
        }
        withContext(Dispatchers.IO) {
            accessor.runWithService(object : DBServiceAccessor.Callback {
                override fun run(binder: DBServiceBinder) {
                    binder.saveOverviewCacheRecord(record, null)
                }
            })
        }
    }

    suspend fun preload(accessor: DBServiceAccessor?, maxCount: Int = 24) {
        if (accessor == null) return
        val records = accessor.awaitLoadRecentOverviewCacheRecords(maxCount)
        withContext(Dispatchers.Default) {
            for (record in records) {
                if (record.cacheType != CACHE_TYPE) continue
                val fullRecord = accessor.awaitLoadOverviewCacheRecord(record.cacheKey) ?: record
                decode(fullRecord)?.let { memoryCache[record.cacheKey] = it }
            }
        }
    }

    fun clearMemoryCache() {
        memoryCache.clear()
    }

    fun clearMemoryCache(bookId: Long) {
        memoryCache.keys.removeIf { it.contains("|$bookId|") }
    }

    private fun encode(
        bookInfo: BookInfo,
        isDarkTheme: Boolean,
        swatchCode: String,
        brightnessCode: String,
        snapshot: BookOverviewSnapshot
    ): OverviewCacheRecord {
        val payload = JSONObject().apply {
            put("coverColorArgb", snapshot.coverColorArgb)
            put("textColorArgb", snapshot.textColorArgb)
            put("chapters", JSONArray().apply {
                snapshot.chapters.forEach { chapter ->
                    put(JSONObject().apply {
                        put("page", chapter.page)
                        put("title", chapter.title)
                        put("level", chapter.level)
                    })
                }
            })
        }.toString()
        return OverviewCacheRecord(
            cacheKey = key(bookInfo, isDarkTheme, swatchCode, brightnessCode),
            cacheType = CACHE_TYPE,
            // Records of a book are cleared whenever its position is saved. What is kept here only depends on
            // the file, and that is in the key.
            bookId = null,
            pathKey = pathKey(bookInfo),
            modificationTime = bookInfo.fileInfo.modificationTime,
            isDarkTheme = isDarkTheme,
            swatchCode = swatchCode,
            brightnessCode = brightnessCode,
            schemaVersion = SCHEMA_VERSION,
            payload = payload,
            bitmapData = bitmapToPng(snapshot.coverBitmap),
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun decode(record: OverviewCacheRecord): BookOverviewSnapshot? {
        if (record.cacheType != CACHE_TYPE || record.schemaVersion != SCHEMA_VERSION) return null
        return try {
            val payload = JSONObject(record.payload)
            val chapters = payload.optJSONArray("chapters")?.let { array ->
                buildList {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        add(
                            BookOverviewChapterUi(
                                page = item.optInt("page", 0),
                                title = item.optString("title"),
                                level = item.optInt("level", 0)
                            )
                        )
                    }
                }
            }.orEmpty()
            BookOverviewSnapshot(
                coverColorArgb = payload.getInt("coverColorArgb"),
                textColorArgb = payload.getInt("textColorArgb"),
                coverBitmap = record.bitmapData?.let { BitmapFactory.decodeByteArray(it, 0, it.size) },
                chapters = chapters
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun bitmapToPng(bitmap: Bitmap?): ByteArray? {
        if (bitmap == null) return null
        return try {
            ByteArrayOutputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun key(
        bookInfo: BookInfo,
        isDarkTheme: Boolean,
        swatchCode: String,
        brightnessCode: String
    ): String {
        return buildString {
            append(CACHE_TYPE)
            append('|')
            append(SCHEMA_VERSION)
            append('|')
            append(if (isDarkTheme) "dark" else "light")
            append('|')
            append(bookInfo.id?.toString() ?: "no-id")
            append('|')
            append(pathKey(bookInfo))
            append('|')
            append(bookInfo.fileInfo.modificationTime)
            append('|')
            append(swatchCode)
            append('|')
            append(brightnessCode)
        }
    }

    private fun pathKey(bookInfo: BookInfo): String {
        val fileInfo = bookInfo.fileInfo
        return fileInfo.pathNameWA ?: fileInfo.pathName ?: fileInfo.fileName ?: "unknown"
    }
}

fun clearBookOverviewMemoryCache() {
    BookOverviewCache.clearMemoryCache()
}
