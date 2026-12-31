/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.reader.Bookmark

/** What is in a backup. */
class BackupContents(
    val books: List<BookInfo>,
    val sessions: List<ReadingHistoryEntry> = emptyList(),
    /** Null if there are none in it. */
    val settings: BackupSettings? = null,
    val seriesIcons: List<SeriesIconEntry> = emptyList(),
    val version: Int = BackupFile.VERSION,
)

/**
 * What the user has chosen to stand for a series: the cover of a book or a picture, or its first book again if there is
 * neither.
 *
 * @property changed when it was chosen
 * @property books all books of the series, by fingerprint: it may have got another name since
 * @property cover the fingerprint of the book whose cover it is
 * @property picture a JPEG in Base64
 */
@Serializable
data class SeriesIconEntry(
    val name: String,
    val changed: Long,
    val books: List<String> = emptyList(),
    val cover: String? = null,
    val picture: String? = null,
)

/**
 * Reads and writes backups.
 *
 * Version 4 has the icons of series and the sizes in sections of their own. Apps that know only version 3 skip them and
 * find everything else where it was, so nothing may ever change there. Older files, down to a plain list of books
 * (version 0), can still be read.
 */
object BackupFile {
    const val VERSION = 4

    /** Above this it is no backup, or one that would not fit into the memory of a phone. */
    const val MAX_BYTES = 50L * 1024L * 1024L

    private val log = SRLog.create("backup")
    private const val MAGIC = "YRBK"
    private const val HEADER_SIZE = 12
    private const val FLAG_GZIP = 1

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    /** @param options what of it is written */
    @Throws(IOException::class)
    fun write(output: OutputStream, contents: BackupContents, options: ReadingInfoExportOptions = ReadingInfoExportOptions()) {
        val text = json.encodeToString(JsonElement.serializer(), toJson(contents, options)).toByteArray()
        val header = ByteBuffer.allocate(HEADER_SIZE).put(MAGIC.toByteArray()).putInt(VERSION).putInt(if (options.compressionEnabled) FLAG_GZIP else 0)
        output.write(header.array())
        if (options.compressionEnabled) GZIPOutputStream(output).apply { write(text) }.finish() else output.write(text)
        output.flush()
    }

    /** @throws IOException also if it isn't a backup, or is too large */
    @Throws(IOException::class)
    fun read(input: InputStream, maxBytes: Long = MAX_BYTES): BackupContents {
        val bytes = readLimited(input, maxBytes)
        val isEnvelope = bytes.size >= HEADER_SIZE && String(bytes, 0, MAGIC.length, Charsets.ISO_8859_1) == MAGIC
        val text = if (isEnvelope) {
            val payload = ByteArrayInputStream(bytes, HEADER_SIZE, bytes.size - HEADER_SIZE)
            val isCompressed = ByteBuffer.wrap(bytes).getInt(8) and FLAG_GZIP != 0
            readLimited(if (isCompressed) GZIPInputStream(payload) else payload, maxBytes)
        } else {
            bytes
        }
        val version = if (isEnvelope) ByteBuffer.wrap(bytes).getInt(4) else null
        return try {
            fromJson(json.parseToJsonElement(String(text, Charsets.UTF_8).trim()), version)
        } catch (e: IllegalArgumentException) {
            throw IOException("this is not a backup", e)
        }
    }

    @Throws(IOException::class)
    private fun readLimited(input: InputStream, maxBytes: Long): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return output.toByteArray()
            if (output.size() + count > maxBytes) throw IOException("the file is too large")
            output.write(buffer, 0, count)
        }
    }

    private fun toJson(contents: BackupContents, options: ReadingInfoExportOptions) = buildJsonObject {
        put("version", VERSION)
        put("books", JsonArray(contents.books.map { toJson(it, options) }))
        if (options.readingHistory) {
            val known = contents.books.mapNotNullTo(HashSet()) { it.fileInfo.fingerprint }
            val sessions = contents.sessions.filter { it.fingerprint.isNotBlank() && it.fingerprint in known }
            if (sessions.isNotEmpty()) put("sessions", JsonArray(sessions.map(::toJson)))
        }
        if (options.appSettings && contents.settings != null) {
            put("settings", JsonObject(contents.settings.values.mapValues { (_, value) -> settingToJson(value) }))
            put("sizes", JsonObject(contents.settings.sizes.mapValues { (_, value) -> JsonPrimitive(value) }))
        }
        if (options.bookInformation && contents.seriesIcons.isNotEmpty())
            put("seriesIcons", JsonArray(contents.seriesIcons.map { json.encodeToJsonElement(it) }))
    }

    private fun settingToJson(value: Any): JsonElement = when (value) {
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is Set<*> -> JsonArray(value.map { JsonPrimitive("$it") })
        else -> JsonPrimitive("$value")
    }

    private fun toJson(book: BookInfo, options: ReadingInfoExportOptions) = buildJsonObject {
        putText("fingerprint", book.fileInfo.fingerprint)
        putText("fileName", book.fileInfo.fileName)
        if (options.bookInformation) {
            putText("title", book.title)
            put("authors", JsonArray(book.authors.orEmpty().map { JsonPrimitive(it) }))
            putText("series", book.series)
            book.seriesNumber?.let { put("seriesNumber", it) }
            putText("language", book.language)
            putText("description", book.description)
        }
        if (options.readingHistory) {
            put("status", book.readingStatus.ordinal)
            put("rating", book.rating)
            put("bookmarks", JsonArray(book.allBookmarks.map(::toJson)))
        }
    }

    private fun toJson(mark: Bookmark) = buildJsonObject {
        put("type", mark.type)
        put("percent", mark.percent)
        put("timeStamp", mark.timeStamp)
        putText("startPos", mark.startPos)
        putText("endPos", mark.endPos)
        putText("titleText", mark.titleText)
        putText("posText", mark.posText)
        putText("snippetText", mark.snippetText)
        putText("commentText", mark.commentText)
        put("readingTime", mark.readingTime)
    }

    private fun toJson(session: ReadingHistoryEntry) = buildJsonObject {
        put("fingerprint", session.fingerprint)
        put("startTime", session.startTime)
        put("duration", session.duration)
        if (session.wordsTime > 0) {
            put("words", session.words)
            put("wordsTime", session.wordsTime)
        }
    }

    /** Older apps would take a null for the word "null". */
    private fun JsonObjectBuilder.putText(key: String, value: String?) {
        if (value != null) put(key, value)
    }

    private fun fromJson(root: JsonElement, versionOfHeader: Int?): BackupContents {
        if (root is JsonArray) return BackupContents(booksOf(root), version = versionOfHeader ?: 0)
        if (root !is JsonObject) throw SerializationException("neither an object nor a list")
        val version = versionOfHeader ?: root.number("version")?.toInt() ?: 1
        val settings = (root["settings"] as? JsonObject)?.let { values ->
            val sizes = (root["sizes"] as? JsonObject)?.let { all -> all.keys.mapNotNull { key -> all.number(key)?.let { key to it.toFloat() } }.toMap() }
            BackupSettings.read(values.mapNotNull { (key, value) -> settingOf(value)?.let { key to it } }.toMap(), sizes, version)
        }
        return BackupContents(booksOf(root["books"]), sessionsOf(root["sessions"]), settings, iconsOf(root["seriesIcons"]), version)
    }

    private fun settingOf(value: JsonElement): Any? = when (value) {
        JsonNull -> null
        is JsonPrimitive -> value.content
        is JsonArray -> value.mapNotNullTo(LinkedHashSet()) { (it as? JsonPrimitive)?.content?.trim()?.ifEmpty { null } }
        is JsonObject -> null
    }

    private fun booksOf(list: JsonElement?): List<BookInfo> = objectsOf(list).map { item ->
        BookInfo().apply {
            fileInfo.fingerprint = item.text("fingerprint")
            fileInfo.fileName = item.text("fileName")
            format = DocumentFormat.byExtension(fileInfo.fileName.orEmpty()) ?: DocumentFormat.NONE
            title = item.text("title")
            authorsOf(item["authors"])?.let { authors = it }
            series = item.text("series")
            seriesNumber = item.number("seriesNumber")?.toInt()
            language = item.text("language")
            description = item.text("description")
            readingStatus = BookInfo.ReadingStatus.byOrdinal(item.number("status")?.toInt() ?: 0)
            rating = item.number("rating")?.toInt() ?: 0
            if (item["bookmarks"] is JsonArray) setBookmarks(objectsOf(item["bookmarks"]).map(::bookmarkOf))
        }
    }

    /** In the first versions they were one text. */
    private fun authorsOf(value: JsonElement?): Set<String>? = when (value) {
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.content }
        is JsonPrimitive -> if (value == JsonNull) emptyList() else value.content.split("|")
        else -> emptyList()
    }.mapNotNullTo(LinkedHashSet()) { author -> author.trim().ifEmpty { null } }.ifEmpty { null }

    private fun bookmarkOf(item: JsonObject) = Bookmark().apply {
        type = item.number("type")?.toInt() ?: 0
        percent = item.number("percent")?.toInt() ?: 0
        timeStamp = item.number("timeStamp")?.toLong() ?: 0L
        startPos = item.text("startPos")
        endPos = item.text("endPos")
        titleText = item.text("titleText")
        posText = item.text("posText")
        snippetText = item.text("snippetText")
        setCommentText(item.text("commentText"))
        readingTime = item.number("readingTime")?.toLong() ?: 0L
    }

    private fun sessionsOf(list: JsonElement?): List<ReadingHistoryEntry> = objectsOf(list).mapNotNull { item ->
        val fingerprint = item.text("fingerprint") ?: return@mapNotNull null
        ReadingHistoryEntry(
            fingerprint, item.number("startTime")?.toLong() ?: 0L, item.number("duration")?.toLong() ?: 0L,
            item.number("words")?.toInt() ?: 0, item.number("wordsTime")?.toLong() ?: 0L
        )
    }

    private fun iconsOf(list: JsonElement?): List<SeriesIconEntry> = objectsOf(list).mapNotNull { item ->
        try {
            json.decodeFromJsonElement<SeriesIconEntry>(item)
        } catch (e: IllegalArgumentException) {
            log.warn("cannot read the icon of a series: ${e.message?.take(120)}")
            null
        }
    }

    private fun objectsOf(list: JsonElement?): List<JsonObject> = (list as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it != JsonNull }?.content?.ifBlank { null }

    private fun JsonObject.number(key: String): Number? = (this[key] as? JsonPrimitive)?.content?.let { it.toLongOrNull() ?: it.toDoubleOrNull() }
}
