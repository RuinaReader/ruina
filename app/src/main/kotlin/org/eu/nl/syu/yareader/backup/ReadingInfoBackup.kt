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

package org.eu.nl.syu.yareader.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import java.io.BufferedWriter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileWriter
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.LinkedHashSet
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.json.JSONArray
import org.json.JSONObject

object ReadingInfoBackup {
    const val CURRENT_SCHEMA_VERSION = 3

    private const val MAGIC = "YRBK"
    private const val HEADER_SIZE = 12
    private const val FLAG_GZIP = 1

    private const val KEY_VERSION = "version"
    private const val KEY_BOOKS = "books"
    private const val KEY_SETTINGS = "settings"
    private const val KEY_AUTHORS = "authors"
    private const val KEY_SESSIONS = "sessions"

    data class ReadingHistoryEntry(
        val fingerprint: String,
        val startTime: Long,
        val duration: Long,
    )

    data class ReadingBackup(
        val books: List<BookInfo>,
        val settings: JSONObject?,
        val sessions: List<ReadingHistoryEntry>,
        val version: Int,
    )

    fun toJson(
        books: Collection<BookInfo>,
        sessions: Collection<ReadingHistoryEntry> = emptyList(),
        settings: JSONObject?,
        options: ReadingInfoExportOptions = ReadingInfoExportOptions(),
    ): JSONObject {
        val root = JSONObject()
        root.put(KEY_VERSION, CURRENT_SCHEMA_VERSION)
        root.put(KEY_BOOKS, booksToJson(books, options))
        if (options.readingHistory) {
            val sessionsJson = readingSessionsToJson(books, sessions)
            if (sessionsJson.length() > 0) {
                root.put(KEY_SESSIONS, sessionsJson)
            }
        }
        if (settings != null && options.appSettings) {
            root.put(KEY_SETTINGS, settings)
        }
        return root
    }

    fun booksToJson(books: Collection<BookInfo>, options: ReadingInfoExportOptions = ReadingInfoExportOptions()): JSONArray {
        val jsonArray = JSONArray()
        for (book in books) {
            jsonArray.put(bookToJson(book, options))
        }
        return jsonArray
    }

    fun writeJsonString(context: Context, uri: Uri, jsonString: String): Boolean {
        return writeJsonString(context, uri, jsonString, compress = false)
    }

    fun writeJsonString(context: Context, uri: Uri, jsonString: String, compress: Boolean): Boolean {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { os ->
                writeEnvelope(os, jsonString, compress)
            } != null
        } catch (_: Exception) {
            false
        }
    }

    fun writeJson(context: Context, uri: Uri, json: JSONObject): Boolean {
        return writeJson(context, uri, json, compress = false)
    }

    fun writeJson(context: Context, uri: Uri, json: JSONObject, compress: Boolean): Boolean {
        return writeJsonString(context, uri, json.toString(2), compress)
    }

    fun writeJson(file: File, json: JSONObject): Boolean {
        return writeJson(file, json, compress = false)
    }

    fun writeJson(file: File, json: JSONObject, compress: Boolean): Boolean {
        return writeJsonString(file, json.toString(2), compress)
    }

    fun writeJsonString(file: File, jsonString: String): Boolean {
        return writeJsonString(file, jsonString, compress = false)
    }

    fun writeJsonString(file: File, jsonString: String, compress: Boolean): Boolean {
        return try {
            file.parentFile?.mkdirs()
            file.outputStream().use { os ->
                writeEnvelope(os, jsonString, compress)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun writeEnvelope(outputStream: OutputStream, jsonString: String, compress: Boolean) {
        val payload = if (compress) {
            ByteArrayOutputStream().use { buffer ->
                GZIPOutputStream(buffer).use { gzip ->
                    gzip.write(jsonString.toByteArray(Charsets.UTF_8))
                }
                buffer.toByteArray()
            }
        } else {
            jsonString.toByteArray(Charsets.UTF_8)
        }

        val header = ByteArray(HEADER_SIZE)
        header[0] = MAGIC[0].code.toByte()
        header[1] = MAGIC[1].code.toByte()
        header[2] = MAGIC[2].code.toByte()
        header[3] = MAGIC[3].code.toByte()
        putInt(header, 4, CURRENT_SCHEMA_VERSION)
        putInt(header, 8, if (compress) FLAG_GZIP else 0)

        outputStream.write(header)
        outputStream.write(payload)
    }

    private fun putInt(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = ((value ushr 24) and 0xff).toByte()
        buffer[offset + 1] = ((value ushr 16) and 0xff).toByte()
        buffer[offset + 2] = ((value ushr 8) and 0xff).toByte()
        buffer[offset + 3] = (value and 0xff).toByte()
    }

    private fun getInt(buffer: ByteArray, offset: Int): Int {
        return ((buffer[offset].toInt() and 0xff) shl 24) or
            ((buffer[offset + 1].toInt() and 0xff) shl 16) or
            ((buffer[offset + 2].toInt() and 0xff) shl 8) or
            (buffer[offset + 3].toInt() and 0xff)
    }

    private fun hasMagic(bytes: ByteArray): Boolean {
        return bytes.size >= HEADER_SIZE &&
            bytes[0] == MAGIC[0].code.toByte() &&
            bytes[1] == MAGIC[1].code.toByte() &&
            bytes[2] == MAGIC[2].code.toByte() &&
            bytes[3] == MAGIC[3].code.toByte()
    }

    fun readJsonString(inputStream: InputStream, maxBytes: Long = Long.MAX_VALUE): String {
        val buffered = inputStream.buffered()
        val header = readUpTo(buffered, HEADER_SIZE, maxBytes)
        if (header.size < HEADER_SIZE || !hasMagic(header)) {
            val output = ByteArrayOutputStream()
            output.write(header)
            copyLimited(buffered, output, maxBytes - header.size)
            return String(output.toByteArray(), Charsets.UTF_8)
        }

        val flags = getInt(header, 8)
        val payloadBytes = if (flags and FLAG_GZIP != 0) {
            GZIPInputStream(buffered).use { readLimitedBytes(it, maxBytes - HEADER_SIZE) }
        } else {
            readLimitedBytes(buffered, maxBytes - HEADER_SIZE)
        }
        return String(payloadBytes, Charsets.UTF_8)
    }

    fun parse(inputStream: InputStream, maxBytes: Long = Long.MAX_VALUE): ReadingBackup {
        val buffered = inputStream.buffered()
        val header = readUpTo(buffered, HEADER_SIZE, maxBytes)
        if (header.size < HEADER_SIZE || !hasMagic(header)) {
            val output = ByteArrayOutputStream()
            output.write(header)
            copyLimited(buffered, output, maxBytes - header.size)
            return parse(String(output.toByteArray(), Charsets.UTF_8))
        }

        val version = getInt(header, 4)
        val flags = getInt(header, 8)
        val jsonBytes = if (flags and FLAG_GZIP != 0) {
            GZIPInputStream(buffered).use { readLimitedBytes(it, maxBytes - HEADER_SIZE) }
        } else {
            readLimitedBytes(buffered, maxBytes - HEADER_SIZE)
        }
        return parse(String(jsonBytes, Charsets.UTF_8), versionOverride = version)
    }

    private fun readUpTo(inputStream: InputStream, maxCount: Int, maxBytes: Long): ByteArray {
        val buffer = ByteArray(minOf(8192, maxCount))
        val output = ByteArrayOutputStream()
        var total = 0L
        while (output.size() < maxCount) {
            val remaining = minOf(buffer.size.toLong(), (maxCount - output.size()).toLong()).toInt()
            val read = inputStream.read(buffer, 0, remaining)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Input too large")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun copyLimited(inputStream: InputStream, outputStream: ByteArrayOutputStream, maxBytes: Long) {
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = inputStream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Input too large")
            }
            outputStream.write(buffer, 0, read)
        }
    }

    private fun readLimitedBytes(inputStream: InputStream, maxBytes: Long): ByteArray {
        val buffer = ByteArray(8192)
        val output = ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = inputStream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Input too large")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    fun parse(jsonString: String): ReadingBackup {
        return parse(jsonString, versionOverride = null)
    }

    private fun parse(jsonString: String, versionOverride: Int?): ReadingBackup {
        val trimmed = jsonString.trim()
        if (trimmed.startsWith("{")) {
            val rootJson = JSONObject(trimmed)
            val version = versionOverride ?: rootJson.optInt(KEY_VERSION, 1)
            val booksArray = rootJson.optJSONArray(KEY_BOOKS) ?: JSONArray()
            val sessionsArray = rootJson.optJSONArray(KEY_SESSIONS) ?: JSONArray()
            return ReadingBackup(
                books = parseBooksArray(booksArray),
                settings = rootJson.optJSONObject(KEY_SETTINGS),
                sessions = parseSessionsArray(sessionsArray),
                version = version,
            )
        }

        val booksArray = JSONArray(trimmed)
        return ReadingBackup(
            books = parseBooksArray(booksArray),
            settings = null,
            sessions = emptyList(),
            version = versionOverride ?: 0,
        )
    }

    fun parseBooksArray(booksArray: JSONArray): List<BookInfo> {
        val importedBooks = ArrayList<BookInfo>(booksArray.length())
        for (i in 0 until booksArray.length()) {
            importedBooks.add(parseBook(booksArray.getJSONObject(i)))
        }
        return importedBooks
    }

    fun parseBook(bookJson: JSONObject): BookInfo {
        val book = BookInfo()
        book.fileInfo.fingerprint = bookJson.optString("fingerprint")
        book.title = bookJson.optString("title")
        val fileName = bookJson.optString("fileName")
        book.fileInfo.fileName = fileName
        book.format = DocumentFormat.byExtension(fileName) ?: DocumentFormat.NONE

        parseAuthors(bookJson)?.let { book.authors = it }
        book.series = bookJson.optString("series").ifBlank { null }
        if (bookJson.has("seriesNumber"))
            book.seriesNumber = bookJson.optInt("seriesNumber")
        book.language = bookJson.optString("language").ifBlank { null }
        book.description = bookJson.optString("description").ifBlank { null }

        book.readingStatus = BookInfo.ReadingStatus.byOrdinal(bookJson.optInt("status", 0))
        book.rating = bookJson.optInt("rating", 0)

        val bookmarksArray = bookJson.optJSONArray("bookmarks")
        if (bookmarksArray != null) {
            val bookmarks = ArrayList<Bookmark>()
            for (j in 0 until bookmarksArray.length()) {
                bookmarks.add(parseBookmark(bookmarksArray.getJSONObject(j)))
            }
            book.setBookmarks(bookmarks)
        }
        return book
    }

    fun parseBookmark(bmJson: JSONObject): Bookmark {
        val bm = Bookmark()
        bm.type = bmJson.optInt("type")
        bm.percent = bmJson.optInt("percent")
        bm.timeStamp = bmJson.optLong("timeStamp")
        bm.startPos = bmJson.optString("startPos")
        bm.endPos = bmJson.optString("endPos")
        bm.titleText = bmJson.optString("titleText")
        bm.posText = bmJson.optString("posText")
        bm.snippetText = bmJson.optString("snippetText")
        bm.setCommentText(bmJson.optString("commentText"))
        bm.readingTime = bmJson.optLong("readingTime")
        return bm
    }

    fun parseSessionsArray(sessionsArray: JSONArray): List<ReadingHistoryEntry> {
        val sessions = ArrayList<ReadingHistoryEntry>(sessionsArray.length())
        for (i in 0 until sessionsArray.length()) {
            val item = sessionsArray.getJSONObject(i)
            val fingerprint = item.optString("fingerprint")
            if (fingerprint.isBlank()) continue
            sessions.add(
                ReadingHistoryEntry(
                    fingerprint = fingerprint,
                    startTime = item.optLong("startTime"),
                    duration = item.optLong("duration"),
                )
            )
        }
        return sessions
    }

    fun settingsToJson(sharedPreferences: SharedPreferences): JSONObject {
        val settingsJson = JSONObject()
        for ((key, value) in sharedPreferences.all) {
            val normalizedKey = SettingsPrefs.normalizeKey(key)
            if (value is Set<*>) {
                val array = JSONArray()
                value.filterIsInstance<String>().forEach { array.put(it) }
                settingsJson.put(normalizedKey, array)
            } else {
                settingsJson.put(normalizedKey, value)
            }
        }
        return settingsJson
    }

    fun applySettings(editor: SharedPreferences.Editor, settingsJson: JSONObject) {
        for (key in settingsJson.keys()) {
            val normalizedKey = SettingsPrefs.normalizeKey(key)
            val value = settingsJson.get(key)
            when (value) {
                JSONObject.NULL -> editor.remove(normalizedKey)
                is Boolean -> editor.putString(normalizedKey, value.toString())
                is Byte, is Short, is Int, is Long, is Float, is Double, is Number -> editor.putString(normalizedKey, value.toString())
                is JSONArray -> {
                    val values = LinkedHashSet<String>(value.length())
                    for (i in 0 until value.length()) {
                        val item = value.optString(i).trim()
                        if (item.isNotEmpty()) values.add(item)
                    }
                    editor.putStringSet(normalizedKey, values)
                }
                is String -> editor.putString(normalizedKey, value)
                else -> editor.putString(normalizedKey, value.toString())
            }
        }
    }

    fun bookToJson(book: BookInfo, options: ReadingInfoExportOptions = ReadingInfoExportOptions()): JSONObject {
        val bookJson = JSONObject()
        bookJson.put("fingerprint", book.fileInfo.fingerprint)
        bookJson.put("fileName", book.fileInfo.fileName)
        if (options.bookInformation) {
            bookJson.put("title", book.title)
            bookJson.put(KEY_AUTHORS, authorsToJson(book.authors))
            bookJson.put("series", book.series)
            bookJson.put("seriesNumber", book.seriesNumber)
            bookJson.put("language", book.language)
            bookJson.put("description", book.description)
        }
        if (options.readingHistory) {
            bookJson.put("status", book.readingStatus.ordinal)
            bookJson.put("rating", book.rating)
            bookJson.put("bookmarks", bookmarksToJson(book.allBookmarks))
        }
        return bookJson
    }

    fun bookmarksToJson(bookmarks: Collection<Bookmark>): JSONArray {
        val bookmarksArray = JSONArray()
        for (bm in bookmarks) {
            val bmJson = JSONObject()
            bmJson.put("type", bm.type)
            bmJson.put("percent", bm.percent)
            bmJson.put("timeStamp", bm.timeStamp)
            bmJson.put("startPos", bm.startPos)
            bmJson.put("endPos", bm.endPos)
            bmJson.put("titleText", bm.titleText)
            bmJson.put("posText", bm.posText)
            bmJson.put("snippetText", bm.snippetText)
            bmJson.put("commentText", bm.commentText)
            bmJson.put("readingTime", bm.readingTime)
            bookmarksArray.put(bmJson)
        }
        return bookmarksArray
    }

    fun readingSessionsToJson(books: Collection<BookInfo>, sessions: Collection<ReadingHistoryEntry>): JSONArray {
        val fingerprintSet = HashSet<String>()
        for (book in books) {
            val fingerprint = book.fileInfo.fingerprint
            if (!fingerprint.isNullOrBlank()) fingerprintSet.add(fingerprint)
        }

        val sessionsArray = JSONArray()
        for (session in sessions) {
            val fingerprint = session.fingerprint
            if (fingerprint !in fingerprintSet) continue
            val json = JSONObject()
            json.put("fingerprint", fingerprint)
            json.put("startTime", session.startTime)
            json.put("duration", session.duration)
            sessionsArray.put(json)
        }
        return sessionsArray
    }

    fun authorsToJson(authors: Set<String>?): JSONArray {
        val array = JSONArray()
        authors?.forEach { array.put(it) }
        return array
    }

    fun authorsFromLegacyString(authors: String): Set<String>? {
        if (authors.isBlank()) return null
        val parsed = authors.split("|").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return if (parsed.isEmpty()) null else parsed
    }

    fun parseAuthors(bookJson: JSONObject): Set<String>? {
        val jsonAuthors = bookJson.optJSONArray(KEY_AUTHORS)
        if (jsonAuthors != null) {
            val authors = LinkedHashSet<String>(jsonAuthors.length())
            for (i in 0 until jsonAuthors.length()) {
                val author = jsonAuthors.optString(i).trim()
                if (author.isNotEmpty()) authors.add(author)
            }
            return if (authors.isEmpty()) null else authors
        }

        val legacyAuthors = bookJson.optString(KEY_AUTHORS)
        return authorsFromLegacyString(legacyAuthors)
    }
}
