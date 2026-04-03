package org.eu.nl.syu.yareader.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.io.OutputStreamWriter
import java.util.LinkedHashSet
import org.json.JSONArray
import org.json.JSONObject
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.Bookmark
import org.eu.nl.syu.yareader.DocumentFormat

object ReadingInfoBackup {
    const val CURRENT_SCHEMA_VERSION = 2

    private const val KEY_VERSION = "version"
    private const val KEY_BOOKS = "books"
    private const val KEY_SETTINGS = "settings"
    private const val KEY_AUTHORS = "authors"

    data class ReadingBackup(
        val books: List<BookInfo>,
        val settings: JSONObject?,
        val version: Int
    )

    fun toJson(
        books: Collection<BookInfo>,
        settings: JSONObject?,
        options: ReadingInfoExportOptions = ReadingInfoExportOptions()
    ): JSONObject {
        val root = JSONObject()
        root.put(KEY_VERSION, CURRENT_SCHEMA_VERSION)
        root.put(KEY_BOOKS, booksToJson(books, options))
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
        return try {
            context.contentResolver.openOutputStream(uri)?.use { os ->
                BufferedWriter(OutputStreamWriter(os)).use { writer ->
                    writer.write(jsonString)
                }
            } != null
        } catch (_: Exception) {
            false
        }
    }

    fun writeJson(context: Context, uri: Uri, json: JSONObject): Boolean {
        return writeJsonString(context, uri, json.toString(2))
    }

    fun writeJson(file: File, json: JSONObject): Boolean {
        return writeJsonString(file, json.toString(2))
    }

    fun writeJsonString(file: File, jsonString: String): Boolean {
        return try {
            file.parentFile?.mkdirs()
            BufferedWriter(FileWriter(file)).use { writer ->
                writer.write(jsonString)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun settingsToJson(sharedPreferences: SharedPreferences): JSONObject {
        val settingsJson = JSONObject()
        for ((key, value) in sharedPreferences.all) {
            if (value is Set<*>) {
                val array = JSONArray()
                value.filterIsInstance<String>().forEach { array.put(it) }
                settingsJson.put(key, array)
            } else {
                settingsJson.put(key, value)
            }
        }
        return settingsJson
    }

    fun applySettings(editor: SharedPreferences.Editor, settingsJson: JSONObject) {
        for (key in settingsJson.keys()) {
            val value = settingsJson.get(key)
            when (value) {
                JSONObject.NULL -> editor.remove(key)
                is Boolean -> editor.putString(key, value.toString())
                is Byte, is Short, is Int, is Long, is Float, is Double, is Number -> editor.putString(key, value.toString())
                is JSONArray -> {
                    val values = LinkedHashSet<String>(value.length())
                    for (i in 0 until value.length()) {
                        val item = value.optString(i).trim()
                        if (item.isNotEmpty()) values.add(item)
                    }
                    editor.putStringSet(key, values)
                }
                is String -> editor.putString(key, value)
                else -> editor.putString(key, value.toString())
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

    fun parse(jsonString: String): ReadingBackup {
        val trimmed = jsonString.trim()
        if (trimmed.startsWith("{")) {
            val rootJson = JSONObject(trimmed)
            val version = rootJson.optInt(KEY_VERSION, 1)
            val booksArray = rootJson.optJSONArray(KEY_BOOKS) ?: JSONArray()
            return ReadingBackup(
                books = parseBooksArray(booksArray),
                settings = rootJson.optJSONObject(KEY_SETTINGS),
                version = version
            )
        }

        val booksArray = JSONArray(trimmed)
        return ReadingBackup(
            books = parseBooksArray(booksArray),
            settings = null,
            version = 0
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

    fun parseSettings(settingsJson: JSONObject): Map<String, Any?> {
        val res = LinkedHashMap<String, Any?>()
        for (key in settingsJson.keys()) {
            res[key] = settingsJson.get(key)
        }
        return res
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
