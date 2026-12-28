/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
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

package org.eu.nl.syu.yareader.db

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseUtils
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteStatement
import android.provider.BaseColumns
import org.eu.nl.syu.genrescollection.GenreRecord
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.backup.ReadingInfoBackup
import org.eu.nl.syu.yareader.image.CoverImageUtils
import org.eu.nl.syu.yareader.library.isBookFileExists
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudioSeries
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import java.io.Closeable
import java.util.regex.Pattern
import java.io.File


class DBWrapper(private val db: SQLiteDatabase, private val context: Context) : Closeable {

    private var mDirectoryInsertStmt: SQLiteStatement? = null
    private var mSeriesInsertStmt: SQLiteStatement? = null
    private var mAuthorInsertStmt: SQLiteStatement? = null
    private var mKeywordInsertStmt: SQLiteStatement? = null
    private var mUnsupportedGenreInsertStmt: SQLiteStatement? = null

    private val mAuthorsHandbook = Handbook()
    private val mSeriesHandbook = Handbook()
    private val mKeywordsHandbook = Handbook()
    private val mUnsupportedGenresHandbook = Handbook()
    private val mDirectoriesHandbook = Handbook()

    private var mAudiobookCache: List<AudiobookInfo>? = null
    private var mAudiobookCacheById: Map<Long, AudiobookInfo> = emptyMap()

    private fun Cursor.getStringWithNull(columnIndex: Int): String? {
        if (this.isNull(columnIndex))
            return null
        return this.getString(columnIndex)
    }

    private fun Cursor.getIntWithNull(columnIndex: Int): Int? {
        if (this.isNull(columnIndex))
            return null
        return this.getInt(columnIndex)
    }

    private fun Cursor.getIntAllowNull(columnIndex: Int, replacement: Int = 0): Int {
        if (this.isNull(columnIndex))
            return replacement
        return this.getInt(columnIndex)
    }

    private fun Cursor.getLongWithNull(columnIndex: Int): Long? {
        if (this.isNull(columnIndex))
            return null
        return this.getLong(columnIndex)
    }

    private fun Cursor.getLongAllowNull(columnIndex: Int, replacement: Long = 0): Long {
        if (this.isNull(columnIndex))
            return replacement
        return this.getLong(columnIndex)
    }

    private fun Cursor.getBlobWithNull(columnIndex: Int): ByteArray? {
        if (this.isNull(columnIndex))
            return null
        return this.getBlob(columnIndex)
    }

    override fun close() {
        try {
            mDirectoryInsertStmt?.close()
            mSeriesInsertStmt?.close()
            mAuthorInsertStmt?.close()
            mKeywordInsertStmt?.close()
            mUnsupportedGenreInsertStmt?.close()
        } catch (_: Exception) {
        }
        mAuthorsHandbook.clear()
        mSeriesHandbook.clear()
        mKeywordsHandbook.clear()
        mDirectoriesHandbook.clear()
        db.close()
    }

    private fun cacheAudiobooks(audiobooks: List<AudiobookInfo>) {
        mAudiobookCache = audiobooks
        mAudiobookCacheById = audiobooks.mapNotNull { audiobook ->
            audiobook.id?.let { it to audiobook }
        }.toMap()
    }

    private fun invalidateAudiobookCache() {
        mAudiobookCache = null
        mAudiobookCacheById = emptyMap()
    }

    /**
     * Load book information from database by path name.
     * @param fileInfo file information
     * @return if successful, a BookInfo object that contains all information about the book: authors, title, series, genres, bookmarks, etc., null otherwise.
     */
    fun loadBookInfo(fileInfo: FileInfo): BookInfo? {
        try {
            val bookInfo = BookInfo(FileInfo(fileInfo))
            if (loadByPathname(bookInfo)) {
                loadBookmarks(bookInfo)
                return bookInfo
            }
        } catch (e: Exception) {
            log.error("loadBookInfo() failed", e)
        }
        return null
    }

    /**
     * Save book information to database
     * @param bookInfo book to be saved
     * @return true if book information successfully saved, false otherwise.
     *
     * When you save information about a book, all bookmarks for that book are also saved.
     * In addition, when saving, if necessary, the reference book of authors is replenished.
     * Either all of it is saved or nothing, unless this is a part of a bigger transaction: then the caller decides.
     */
    fun saveBookInfo(bookInfo: BookInfo): Boolean =
        saveTogether(listOf(bookInfo)) { saveBookInfoParts(bookInfo) }

    /**
     * Save many books. One transaction for all is much faster than one for each: every one waits for the storage.
     * @return which books were saved
     */
    fun saveBookInfos(books: Collection<BookInfo>): Map<BookInfo, Boolean> {
        if (saveTogether(books) { books.all { saveBookInfoParts(it) } })
            return books.associateWith { true }
        // One of them can't be saved. The others can.
        return books.associateWith { saveBookInfo(it) }
    }

    /**
     * Runs [save] in one transaction and undoes everything if it returns false or throws.
     * Within another transaction it only runs [save]: undoing a part would undo the whole.
     */
    private fun saveTogether(books: Collection<BookInfo>, save: () -> Boolean): Boolean {
        if (db.inTransaction()) return save()
        val newBooks = books.filter { it.id == null }
        val newBookmarks = books.flatMap { book -> book.allBookmarks.filter { it.id == null } }
        var saved = false
        try {
            db.beginTransaction()
            try {
                saved = save()
                if (saved) db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            log.error("saving failed, nothing is changed", e)
            saved = false
        }
        if (!saved) {
            // These ids are gone, or belong to something else soon
            newBooks.forEach { it.id = null }
            newBookmarks.forEach { it.id = null }
            loadHandbooks()
        }
        return saved
    }

    private fun saveBookInfoParts(bookInfo: BookInfo): Boolean {
        var res = false
        try {
            // save main data
            res = saveMainBookInfo(bookInfo)
            if (res) {
                // save bookmarks
                val existingBookmarks: HashMap<String, Bookmark> = loadBookmarksHash(bookInfo)
                var changed = 0
                var removed = 0
                var added = 0
                var failed = 0
                for (bmk in bookInfo.allBookmarks) {
                    val existing = existingBookmarks[bmk.uniqueKey]
                    if (existing != null) {
                        bmk.id = existing.id
                        if (bmk != existing) {
                            if (saveBookmark(bookInfo.id!!, bmk))
                                changed++
                            else
                                failed++
                        }
                        existingBookmarks.remove(bmk.uniqueKey) // saved
                    } else {
                        // create new
                        if (saveBookmark(bookInfo.id!!, bmk))
                            added++
                        else
                            failed++
                    }
                }
                if (existingBookmarks.isNotEmpty()) {
                    // remove bookmarks that are missing in the new object
                    for ((_, bmk) in existingBookmarks.entries) {
                        if (deleteBookmark(bmk))
                            removed++
                        else
                            failed++
                    }
                }
                if (added + changed + removed > 0)
                    log.info("bookmarks: added:$added, updated: $changed, removed:$removed, failed:$failed")
            }
            if (res) {
                bookInfo.id?.let { clearOverviewCacheByBookId(it) }
            }
        } catch (e: Exception) {
            log.error("saveBookInfo() failed", e)
            res = false
        }
        return res
    }

    /**
     * Delete book record from database
     * @param bookInfo book to be deleted
     * @return ID of the deleted book if successful, null otherwise.
     */
    fun removeBookInfo(bookInfo: BookInfo): Long? {
        val bookId: Long? = getBookId(bookInfo)
        var res = false
        bookId?.let { id ->
            try {
                db.beginTransaction()
                db.delete(
                    DBContract.BookCoverTable.TABLE_NAME,
                    "${DBContract.BookCoverTable.COLUMN_NAME_BOOK}=?",
                    arrayOf("$id")
                )
                db.delete(
                    DBContract.BookmarkTable.TABLE_NAME,
                    "${DBContract.BookmarkTable.COLUMN_NAME_BOOK}=?",
                    arrayOf("$id")
                )
                db.delete(
                    DBContract.BookAuthorTable.TABLE_NAME,
                    "${DBContract.BookAuthorTable.COLUMN_NAME_BOOK}=?",
                    arrayOf("$id")
                )
                db.delete(
                    DBContract.BookKeywordTable.TABLE_NAME,
                    "${DBContract.BookKeywordTable.COLUMN_NAME_BOOK}=?",
                    arrayOf("$id")
                )
                db.delete(
                    DBContract.BookGenreTable.TABLE_NAME,
                    "${DBContract.BookGenreTable.COLUMN_NAME_BOOK}=?",
                    arrayOf("$id")
                )
                db.delete(
                    DBContract.BookUnsupportedGenreTable.TABLE_NAME,
                    "${DBContract.BookUnsupportedGenreTable.COLUMN_NAME_BOOK}=?",
                    arrayOf("$id")
                )
                db.delete(
                    DBContract.BookTable.TABLE_NAME,
                    "${BaseColumns._ID}=?",
                    arrayOf("$id")
                )
                db.delete(
                    DBContract.CurrentBookTable.TABLE_NAME,
                    "${DBContract.CurrentBookTable.COLUMN_NAME_FILEPATH}=?",
                    arrayOf(bookInfo.fileInfo.pathNameWA)
                )
                db.setTransactionSuccessful()
                res = true
            } catch (e: Exception) {
                log.error("deleteBookInfo() failed", e)
            } finally {
                db.endTransaction()
            }
            if (res) {
                clearOverviewCacheByBookId(id)
            }
        }
        return if (res) bookId else null
    }

    /**
     * Find books by fingerprint or by book metadata (if fingerprint not specified)
     * @param bookInfo book metadata
     * @return BookInfo collection if any books are found, null otherwise
     */
    fun findBooks(bookInfo: BookInfo): Collection<BookInfo>? {
        var resList: Collection<BookInfo>? = null
        if (bookInfo.id != null) {
            resList = findBooksBy("${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}", bookInfo.id)
        }
        if (null == resList && bookInfo.fileInfo.fingerprint?.isNotEmpty() == true)
            resList = findBooksBy(
                "${DBContract.BookTable.TABLE_NAME}.${DBContract.BookTable.COLUMN_NAME_FINGERPRINT}",
                bookInfo.fileInfo.fingerprint
            )
        if (null == resList)
            resList = findBooksByMetadata(bookInfo)
        if (resList != null) {
            for (bi in resList) {
                loadBookmarks(bi)
            }
        }
        return resList
    }

    /**
     * Find book by path
     * @param path full path to book
     * @return BookInfo collection if any books are found, null otherwise
     */
    fun findBooksByPathName(path: String): Collection<BookInfo>? {
        val resList: Collection<BookInfo>? =
            findBooksBy("${DBContract.BookTable.TABLE_NAME}.${DBContract.BookTable.COLUMN_NAME_FILEPATH}", path)?.also {
                for (bi in it) {
                    loadBookmarks(bi)
                }
            }
        return resList
    }

    /**
     * Find book by fingerprint
     * @param fingerprint fingerprint to search
     * @return BookInfo collection if any books are found, null otherwise
     */
    fun findBooksByFingerprint(fingerprint: String): Collection<BookInfo>? {
        val resList: Collection<BookInfo>? =
            findBooksBy(
                "${DBContract.BookTable.TABLE_NAME}.${DBContract.BookTable.COLUMN_NAME_FINGERPRINT}",
                fingerprint
            )?.also {
                for (bi in it) {
                    loadBookmarks(bi)
                }
            }
        return resList
    }

    /**
     * Get book cover image data
     * @param bookInfo book information for which to get the book cover image
     * @return book cover image data if found, null - otherwise
     */
    fun getBookCoverData(bookInfo: BookInfo): ByteArray? {
        var bookId = bookInfo.id
        if (null == bookId) {
            val books = findBooks(bookInfo)
            if (null != books) {
                val iter = books.iterator()
                if (iter.hasNext()) {
                    val book0 = iter.next()
                    bookId = book0.id
                }
            }
        }
        if (null == bookId) {
            // No books found with this metadata
            return null
        }
        var coverData: ByteArray? = null
        try {
            db.rawQuery(
                "SELECT ${DBContract.BookCoverTable.COLUMN_NAME_COVER_DATA} " +
                        "FROM ${DBContract.BookCoverTable.TABLE_NAME} " +
                        "WHERE ${DBContract.BookCoverTable.COLUMN_NAME_BOOK}=$bookId",
                null
            ).use { rs ->
                if (rs.moveToFirst()) {
                    if (!rs.isNull(0)) {
                        coverData = rs.getBlob(0)
                    }
                }
            }
        } catch (e: SQLException) {
            log.error("getBookCoverData() error", e)
        }
        return coverData
    }

    /**
     * Save book cover image data
     * @param bookInfo book information for which to get the book cover image
     * @return true if successfully, false - otherwise.
     */
    fun saveBookCoverData(bookInfo: BookInfo, data: ByteArray?): Boolean {
        var bookId = bookInfo.id
        if (null == bookId) {
            val books = findBooks(bookInfo)
            if (null != books) {
                val iter = books.iterator()
                if (iter.hasNext()) {
                    val book0 = iter.next()
                    bookId = book0.id
                }
            }
        }
        if (null == bookId) {
            // No books found with this metadata
            return false
        }
        val storedData = data?.let { CoverImageUtils.limitSize(it) }
        var res = false
        try {
            db.beginTransaction()
            if (null == storedData) {
                db.execSQL(
                    "DELETE FROM ${DBContract.BookCoverTable.TABLE_NAME} " +
                            "WHERE ${DBContract.BookCoverTable.COLUMN_NAME_BOOK}=$bookId"
                )
                db.setTransactionSuccessful()
                res = true
            } else {
                val countStmt = db.compileStatement(
                    "SELECT COUNT(*) FROM ${DBContract.BookCoverTable.TABLE_NAME} " +
                            "WHERE ${DBContract.BookCoverTable.COLUMN_NAME_BOOK}=$bookId"
                )
                val count = countStmt.simpleQueryForLong()
                val stmt = if (count > 0) {
                    db.compileStatement(
                        "UPDATE ${DBContract.BookCoverTable.TABLE_NAME} " +
                                "SET ${DBContract.BookCoverTable.COLUMN_NAME_COVER_DATA}=? " +
                                "WHERE ${DBContract.BookCoverTable.COLUMN_NAME_BOOK}=$bookId"
                    )
                } else {
                    db.compileStatement(
                        "INSERT INTO ${DBContract.BookCoverTable.TABLE_NAME} " +
                                "(${DBContract.BookCoverTable.COLUMN_NAME_BOOK}, " +
                                "${DBContract.BookCoverTable.COLUMN_NAME_COVER_DATA})" +
                                "VALUES ($bookId, ?)"
                    )
                }
                stmt.bindBlob(1, storedData)
                res = (1 == stmt.executeUpdateDelete())
                if (res)
                    db.setTransactionSuccessful()
            }
        } catch (e: SQLException) {
            log.error("saveBookCoverData(): $e")
        } finally {
            db.endTransaction()
        }
        return res
    }

    /**
     * Delete all stored book cover images so they will be re-extracted on next access.
     * @return true if successful
     */
    fun clearAllBookCovers(): Boolean {
        return try {
            db.execSQL("DELETE FROM ${DBContract.BookCoverTable.TABLE_NAME}")
            true
        } catch (e: SQLException) {
            log.error("clearAllBookCovers(): $e")
            false
        }
    }

    fun loadOverviewCacheRecord(cacheKey: String): OverviewCacheRecord? {
        return try {
            db.rawQuery(
                "${DBContract.OverviewCacheTable.SQL_QUERY_ALL} WHERE ${DBContract.OverviewCacheTable.COLUMN_NAME_CACHE_KEY}=? LIMIT 1",
                arrayOf(cacheKey)
            ).use { cursor ->
                if (!cursor.moveToFirst()) return null
                OverviewCacheRecord(
                    cacheKey = cursor.getStringWithNull(0) ?: return null,
                    cacheType = cursor.getStringWithNull(1) ?: return null,
                    bookId = cursor.getLongWithNull(2),
                    pathKey = cursor.getStringWithNull(3) ?: return null,
                    modificationTime = cursor.getLong(4),
                    isDarkTheme = cursor.getInt(5) != 0,
                    swatchCode = cursor.getStringWithNull(6).orEmpty(),
                    brightnessCode = cursor.getStringWithNull(7).orEmpty(),
                    schemaVersion = cursor.getInt(8),
                    payload = cursor.getStringWithNull(9).orEmpty(),
                    bitmapData = cursor.getBlobWithNull(10),
                    updatedAt = cursor.getLong(11)
                )
            }
        } catch (e: SQLException) {
            log.error("loadOverviewCacheRecord() error", e)
            null
        }
    }

    fun loadRecentOverviewCacheRecords(maxCount: Int): Collection<OverviewCacheRecord>? {
        val resList = ArrayList<OverviewCacheRecord>()
        val query = "SELECT " +
            "  ${DBContract.OverviewCacheTable.COLUMN_NAME_CACHE_KEY}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_CACHE_TYPE}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_BOOK_ID}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_PATH_KEY}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_MODIFICATION_TIME}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_IS_DARK_THEME}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_SWATCH_CODE}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_BRIGHTNESS_CODE}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_SCHEMA_VERSION}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_PAYLOAD}" +
            ", ${DBContract.OverviewCacheTable.COLUMN_NAME_UPDATED_AT}" +
            " FROM ${DBContract.OverviewCacheTable.TABLE_NAME}" +
            " ORDER BY ${DBContract.OverviewCacheTable.COLUMN_NAME_UPDATED_AT} DESC LIMIT $maxCount"
        try {
            db.rawQuery(query, null).use { cursor ->
                if (cursor.moveToFirst()) {
                    do {
                        resList.add(
                            OverviewCacheRecord(
                                cacheKey = cursor.getStringWithNull(0).orEmpty(),
                                cacheType = cursor.getStringWithNull(1).orEmpty(),
                                bookId = cursor.getLongWithNull(2),
                                pathKey = cursor.getStringWithNull(3).orEmpty(),
                                modificationTime = cursor.getLong(4),
                                isDarkTheme = cursor.getInt(5) != 0,
                                swatchCode = cursor.getStringWithNull(6).orEmpty(),
                                brightnessCode = cursor.getStringWithNull(7).orEmpty(),
                                schemaVersion = cursor.getInt(8),
                                payload = cursor.getStringWithNull(9).orEmpty(),
                                bitmapData = null,
                                updatedAt = cursor.getLong(10)
                            )
                        )
                    } while (cursor.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadRecentOverviewCacheRecords() error", e)
        }
        return resList
    }

    fun saveOverviewCacheRecord(record: OverviewCacheRecord): Boolean {
        return try {
            val values = ContentValues().apply {
                put(DBContract.OverviewCacheTable.COLUMN_NAME_CACHE_KEY, record.cacheKey)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_CACHE_TYPE, record.cacheType)
                record.bookId?.let { put(DBContract.OverviewCacheTable.COLUMN_NAME_BOOK_ID, it) } ?: putNull(DBContract.OverviewCacheTable.COLUMN_NAME_BOOK_ID)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_PATH_KEY, record.pathKey)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_MODIFICATION_TIME, record.modificationTime)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_IS_DARK_THEME, if (record.isDarkTheme) 1 else 0)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_SWATCH_CODE, record.swatchCode)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_BRIGHTNESS_CODE, record.brightnessCode)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_SCHEMA_VERSION, record.schemaVersion)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_PAYLOAD, record.payload)
                record.bitmapData?.let { put(DBContract.OverviewCacheTable.COLUMN_NAME_BITMAP_DATA, it) } ?: putNull(DBContract.OverviewCacheTable.COLUMN_NAME_BITMAP_DATA)
                put(DBContract.OverviewCacheTable.COLUMN_NAME_UPDATED_AT, record.updatedAt)
            }
            db.insertWithOnConflict(
                DBContract.OverviewCacheTable.TABLE_NAME,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            ) != -1L
        } catch (e: SQLException) {
            log.error("saveOverviewCacheRecord() failed", e)
            false
        }
    }

    fun clearOverviewCache(): Boolean {
        return try {
            db.execSQL("DELETE FROM ${DBContract.OverviewCacheTable.TABLE_NAME}")
            true
        } catch (e: SQLException) {
            log.error("clearOverviewCache(): $e")
            false
        }
    }

    fun clearOverviewCacheByBookId(bookId: Long): Boolean {
        return try {
            db.delete(
                DBContract.OverviewCacheTable.TABLE_NAME,
                "${DBContract.OverviewCacheTable.COLUMN_NAME_BOOK_ID}=?",
                arrayOf(bookId.toString())
            ) >= 0
        } catch (e: SQLException) {
            log.error("clearOverviewCacheByBookId(): $e")
            false
        }
    }

    fun clearOverviewCacheByPathKey(pathKey: String): Boolean {
        return try {
            db.delete(
                DBContract.OverviewCacheTable.TABLE_NAME,
                "${DBContract.OverviewCacheTable.COLUMN_NAME_PATH_KEY}=?",
                arrayOf(pathKey)
            ) >= 0
        } catch (e: SQLException) {
            log.error("clearOverviewCacheByPathKey(): $e")
            false
        }
    }

    fun clearOverviewCacheByType(cacheType: String): Boolean {
        return try {
            db.delete(
                DBContract.OverviewCacheTable.TABLE_NAME,
                "${DBContract.OverviewCacheTable.COLUMN_NAME_CACHE_TYPE}=?",
                arrayOf(cacheType)
            ) >= 0
        } catch (e: SQLException) {
            log.error("clearOverviewCacheByType(): $e")
            false
        }
    }

    /**
     * Load recent books list (with bookmarks)
     * @param maxCount is max number of recent books to get
     * @return list of loaded books
     */
    fun loadRecentBooks(maxCount: Int): Collection<BookInfo>? {
        val resList = ArrayList<BookInfo>()
        val tailClause = StringBuilder(" WHERE")
        tailClause.append(" ${DBContract.BookTable.COLUMN_NAME_LAST_VISITED_TIME}>0")
        tailClause.append(" ORDER BY ${DBContract.BookTable.COLUMN_NAME_LAST_VISITED_TIME}")
        tailClause.append(" DESC LIMIT $maxCount")
        try {
            db.rawQuery("${DBContract.BookTable.SQL_QUERY_ALL} $tailClause", null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val bi = BookInfo()
                        readBookInfoFromCursor(bi, rs)
                        resList.add(bi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadRecentBooks() error", e)
        }
        loadBookmarksOfAll(resList)
        return resList
    }

    /**
     * @return paths of all books in the library
     */
    fun loadBookPaths(): Set<String> {
        val paths = HashSet<String>()
        try {
            db.rawQuery(
                "SELECT ${DBContract.BookTable.COLUMN_NAME_FILEPATH} FROM ${DBContract.BookTable.TABLE_NAME}",
                null
            ).use { rs ->
                while (rs.moveToNext())
                    paths.add(rs.getString(0))
            }
        } catch (e: SQLException) {
            log.error("loadBookPaths() error", e)
        }
        return paths
    }

    fun loadMissingBooks(): Collection<BookInfo>? {
        val resList = ArrayList<BookInfo>()
        try {
            db.rawQuery(
                "${DBContract.BookTable.SQL_QUERY_ALL} WHERE ${DBContract.BookTable.COLUMN_NAME_FILE_MISSING} != 0",
                null
            ).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val bi = BookInfo()
                        readBookInfoFromCursor(bi, rs)
                        resList.add(bi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadMissingBooks() error", e)
        }
        loadBookmarksOfAll(resList)
        return if (resList.isEmpty()) null else resList
    }

    private fun loadBookById(bookInfo: BookInfo, bookId: Long): Boolean {
        return findBookBy(bookInfo, "${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}", bookId)
    }

    fun updateBookPathByFingerprint(fingerprint: String, newPath: String, newDirPath: String?, newFileName: String?): Boolean {
        if (fingerprint.isEmpty() || newPath.isEmpty()) return false
        return try {
            val bookId = findBooksBy("${DBContract.BookTable.TABLE_NAME}.${DBContract.BookTable.COLUMN_NAME_FINGERPRINT}", fingerprint)?.firstOrNull()?.id
            val cv = ContentValues().apply {
                put(DBContract.BookTable.COLUMN_NAME_FILEPATH, newPath)
                put(DBContract.BookTable.COLUMN_NAME_DIRECTORY, getDirectoryId(newDirPath))
                put(DBContract.BookTable.COLUMN_NAME_FILENAME, newFileName)
                put(DBContract.BookTable.COLUMN_NAME_FILE_MISSING, 0)
            }
            db.update(
                DBContract.BookTable.TABLE_NAME,
                cv,
                "${DBContract.BookTable.COLUMN_NAME_FINGERPRINT}=?",
                arrayOf(fingerprint)
            ).also { updated ->
                if (updated > 0 && bookId != null) {
                    clearOverviewCacheByBookId(bookId)
                }
            } > 0
        } catch (e: Exception) {
            log.error("updateBookPathByFingerprint() failed", e)
            false
        }
    }

    fun markBookMissing(bookId: Long): Boolean {
        return try {
            val cv = ContentValues().apply { put(DBContract.BookTable.COLUMN_NAME_FILE_MISSING, 1) }
            db.update(DBContract.BookTable.TABLE_NAME, cv, "${BaseColumns._ID}=?", arrayOf("$bookId")) > 0
        } catch (e: Exception) {
            log.error("markBookMissing() failed", e)
            false
        }
    }

    fun clearBookMissing(bookId: Long): Boolean {
        return try {
            val cv = ContentValues().apply { put(DBContract.BookTable.COLUMN_NAME_FILE_MISSING, 0) }
            db.update(DBContract.BookTable.TABLE_NAME, cv, "${BaseColumns._ID}=?", arrayOf("$bookId")) > 0
        } catch (e: Exception) {
            log.error("clearBookMissing() failed", e)
            false
        }
    }

    fun setBookEncryption(bookId: Long, encryption: BookEncryption): Boolean {
        return try {
            val cv = ContentValues().apply { put(DBContract.BookTable.COLUMN_NAME_ENCRYPTION, encryption.id) }
            db.update(DBContract.BookTable.TABLE_NAME, cv, "${BaseColumns._ID}=?", arrayOf("$bookId")) > 0
        } catch (e: Exception) {
            log.error("setBookEncryption() failed", e)
            false
        }
    }

    /**
     * Records which books have lost their file and which ones have it again.
     *
     * @param foundPaths all books that are in the sync folder now, as "stream:/..."
     * @return how many books have changed
     */
    fun updateMissingBooks(foundPaths: Set<String>): Int {
        var changed = 0
        for (book in loadBookList(DBService.BooksSorting(), DBService.BookFilters()).orEmpty()) {
            val path = book.fileInfo.pathNameWA?.removePrefix("/") ?: continue
            val isInSyncFolder = path.startsWith("stream:/")
            val isListed = path.substringBefore(FileInfo.ARC_SEPARATOR) in foundPaths
            // Outside of that folder a file may only be out of reach: there it counts as lost if its own
            // folder can be read. Looking again is slow, so it is only done for a book that would get lost now.
            if (!isListed && isInSyncFolder && book.isFileMissing) continue
            if (!isListed && !isInSyncFolder && !book.isFileMissing && !isGoneFromItsFolder(book)) continue
            val isFound = isListed || book.isBookFileExists(context)
            if (isFound != book.isFileMissing) continue
            val id = book.id ?: continue
            if (if (isFound) clearBookMissing(id) else markBookMissing(id)) changed++
        }
        return changed
    }

    private fun isGoneFromItsFolder(book: BookInfo): Boolean {
        val path = book.fileInfo.pathNameWA?.substringBefore(FileInfo.ARC_SEPARATOR)?.takeIf { it.startsWith("/") } ?: return false
        val file = File(path)
        return !file.exists() && file.parentFile?.canRead() == true
    }

    fun portBookInfo(sourceBookId: Long, targetBookId: Long): Boolean {
        if (sourceBookId == targetBookId) return false
        var moved = false
        db.beginTransaction()
        try {
            val source = BookInfo()
            val target = BookInfo()
            if (!loadBookById(source, sourceBookId) || !loadBookById(target, targetBookId)) return false
            loadBookmarks(source)
            loadBookmarks(target)
            target.title = source.title
            target.authors = source.authors
            target.series = source.series
            target.seriesNumber = source.seriesNumber
            target.keywords = source.keywords
            target.genresIds = source.genresIds
            target.unsupportedGenres = source.unsupportedGenres
            target.language = source.language
            target.description = source.description
            target.flags = source.flags
            target.domVersion = source.domVersion
            target.blockRenderingFlags = source.blockRenderingFlags
            target.readingStatus = source.readingStatus
            target.rating = source.rating
            target.extraData = source.extraData
            target.fileInfo.lastAccessTime = maxOf(target.fileInfo.lastAccessTime, source.fileInfo.lastAccessTime)
            // As new ones: the rows of the missing book are deleted with it
            source.lastPosition?.let { target.setLastPosition(Bookmark(it).apply { id = null }) }
            for (n in 0 until source.bookmarkCount)
                target.addBookmark(Bookmark(source.getBookmark(n)).apply { id = null })
            val expected = target.allBookmarks.mapTo(HashSet()) { it.uniqueKey }
            if (!saveBookInfo(target)) return false
            if (!loadBookmarksHash(target).keys.containsAll(expected)) {
                log.error("portBookInfo(): not all bookmarks were saved, nothing is moved")
                return false
            }
            // The time spent on it belongs to the book, not to the file. It would be deleted with the source.
            db.execSQL(
                "UPDATE ${DBContract.ReadingSessionTable.TABLE_NAME}" +
                    " SET ${DBContract.ReadingSessionTable.COLUMN_NAME_BOOK_ID}=?" +
                    " WHERE ${DBContract.ReadingSessionTable.COLUMN_NAME_BOOK_ID}=?",
                arrayOf<Any>(targetBookId, sourceBookId)
            )
            // Its cover may stand for its series
            db.execSQL(
                "UPDATE ${DBContract.SeriesCoverTable.TABLE_NAME} SET ${DBContract.SeriesCoverTable.COLUMN_NAME_BOOK}=?" +
                    ", ${DBContract.SeriesCoverTable.COLUMN_NAME_CHANGED}=? WHERE ${DBContract.SeriesCoverTable.COLUMN_NAME_BOOK}=?",
                arrayOf<Any>(targetBookId, System.currentTimeMillis(), sourceBookId)
            )
            val wasCurrent = getCurrentBook().let { it.isNotEmpty() && it == source.fileInfo.pathNameWA }
            if (removeBookInfo(source) == null) return false
            if (wasCurrent) target.fileInfo.pathNameWA?.let { setCurrentBook(it, Utils.timeStamp()) }
            db.setTransactionSuccessful()
            moved = true
        } catch (e: Exception) {
            log.error("portBookInfo() failed", e)
        } finally {
            db.endTransaction()
            if (!moved) loadHandbooks()
        }
        return moved
    }

    /**
     * Remove book from recent list
     * @param bookInfo book info to remove from recent list
     */
    fun removeBooksFromRecent(bookInfo: BookInfo): Boolean {
        var res = false
        val bookId = getBookId(bookInfo)
        bookId?.let { id ->
            try {
                res = db.update(
                    DBContract.BookTable.TABLE_NAME,
                    ContentValues(1).apply {
                        put(DBContract.BookTable.COLUMN_NAME_LAST_VISITED_TIME, 0)
                    },
                    "${BaseColumns._ID}=?",
                    arrayOf("$id")
                ) > 0
            } catch (e: Exception) {
                log.error("removeBooksFromRecent():", e)
            }
        }
        return res
    }

    /**
     * Load filtered book list (with bookmarks)
     * @param sorting book sorting attribute
     * @param filters book filters collection
     * @return book information collection
     */
    fun loadBookList(
        sorting: DBService.BooksSorting,
        filters: DBService.BookFilters
    ): Collection<BookInfo>? {
        val resList = ArrayList<BookInfo>()
        val joinClause = StringBuilder()
        val whereClause = StringBuilder()
        val sortClause = StringBuilder()
        var insertDistinctClause = false
        var haveBookAuthorJoin = false
        var haveAuthorJoin = false
        var haveBookGenreJoin = false
        var haveUnsupportedBookGenreJoin = false
        var haveBookKeywordJoin = false
        var haveKeywordJoin = false
        val categoryConditions = linkedMapOf<String, MutableList<String>>()

        fun addCategoryCondition(category: String, condition: String) {
            categoryConditions.getOrPut(category) { mutableListOf() }.add(condition)
        }

        if (filters.isNotEmpty()) {
            for (filter in filters) {
                when (filter.filterField) {
                    DBService.BookFilterType.FilterAuthor -> {
                        insertDistinctClause = true
                        if (!haveBookAuthorJoin) {
                            joinClause.append(" LEFT JOIN ${DBContract.BookAuthorTable.TABLE_NAME} ON")
                            joinClause.append(" ${DBContract.BookAuthorTable.TABLE_NAME}.${DBContract.BookAuthorTable.COLUMN_NAME_BOOK}=${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}")
                            haveBookAuthorJoin = true
                        }
                        if (!haveAuthorJoin) {
                            joinClause.append(" INNER JOIN ${DBContract.AuthorTable.TABLE_NAME} ON")
                            joinClause.append(" ${DBContract.AuthorTable.TABLE_NAME}.${BaseColumns._ID}=${DBContract.BookAuthorTable.TABLE_NAME}.${DBContract.BookAuthorTable.COLUMN_NAME_AUTHOR}")
                            haveAuthorJoin = true
                        }
                        addCategoryCondition(
                            "author",
                            " ${DBContract.AuthorTable.TABLE_NAME}.${DBContract.AuthorTable.COLUMN_NAME_NAME} LIKE ${DatabaseUtils.sqlEscapeString("%${filter.filterValue}%")}"
                        )
                    }

                    DBService.BookFilterType.FilterAuthorId -> {
                        insertDistinctClause = true
                        if (!haveBookAuthorJoin) {
                            joinClause.append(" LEFT JOIN ${DBContract.BookAuthorTable.TABLE_NAME} ON")
                            joinClause.append(" ${DBContract.BookAuthorTable.TABLE_NAME}.${DBContract.BookAuthorTable.COLUMN_NAME_BOOK}=${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}")
                            haveBookAuthorJoin = true
                        }
                        addCategoryCondition(
                            "author",
                            " ${DBContract.BookAuthorTable.TABLE_NAME}.${DBContract.BookAuthorTable.COLUMN_NAME_AUTHOR}=${filter.filterValue}"
                        )
                    }

                    DBService.BookFilterType.FilterSeries -> {
                        addCategoryCondition(
                            "series",
                            " ${DBContract.SeriesTable.TABLE_NAME}.${DBContract.SeriesTable.COLUMN_NAME_NAME} LIKE ${DatabaseUtils.sqlEscapeString("%${filter.filterValue}%")}"
                        )
                    }

                    DBService.BookFilterType.FilterSeriesId -> {
                        addCategoryCondition(
                            "series",
                            " ${DBContract.SeriesTable.TABLE_NAME}.${BaseColumns._ID}=${filter.filterValue}"
                        )
                    }

                    DBService.BookFilterType.FilterGenreId -> {
                        val genreId = try {
                            filter.filterValue.toInt()
                        } catch (e: Exception) {
                            -1
                        }
                        if (genreId >= DBService.UnsupportedGenreIdBase) {
                            if (!haveUnsupportedBookGenreJoin) {
                                joinClause.append(" LEFT JOIN ${DBContract.BookUnsupportedGenreTable.TABLE_NAME} ON")
                                joinClause.append(" ${DBContract.BookUnsupportedGenreTable.TABLE_NAME}.${DBContract.BookUnsupportedGenreTable.COLUMN_NAME_BOOK}=${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}")
                                haveUnsupportedBookGenreJoin = true
                            }
                            addCategoryCondition(
                                "genre",
                                " ${DBContract.BookUnsupportedGenreTable.TABLE_NAME}.${DBContract.BookUnsupportedGenreTable.COLUMN_NAME_UNSUPPORTED_GENRE}=${genreId - DBService.UnsupportedGenreIdBase}"
                            )
                        } else {
                            if (!haveBookGenreJoin) {
                                joinClause.append(" LEFT JOIN ${DBContract.BookGenreTable.TABLE_NAME} ON")
                                joinClause.append(" ${DBContract.BookGenreTable.TABLE_NAME}.${DBContract.BookGenreTable.COLUMN_NAME_BOOK}=${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}")
                                haveBookGenreJoin = true
                            }
                            fun getChildGenreIdsList(list: MutableList<Int>, genre: GenreRecord) {
                                list.add(genre.id)
                                if (genre.hasChilds()) {
                                    for (child in genre.childs) {
                                        getChildGenreIdsList(list, child)
                                    }
                                }
                            }

                            val genresIds = mutableListOf<Int>()
                            val genre = GenresCollection.getInstance().byId(genreId)
                            genre?.let { getChildGenreIdsList(genresIds, genre) }
                            if (genresIds.isEmpty())
                                addCategoryCondition(
                                    "genre",
                                    " ${DBContract.BookGenreTable.TABLE_NAME}.${DBContract.BookGenreTable.COLUMN_NAME_GENRE}=$genreId"
                                )
                            else {
                                val genresIdsStr = StringBuilder()
                                val iter = genresIds.iterator()
                                while (iter.hasNext()) {
                                    genresIdsStr.append(iter.next().toString())
                                    if (iter.hasNext())
                                        genresIdsStr.append(",")
                                }
                                addCategoryCondition(
                                    "genre",
                                    " ${DBContract.BookGenreTable.TABLE_NAME}.${DBContract.BookGenreTable.COLUMN_NAME_GENRE} IN ($genresIdsStr)"
                                )
                            }
                        }
                    }

                    DBService.BookFilterType.FilterKeyword -> {
                        insertDistinctClause = true
                        if (!haveBookKeywordJoin) {
                            joinClause.append(" LEFT JOIN ${DBContract.BookKeywordTable.TABLE_NAME} ON")
                            joinClause.append(" ${DBContract.BookKeywordTable.TABLE_NAME}.${DBContract.BookKeywordTable.COLUMN_NAME_BOOK}=${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}")
                            haveBookKeywordJoin = true
                        }
                        if (!haveKeywordJoin) {
                            joinClause.append(" INNER JOIN ${DBContract.KeywordTable.TABLE_NAME} ON")
                            joinClause.append(" ${DBContract.KeywordTable.TABLE_NAME}.${BaseColumns._ID}=${DBContract.BookKeywordTable.TABLE_NAME}.${DBContract.BookKeywordTable.COLUMN_NAME_KEYWORD}")
                            haveKeywordJoin = true
                        }
                        addCategoryCondition(
                            "keyword",
                            " ${DBContract.KeywordTable.TABLE_NAME}.${DBContract.KeywordTable.COLUMN_NAME_NAME} LIKE ${DatabaseUtils.sqlEscapeString("%${filter.filterValue}%")}"
                        )
                    }

                    DBService.BookFilterType.FilterKeywordId -> {
                        insertDistinctClause = true
                        if (!haveBookKeywordJoin) {
                            joinClause.append(" LEFT JOIN ${DBContract.BookKeywordTable.TABLE_NAME} ON")
                            joinClause.append(" ${DBContract.BookKeywordTable.TABLE_NAME}.${DBContract.BookKeywordTable.COLUMN_NAME_BOOK}=${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}")
                            haveBookKeywordJoin = true
                        }
                        addCategoryCondition(
                            "keyword",
                            " ${DBContract.BookKeywordTable.TABLE_NAME}.${DBContract.BookKeywordTable.COLUMN_NAME_KEYWORD}=${filter.filterValue}"
                        )
                    }

                    DBService.BookFilterType.FilterLanguage -> {
                        addCategoryCondition(
                            "language",
                            " ${DBContract.BookTable.COLUMN_NAME_LANGUAGE}=${DatabaseUtils.sqlEscapeString(filter.filterValue)}"
                        )
                    }

                    DBService.BookFilterType.FilterStatus -> {
                        addCategoryCondition(
                            "status",
                            " ${DBContract.BookTable.COLUMN_NAME_STATUS}=${filter.filterValue}"
                        )
                    }

                    DBService.BookFilterType.FilterRating -> {
                        addCategoryCondition(
                            "rating",
                            " ${DBContract.BookTable.COLUMN_NAME_RATING}=${filter.filterValue}"
                        )
                    }

                    // 1 for encrypted books, 0 for all others
                    DBService.BookFilterType.FilterEncrypted -> {
                        addCategoryCondition(
                            "encrypted",
                            " IFNULL(${DBContract.BookTable.COLUMN_NAME_ENCRYPTION}, 0)${if (filter.filterValue == "1") "!=" else "="}0"
                        )
                    }
                }
            }

            if (categoryConditions.isNotEmpty()) {
                whereClause.append(" WHERE ")
                val categoryParts = categoryConditions.values.map { conditions ->
                    if (conditions.size == 1) {
                        conditions.first().trim()
                    } else {
                        conditions.joinToString(separator = " OR ", prefix = "(", postfix = ")") { it.trim() }
                    }
                }
                whereClause.append(categoryParts.joinToString(" AND "))
            }
        }
        var sortingEnabled = true
        when (sorting.sortType) {
            DBService.BookSortType.SortNone -> sortingEnabled = false
            DBService.BookSortType.SortByAuthor -> sortClause.append(" ORDER BY authors")
            DBService.BookSortType.SortByTitle -> sortClause.append(" ORDER BY ${DBContract.BookTable.COLUMN_NAME_TITLE}")
            DBService.BookSortType.SortBySeries -> sortClause.append(" ORDER BY series_name")
            DBService.BookSortType.SortByLastReadTime -> sortClause.append(" ORDER BY ${DBContract.BookTable.COLUMN_NAME_LAST_VISITED_TIME}")
        }
        if (sortingEnabled && sorting.sortDesc)
            sortClause.append(" DESC")
        var query = "${DBContract.BookTable.SQL_QUERY_ALL} $joinClause $whereClause $sortClause"
        if (insertDistinctClause)
            query = Pattern.compile("^SELECT ").matcher(query).replaceFirst("SELECT DISTINCT ")
        try {
            db.rawQuery(query, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val bi = BookInfo()
                        readBookInfoFromCursor(bi, rs)
                        resList.add(bi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadBookList() error", e)
        }
        loadBookmarksOfAll(resList)
        return resList
    }

    /**
     * Gets the specified handbook
     * @param handbookType type of the handbook
     * @return handbook
     */
    fun getHandbook(handbookType: DBService.HandbookType): Handbook {
        val handbook =
            when (handbookType) {
                DBService.HandbookType.HandbookAuthor -> Handbook(mAuthorsHandbook)
                DBService.HandbookType.HandbookSeries -> Handbook(mSeriesHandbook)
                DBService.HandbookType.HandbookReferencedGenre -> {
                    // There is no genre handbook in the database, but only references to some genre identifiers.
                    // This way we only get a list of genre identifiers used.
                    val handbook = Handbook()
                    loadReferencedGenresHandbook(handbook)
                    handbook
                }

                DBService.HandbookType.HandbookLanguage -> {
                    // There is no language handbook in the database
                    // This way we only get a list of languages used.
                    val handbook = Handbook()
                    loadReferencedLanguagesHandbook(handbook)
                    handbook
                }

                DBService.HandbookType.HandbookKeywords -> Handbook(mKeywordsHandbook)
                DBService.HandbookType.HandbookUnsupportedGenres -> Handbook(
                    mUnsupportedGenresHandbook
                )

                DBService.HandbookType.HandbookDirectories -> Handbook(mDirectoriesHandbook)
            }
        return handbook
    }

    /**
     * Load book search history
     * @param maxCount maximum items count in result
     * @return search history as collection of items
     */
    fun loadBookSearchHistory(maxCount: Int): Collection<DBService.SearchHistoryItem>? {
        val resList = ArrayList<DBService.SearchHistoryItem>()
        val query = DBContract.BookSearchHistoryTable.SQL_QUERY_ALL +
                " ORDER BY ${DBContract.BookSearchHistoryTable.COLUMN_NAME_TIMESTAMP} DESC LIMIT $maxCount"
        try {
            db.rawQuery(query, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val hi = DBService.SearchHistoryItem(rs.getLong(0), rs.getString(1))
                        resList.add(hi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadBookSearchHistory() error", e)
        }
        return resList
    }

    /**
     * Save new book search history item
     * @param searchItem book search history item
     * @return save operation result
     */
    fun saveBookSearchHistoryItem(searchItem: DBService.SearchHistoryItem): Boolean {
        var res = false
        try {
            val values = ContentValues(2)
            values.put(
                DBContract.BookSearchHistoryTable.COLUMN_NAME_TIMESTAMP,
                searchItem.timeStamp
            )
            values.put(
                DBContract.BookSearchHistoryTable.COLUMN_NAME_SEARCH_QUERY,
                searchItem.searchQuery
            )
            res = db.insertOrThrow(DBContract.BookSearchHistoryTable.TABLE_NAME, null, values) >= 0
        } catch (e: SQLException) {
            log.error("saveBookSearchHistoryItem() error", e)
        }
        return res
    }

    /**
     * Remove book search history item
     * @param searchItem book search history item
     * @return remove operation result
     */
    fun removeBookSearchHistoryItem(searchItem: DBService.SearchHistoryItem): Boolean {
        var res = false
        try {
            db.delete(
                DBContract.BookSearchHistoryTable.TABLE_NAME,
                "${DBContract.BookSearchHistoryTable.COLUMN_NAME_TIMESTAMP}=${searchItem.timeStamp}",
                null
            )
            res = true
        } catch (e: SQLException) {
            log.error("saveBookSearchHistoryItem() error", e)
        }
        return res
    }

    /**
     * Clear book search history
     * @return remove operation result
     */
    fun clearBookSearchHistoryItem(): Boolean {
        var res = false
        try {
            db.delete(DBContract.BookSearchHistoryTable.TABLE_NAME, null, null)
            res = true
        } catch (e: SQLException) {
            log.error("saveBookSearchHistoryItem() error", e)
        }
        return res
    }

    /**
     * Search books by search query
     * @param searchQuery search query
     * @param sorting book sorting attribute
     * @return BookInfo collection if any books are found, null otherwise
     *
     * Search is carried out only by author, title and series.
     */
    fun searchBooks(searchQuery: String, sorting: DBService.BooksSorting): Collection<BookInfo>? {
        val resList = ArrayList<BookInfo>()
        val joinClause = StringBuilder()
        val whereClause = StringBuilder()
        val sortClause = StringBuilder()
        val condition = StringBuilder()
        val parts = searchQuery.split(" ")
        for (p in parts) {
            val part = p.trim()
            if (part.isNotEmpty()) {
                condition.append("%${part}")
            }
        }
        if (condition.isNotEmpty()) {
            condition.append("%")
            joinClause.append(" LEFT JOIN ${DBContract.BookAuthorTable.TABLE_NAME} ON")
            joinClause.append(" ${DBContract.BookAuthorTable.TABLE_NAME}.${DBContract.BookAuthorTable.COLUMN_NAME_BOOK}=${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}")
            // Books without an author must be found too
            joinClause.append(" LEFT JOIN ${DBContract.AuthorTable.TABLE_NAME} ON")
            joinClause.append(" ${DBContract.AuthorTable.TABLE_NAME}.${BaseColumns._ID}=${DBContract.BookAuthorTable.TABLE_NAME}.${DBContract.BookAuthorTable.COLUMN_NAME_AUTHOR}")
            val pattern = DatabaseUtils.sqlEscapeString(condition.toString())
            whereClause.append("WHERE")
            whereClause.append(" ${DBContract.AuthorTable.TABLE_NAME}.${DBContract.AuthorTable.COLUMN_NAME_NAME} LIKE $pattern OR")
            whereClause.append(" ${DBContract.BookTable.COLUMN_NAME_TITLE} LIKE $pattern OR")
            whereClause.append(" ${DBContract.SeriesTable.TABLE_NAME}.${DBContract.SeriesTable.COLUMN_NAME_NAME} LIKE $pattern")
        }
        var sortingEnabled = true
        when (sorting.sortType) {
            DBService.BookSortType.SortNone -> sortingEnabled = false
            DBService.BookSortType.SortByAuthor -> sortClause.append(" ORDER BY authors")
            DBService.BookSortType.SortByTitle -> sortClause.append(" ORDER BY ${DBContract.BookTable.COLUMN_NAME_TITLE}")
            DBService.BookSortType.SortBySeries -> sortClause.append(" ORDER BY series_name")
            DBService.BookSortType.SortByLastReadTime -> sortClause.append(" ORDER BY ${DBContract.BookTable.COLUMN_NAME_LAST_VISITED_TIME}")
        }
        if (sortingEnabled && sorting.sortDesc)
            sortClause.append(" DESC")
        var query = "${DBContract.BookTable.SQL_QUERY_ALL} $joinClause $whereClause $sortClause"
        query = Pattern.compile("^SELECT ").matcher(query).replaceFirst("SELECT DISTINCT ")

        log.debug("query: $query")

        try {
            db.rawQuery(query, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val bi = BookInfo()
                        readBookInfoFromCursor(bi, rs)
                        resList.add(bi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadBookList() error", e)
        }
        loadBookmarksOfAll(resList)
        return resList
    }

    /**
     * Load text search history (in any book)
     * @param maxCount maximum items count in result
     * @return search history as collection of items
     */
    fun loadTextSearchHistory(maxCount: Int): Collection<DBService.SearchHistoryItem>? {
        val resList = ArrayList<DBService.SearchHistoryItem>()
        val query = DBContract.TextSearchHistoryTable.SQL_QUERY_ALL +
                " ORDER BY ${DBContract.TextSearchHistoryTable.COLUMN_NAME_TIMESTAMP} DESC LIMIT $maxCount"
        try {
            db.rawQuery(query, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val tshi = DBService.SearchHistoryItem(
                            rs.getLong(0),
                            rs.getString(1),
                            rs.getInt(2) != 0,
                            rs.getInt(3) != 0
                        )
                        resList.add(tshi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadTextSearchHistory() error", e)
        }
        return resList
    }

    /**
     * Save new text search history item
     * @param searchItem text search history item
     * @return save operation result
     */
    fun saveTextSearchHistoryItem(searchItem: DBService.SearchHistoryItem): Boolean {
        var res = false
        try {
            db.beginTransaction()
            val countStmt = db.compileStatement(
                "SELECT COUNT(*) FROM ${DBContract.TextSearchHistoryTable.TABLE_NAME} " +
                        "WHERE ${DBContract.TextSearchHistoryTable.COLUMN_NAME_SEARCH_QUERY}=" +
                        DatabaseUtils.sqlEscapeString(searchItem.searchQuery)
            )
            val count = countStmt.simpleQueryForLong()
            val stmt = if (count > 0) {
                db.compileStatement(
                    "UPDATE ${DBContract.TextSearchHistoryTable.TABLE_NAME} SET " +
                            "${DBContract.TextSearchHistoryTable.COLUMN_NAME_TIMESTAMP}=?, " +
                            "${DBContract.TextSearchHistoryTable.COLUMN_NAME_CASE_SENSITIVITY}=?, " +
                            "${DBContract.TextSearchHistoryTable.COLUMN_NAME_WHOLE_WORDS}=? " +
                            "WHERE ${DBContract.TextSearchHistoryTable.COLUMN_NAME_SEARCH_QUERY}=?"
                ).also {
                    it.bindLong(1, searchItem.timeStamp)
                    it.bindLong(2, if (searchItem.caseSensitivity) 1 else 0)
                    it.bindLong(3, if (searchItem.wholeWords) 1 else 0)
                    it.bindString(4, searchItem.searchQuery)
                }
            } else {
                db.compileStatement(
                    "INSERT INTO ${DBContract.TextSearchHistoryTable.TABLE_NAME} (" +
                            "${DBContract.TextSearchHistoryTable.COLUMN_NAME_TIMESTAMP}, " +
                            "${DBContract.TextSearchHistoryTable.COLUMN_NAME_SEARCH_QUERY}, " +
                            "${DBContract.TextSearchHistoryTable.COLUMN_NAME_CASE_SENSITIVITY}, " +
                            "${DBContract.TextSearchHistoryTable.COLUMN_NAME_WHOLE_WORDS} " +
                            ") VALUES (?, ?, ?, ?)"
                ).also {
                    it.bindLong(1, searchItem.timeStamp)
                    it.bindString(2, searchItem.searchQuery)
                    it.bindLong(3, if (searchItem.caseSensitivity) 1 else 0)
                    it.bindLong(4, if (searchItem.wholeWords) 1 else 0)
                }
            }
            res = (1 == stmt.executeUpdateDelete())
            if (res)
                db.setTransactionSuccessful()
        } catch (e: SQLException) {
            log.error("saveTextSearchHistoryItem(): $e")
        } finally {
            db.endTransaction()
        }
        return res
    }

    /**
     * Remove text search history item
     * @param searchItem text search history item
     * @return remove operation result
     */
    fun removeTextSearchHistoryItem(searchItem: DBService.SearchHistoryItem): Boolean {
        var res = false
        try {
            db.delete(
                DBContract.TextSearchHistoryTable.TABLE_NAME,
                "${DBContract.TextSearchHistoryTable.COLUMN_NAME_TIMESTAMP}=${searchItem.timeStamp}",
                null
            )
            res = true
        } catch (e: SQLException) {
            log.error("saveTextSearchHistoryItem() error", e)
        }
        return res
    }

    /**
     * Clear text search history
     * @return remove operation result
     */
    fun clearTextSearchHistoryItem(): Boolean {
        var res = false
        try {
            db.delete(DBContract.TextSearchHistoryTable.TABLE_NAME, null, null)
            res = true
        } catch (e: SQLException) {
            log.error("saveTextSearchHistoryItem() error", e)
        }
        return res
    }

    /**
     * Load definition lookup history
     * @param maxCount maximum items count in result
     * @return lookup history as collection of items
     */
    fun loadDefinitionHistory(maxCount: Int): Collection<DBService.SearchHistoryItem>? {
        val resList = ArrayList<DBService.SearchHistoryItem>()
        val query = DBContract.DefinitionHistoryTable.SQL_QUERY_ALL +
                " ORDER BY ${DBContract.DefinitionHistoryTable.COLUMN_NAME_TIMESTAMP} DESC LIMIT $maxCount"
        try {
            db.rawQuery(query, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        resList.add(
                            DBService.SearchHistoryItem(
                                rs.getLong(0),
                                rs.getString(1)
                            )
                        )
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadDefinitionHistory() error", e)
        }
        return resList
    }

    /**
     * Save definition lookup history item
     * @param searchItem lookup history item
     * @return save operation result
     */
    fun saveDefinitionHistoryItem(searchItem: DBService.SearchHistoryItem): Boolean {
        var res = false
        try {
            db.beginTransaction()
            val countStmt = db.compileStatement(
                "SELECT COUNT(*) FROM ${DBContract.DefinitionHistoryTable.TABLE_NAME} " +
                        "WHERE ${DBContract.DefinitionHistoryTable.COLUMN_NAME_SEARCH_QUERY}=" +
                        DatabaseUtils.sqlEscapeString(searchItem.searchQuery)
            )
            val count = countStmt.simpleQueryForLong()
            val stmt = if (count > 0) {
                db.compileStatement(
                    "UPDATE ${DBContract.DefinitionHistoryTable.TABLE_NAME} SET " +
                            "${DBContract.DefinitionHistoryTable.COLUMN_NAME_TIMESTAMP}=? " +
                            "WHERE ${DBContract.DefinitionHistoryTable.COLUMN_NAME_SEARCH_QUERY}=?"
                ).also {
                    it.bindLong(1, searchItem.timeStamp)
                    it.bindString(2, searchItem.searchQuery)
                }
            } else {
                db.compileStatement(
                    "INSERT INTO ${DBContract.DefinitionHistoryTable.TABLE_NAME} (" +
                            "${DBContract.DefinitionHistoryTable.COLUMN_NAME_TIMESTAMP}, " +
                            "${DBContract.DefinitionHistoryTable.COLUMN_NAME_SEARCH_QUERY} " +
                            ") VALUES (?, ?)"
                ).also {
                    it.bindLong(1, searchItem.timeStamp)
                    it.bindString(2, searchItem.searchQuery)
                }
            }
            res = (1 == stmt.executeUpdateDelete())
            if (res)
                db.setTransactionSuccessful()
        } catch (e: SQLException) {
            log.error("saveDefinitionHistoryItem() error", e)
        } finally {
            db.endTransaction()
        }
        return res
    }

    /**
     * Remove definition lookup history item
     * @param searchItem lookup history item
     * @return remove operation result
     */
    fun removeDefinitionHistoryItem(searchItem: DBService.SearchHistoryItem): Boolean {
        var res = false
        try {
            db.delete(
                DBContract.DefinitionHistoryTable.TABLE_NAME,
                "${DBContract.DefinitionHistoryTable.COLUMN_NAME_TIMESTAMP}=${searchItem.timeStamp}",
                null
            )
            res = true
        } catch (e: SQLException) {
            log.error("removeDefinitionHistoryItem() error", e)
        }
        return res
    }

    /**
     * Clear definition lookup history
     * @return remove operation result
     */
    fun clearDefinitionHistoryItem(): Boolean {
        var res = false
        try {
            db.delete(DBContract.DefinitionHistoryTable.TABLE_NAME, null, null)
            res = true
        } catch (e: SQLException) {
            log.error("clearDefinitionHistoryItem() error", e)
        }
        return res
    }

    /**
     * Gets the currently read book.
     * @return full file path to the currently read book, empty string if no current reading book.
     */
    fun getCurrentBook(): String {
        var filePath = ""
        val query = DBContract.CurrentBookTable.SQL_QUERY_ALL +
                " ORDER BY ${DBContract.CurrentBookTable.COLUMN_NAME_TIME} DESC LIMIT 1"
        try {
            db.rawQuery(query, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        filePath = rs.getString(0)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("getCurrentBook() error", e)
        }
        return filePath
    }

    /**
     * Sets the currently read book
     * @param filePath full file path to book file
     * @param timestamp file open event timestamp
     * @return operation result
     */
    fun setCurrentBook(filePath: String, timestamp: Long): Boolean {
        var res = false
        val values = ContentValues(2)
        values.put(DBContract.CurrentBookTable.COLUMN_NAME_FILEPATH, filePath)
        values.put(DBContract.CurrentBookTable.COLUMN_NAME_TIME, timestamp)
        try {
            // Replace on unique filepath conflict so repeated opens update timestamp
            // without emitting SQLITE_CONSTRAINT errors.
            res = db.insertWithOnConflict(
                DBContract.CurrentBookTable.TABLE_NAME,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            ) >= 0
        } catch (e: SQLException) {
            log.error("setCurrentBook() error", e)
        }
        return res
    }

    /**
     * Unset the currently read book
     * @return operation result
     */
    fun unsetCurrentBook(): Boolean {
        var res = false
        try {
            db.execSQL(DBContract.CurrentBookTable.SQL_DELETE_ALL)
            res = true
        } catch (e: SQLException) {
            log.error("unsetCurrentBook() error", e)
        }
        return res
    }

    // =======================================================================
    // Private functions (implementation)
    // =======================================================================

    private fun getDirectoryId(dirName: String?, allowInsert: Boolean = true): Long? {
        if (dirName == null || dirName.trim().isEmpty())
            return null
        var id: Long? = mDirectoriesHandbook.getByName(dirName)?.id
        if (id != null)
            return id
        if (allowInsert) {
            try {
                if (null == mDirectoryInsertStmt) {
                    mDirectoryInsertStmt = db.compileStatement(
                        "INSERT INTO ${DBContract.DirectoryTable.TABLE_NAME} " +
                                "(${BaseColumns._ID}, ${DBContract.DirectoryTable.COLUMN_NAME_NAME}) " +
                                "VALUES (NULL,?)"
                    )
                }
                mDirectoryInsertStmt!!.bindString(1, dirName)
                id = mDirectoryInsertStmt!!.executeInsert()
                mDirectoriesHandbook.addEntry(id, dirName)
            } catch (_: Exception) {
            }
        }
        return id
    }

    private fun getSeriesId(seriesName: String?, allowInsert: Boolean = true): Long? {
        if (seriesName == null || seriesName.trim().isEmpty())
            return null
        var id: Long? = mSeriesHandbook.getByName(seriesName)?.id
        if (id != null)
            return id
        if (allowInsert) {
            try {
                if (null == mSeriesInsertStmt) {
                    mSeriesInsertStmt = db.compileStatement(
                        "INSERT INTO ${DBContract.SeriesTable.TABLE_NAME} " +
                                "(${BaseColumns._ID}, ${DBContract.SeriesTable.COLUMN_NAME_NAME}) " +
                                "VALUES (NULL,?)"
                    )
                }
                mSeriesInsertStmt!!.bindString(1, seriesName)
                id = mSeriesInsertStmt!!.executeInsert()
                mSeriesHandbook.addEntry(id, seriesName)
            } catch (_: Exception) {
            }
        }
        return id
    }

    /** To the user, names that only differ in the spaces around them are one series. */
    private fun findSeriesIds(name: String): List<Long> {
        val wanted = name.trim()
        return mSeriesHandbook.filter { it.name.trim() == wanted }.map { it.id }
    }

    private fun changeSeries(what: String, change: () -> Boolean): Boolean {
        var res = false
        db.beginTransaction()
        try {
            res = change()
            if (res) db.setTransactionSuccessful()
        } catch (e: SQLException) {
            log.error("$what() failed", e)
            res = false
        } finally {
            db.endTransaction()
        }
        mSeriesHandbook.clear()
        loadSeriesHandbook(mSeriesHandbook)
        return res
    }

    /**
     * Give a series another name. If there already is a series of that name, the books are added to it,
     * and it keeps its icon.
     */
    fun renameSeries(name: String, newName: String): Boolean {
        val target = newName.trim()
        if (target.isEmpty()) return false
        if (target == name.trim()) return true
        val sources = findSeriesIds(name)
        val targets = findSeriesIds(target)
        val kept = targets.firstOrNull() ?: sources.firstOrNull() ?: return false
        return changeSeries("renameSeries") {
            // A name can be left over from a series that has no books any more. That one has no say in the icon
            val iconFrom = if (hasBooks(targets)) targets else sources
            val all = sources + targets
            val icon = findSeriesWithIcon(iconFrom)
            db.delete(
                DBContract.SeriesCoverTable.TABLE_NAME,
                "${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES} IN (${all.filter { it != icon }.joinToString()})",
                null
            )
            if (icon != null) {
                val moved = ContentValues().apply { put(DBContract.SeriesCoverTable.COLUMN_NAME_SERIES, kept) }
                db.update(
                    DBContract.SeriesCoverTable.TABLE_NAME, moved,
                    "${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES}=$icon", null
                )
            }
            val others = all.filter { it != kept }.joinToString()
            db.update(
                DBContract.BookTable.TABLE_NAME,
                ContentValues().apply { put(DBContract.BookTable.COLUMN_NAME_SERIES, kept) },
                "${DBContract.BookTable.COLUMN_NAME_SERIES} IN ($others)", null
            )
            db.delete(DBContract.SeriesTable.TABLE_NAME, "${BaseColumns._ID} IN ($others)", null)
            db.update(
                DBContract.SeriesTable.TABLE_NAME,
                ContentValues().apply { put(DBContract.SeriesTable.COLUMN_NAME_NAME, target) },
                "${BaseColumns._ID}=$kept", null
            ) == 1
        }
    }

    /** The books of the series stay, but they don't belong to a series any more. */
    fun disbandSeries(name: String): Boolean {
        val ids = findSeriesIds(name).joinToString()
        if (ids.isEmpty()) return false
        return changeSeries("disbandSeries") {
            db.update(
                DBContract.BookTable.TABLE_NAME,
                ContentValues().apply {
                    putNull(DBContract.BookTable.COLUMN_NAME_SERIES)
                    putNull(DBContract.BookTable.COLUMN_NAME_SERIES_NUMBER)
                },
                "${DBContract.BookTable.COLUMN_NAME_SERIES} IN ($ids)", null
            )
            // Its icon goes with it
            db.delete(DBContract.SeriesTable.TABLE_NAME, "${BaseColumns._ID} IN ($ids)", null) > 0
        }
    }

    /**
     * Choose what stands for a series: the cover of a book or a picture, or its first book again if both are null.
     * @param changed when that was decided, which may have been on another device
     */
    fun saveSeriesIcon(name: String, bookId: Long?, picture: ByteArray?, changed: Long): Boolean {
        val ids = findSeriesIds(name)
        if (ids.isEmpty()) return false
        return changeSeries("saveSeriesIcon") {
            db.delete(
                DBContract.SeriesCoverTable.TABLE_NAME,
                "${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES} IN (${ids.joinToString()})", null
            )
            db.insertOrThrow(DBContract.SeriesCoverTable.TABLE_NAME, null, ContentValues().apply {
                put(DBContract.SeriesCoverTable.COLUMN_NAME_SERIES, ids.first())
                put(DBContract.SeriesCoverTable.COLUMN_NAME_BOOK, bookId)
                put(DBContract.SeriesCoverTable.COLUMN_NAME_PICTURE, if (bookId == null) picture else null)
                put(DBContract.SeriesCoverTable.COLUMN_NAME_CHANGED, changed)
            })
            true
        }
    }

    /**
     * Put books into a series, which is created if there is none of that name.
     *
     * @param numbers the number of each book in the series, by the id of the book
     * @param canMove whether books may leave the series they are in; otherwise those stay there
     */
    fun groupIntoSeries(name: String, numbers: Map<Long, Int?>, canMove: Boolean): Boolean {
        val clean = name.trim()
        if (clean.isEmpty() || numbers.isEmpty()) return false
        val existing = findSeriesIds(clean).firstOrNull()
        return changeSeries("groupIntoSeries") {
            val series = existing ?: db.insertOrThrow(
                DBContract.SeriesTable.TABLE_NAME, null,
                ContentValues().apply { put(DBContract.SeriesTable.COLUMN_NAME_NAME, clean) }
            )
            for ((book, number) in numbers) {
                db.update(
                    DBContract.BookTable.TABLE_NAME,
                    ContentValues().apply {
                        put(DBContract.BookTable.COLUMN_NAME_SERIES, series)
                        put(DBContract.BookTable.COLUMN_NAME_SERIES_NUMBER, number)
                    },
                    "${BaseColumns._ID}=$book" + if (canMove) "" else " AND ${DBContract.BookTable.COLUMN_NAME_SERIES} IS NULL", null
                )
            }
            true
        }
    }

    /**
     * Put books into a series that exists already. They have no number in it, except for those that belong
     * to it anyway.
     */
    fun addBooksToSeries(bookIds: Collection<Long>, name: String): Boolean {
        val ids = findSeriesIds(name)
        if (ids.isEmpty() || bookIds.isEmpty()) return false
        val series = DBContract.BookTable.COLUMN_NAME_SERIES
        return changeSeries("addBooksToSeries") {
            db.update(
                DBContract.BookTable.TABLE_NAME,
                ContentValues().apply {
                    put(series, ids.first())
                    putNull(DBContract.BookTable.COLUMN_NAME_SERIES_NUMBER)
                },
                "${BaseColumns._ID} IN (${bookIds.joinToString()}) AND ($series IS NULL OR $series NOT IN (${ids.joinToString()}))", null
            )
            true
        }
    }

    /** The icons that were chosen, by the name of the series; null if they can't be read. */
    fun loadSeriesIcons(): Map<String, SeriesIcon>? {
        val icons = HashMap<String, SeriesIcon>()
        try {
            db.rawQuery(
                "SELECT ${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES}" +
                        ", ${DBContract.SeriesCoverTable.COLUMN_NAME_BOOK}" +
                        ", ${DBContract.SeriesCoverTable.COLUMN_NAME_PICTURE} IS NOT NULL" +
                        ", ${DBContract.SeriesCoverTable.COLUMN_NAME_CHANGED}" +
                        " FROM ${DBContract.SeriesCoverTable.TABLE_NAME}", null
            ).use { rs ->
                while (rs.moveToNext()) {
                    val name = mSeriesHandbook.getById(rs.getLong(0))?.name?.trim() ?: continue
                    icons[name] = SeriesIcon(rs.getLongWithNull(1), rs.getInt(2) != 0, rs.getLong(3))
                }
            }
        } catch (e: SQLException) {
            log.error("loadSeriesIcons() failed", e)
            return null
        }
        return icons
    }

    /** The picture that was chosen for a series, null if there is none. */
    fun loadSeriesPicture(name: String): ByteArray? {
        val icon = findSeriesWithIcon(findSeriesIds(name)) ?: return null
        return try {
            db.rawQuery(
                "SELECT ${DBContract.SeriesCoverTable.COLUMN_NAME_PICTURE} FROM ${DBContract.SeriesCoverTable.TABLE_NAME}" +
                        " WHERE ${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES}=$icon", null
            ).use { rs -> if (rs.moveToFirst()) rs.getBlobWithNull(0) else null }
        } catch (e: SQLException) {
            log.error("loadSeriesPicture() failed", e)
            null
        }
    }

    /** After books were deleted: if the series is imported again some day, it starts without an icon. */
    fun forgetIconsOfEmptySeries() {
        fun readIds(sql: String) = db.rawQuery(sql, null).use { rs -> buildList { while (rs.moveToNext()) add(rs.getLong(0)) } }
        fun nameOf(id: Long) = mSeriesHandbook.getById(id)?.name?.trim()
        try {
            val withIcon = readIds("SELECT ${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES} FROM ${DBContract.SeriesCoverTable.TABLE_NAME}")
            if (withIcon.isEmpty()) return
            // By name: the books can be in another series whose name only differs in the spaces around it
            val used = readIds(
                "SELECT DISTINCT ${DBContract.BookTable.COLUMN_NAME_SERIES} FROM ${DBContract.BookTable.TABLE_NAME}" +
                        " WHERE ${DBContract.BookTable.COLUMN_NAME_SERIES} IS NOT NULL"
            ).mapTo(HashSet(), ::nameOf)
            val unused = withIcon.filter { id -> nameOf(id)?.let { it !in used } == true }
            if (unused.isNotEmpty()) db.delete(
                DBContract.SeriesCoverTable.TABLE_NAME,
                "${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES} IN (${unused.joinToString()})", null
            )
        } catch (e: SQLException) {
            log.error("forgetIconsOfEmptySeries() failed", e)
        }
    }

    private fun hasBooks(seriesIds: List<Long>): Boolean = DatabaseUtils.longForQuery(
        db,
        "SELECT COUNT(*) FROM ${DBContract.BookTable.TABLE_NAME}" +
                " WHERE ${DBContract.BookTable.COLUMN_NAME_SERIES} IN (${seriesIds.joinToString()})",
        null
    ) > 0

    private fun findSeriesWithIcon(seriesIds: List<Long>): Long? = db.rawQuery(
        "SELECT ${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES} FROM ${DBContract.SeriesCoverTable.TABLE_NAME}" +
                " WHERE ${DBContract.SeriesCoverTable.COLUMN_NAME_SERIES} IN (${seriesIds.joinToString()}) LIMIT 1", null
    ).use { rs -> if (rs.moveToFirst()) rs.getLong(0) else null }

    private fun getAuthorId(authorName: String?, allowInsert: Boolean = true): Long? {
        if (authorName == null || authorName.trim().isEmpty())
            return null
        var id: Long? = mAuthorsHandbook.getByName(authorName)?.id
        if (id != null)
            return id
        if (allowInsert) {
            try {
                if (mAuthorInsertStmt == null)
                    mAuthorInsertStmt = db.compileStatement(
                        "INSERT INTO ${DBContract.AuthorTable.TABLE_NAME} " +
                                "(${BaseColumns._ID}, ${DBContract.AuthorTable.COLUMN_NAME_NAME}) " +
                                "VALUES (NULL,?)"
                    )
                mAuthorInsertStmt!!.bindString(1, authorName)
                id = mAuthorInsertStmt!!.executeInsert()
                mAuthorsHandbook.addEntry(id, authorName)
            } catch (e: SQLException) {
                log.error("getAuthorId() failed", e)
            }
        }
        return id
    }

    private fun getAuthorIds(
        authorNames: Collection<String>?,
        allowInsert: Boolean = true
    ): Collection<Long>? {
        if (authorNames.isNullOrEmpty())
            return null
        val ids = ArrayList<Long>(authorNames.size)
        for (name in authorNames) {
            val id: Long? = getAuthorId(name, allowInsert)
            if (id != null)
                ids.add(id)
        }
        if (ids.size > 0)
            return ids
        return null
    }

    private fun getKeywordId(keyword: String?, allowInsert: Boolean = true): Long? {
        if (keyword == null || keyword.trim().isEmpty())
            return null
        var id: Long? = mKeywordsHandbook.getByName(keyword)?.id
        if (id != null)
            return id
        if (allowInsert) {
            try {
                if (mKeywordInsertStmt == null)
                    mKeywordInsertStmt = db.compileStatement(
                        "INSERT INTO ${DBContract.KeywordTable.TABLE_NAME} " +
                                "(${BaseColumns._ID}, ${DBContract.KeywordTable.COLUMN_NAME_NAME}) " +
                                "VALUES (NULL,?)"
                    )
                mKeywordInsertStmt!!.bindString(1, keyword)
                id = mKeywordInsertStmt!!.executeInsert()
                mKeywordsHandbook.addEntry(id, keyword)
            } catch (e: SQLException) {
                log.error("getKeywordId() failed", e)
            }
        }
        return id
    }

    private fun getKeywordIds(
        keywords: Collection<String>?,
        allowInsert: Boolean = true
    ): Collection<Long>? {
        if (keywords.isNullOrEmpty())
            return null
        val ids = ArrayList<Long>(keywords.size)
        for (name in keywords) {
            val id: Long? = getKeywordId(name, allowInsert)
            if (id != null)
                ids.add(id)
        }
        if (ids.size > 0)
            return ids
        return null
    }

    private fun getUnsupportedGenreId(genre: String?, allowInsert: Boolean = true): Long? {
        if (genre == null || genre.trim().isEmpty())
            return null
        var id: Long? = mUnsupportedGenresHandbook.getByName(genre)?.id
        if (id != null)
            return id
        if (allowInsert) {
            try {
                if (mUnsupportedGenreInsertStmt == null)
                    mUnsupportedGenreInsertStmt = db.compileStatement(
                        "INSERT INTO ${DBContract.UnsupportedGenreTable.TABLE_NAME} " +
                                "(${BaseColumns._ID}, ${DBContract.UnsupportedGenreTable.COLUMN_NAME_CODE}) " +
                                "VALUES (NULL,?)"
                    )
                mUnsupportedGenreInsertStmt!!.bindString(1, genre)
                id = mUnsupportedGenreInsertStmt!!.executeInsert()
                mUnsupportedGenresHandbook.addEntry(id, genre)
            } catch (e: SQLException) {
                log.error("getUnsupportedGenreId() failed", e)
            }
        }
        return id
    }

    private fun getUnsupportedGenreIds(
        genres: Collection<String>?,
        allowInsert: Boolean = true
    ): Collection<Long>? {
        if (genres.isNullOrEmpty())
            return null
        val ids = ArrayList<Long>(genres.size)
        for (code in genres) {
            val id: Long? = getUnsupportedGenreId(code, allowInsert)
            if (id != null)
                ids.add(id)
        }
        if (ids.size > 0)
            return ids
        return null
    }

    private fun loadAuthorsHandbook(handbook: Handbook) {
        try {
            db.rawQuery(DBContract.AuthorTable.SQL_QUERY_ALL, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val entry = Handbook.HandbookItem()
                        entry.id = rs.getLong(0)
                        entry.name = rs.getString(1)
                        handbook.add(entry)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadAuthorsHandbook: $e")
        }
    }

    private fun loadSeriesHandbook(handbook: Handbook) {
        try {
            db.rawQuery(DBContract.SeriesTable.SQL_QUERY_ALL, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val entry = Handbook.HandbookItem()
                        entry.id = rs.getLong(0)
                        entry.name = rs.getString(1)
                        handbook.add(entry)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadSeriesHandbook: $e")
        }
    }

    private fun loadReferencedGenresHandbook(handbook: Handbook) {
        try {
            db.rawQuery(
                "SELECT DISTINCT ${DBContract.BookGenreTable.COLUMN_NAME_GENRE} FROM ${DBContract.BookGenreTable.TABLE_NAME}",
                null
            ).use { rs ->
                if (rs.moveToFirst()) {
                    val genresCollection = GenresCollection.getInstance()
                    do {
                        val entry = Handbook.HandbookItem()
                        entry.id = rs.getLong(0)
                        val genre = genresCollection.byId(entry.id.toInt())
                        entry.name = genre?.name ?: "id=${entry.id}"
                        handbook.add(entry)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadReferencedGenresHandbook: $e")
        }
    }

    private fun loadReferencedLanguagesHandbook(handbook: Handbook) {
        try {
            db.rawQuery(
                "SELECT DISTINCT ${DBContract.BookTable.COLUMN_NAME_LANGUAGE} FROM ${DBContract.BookTable.TABLE_NAME}" +
                        " WHERE ${DBContract.BookTable.COLUMN_NAME_LANGUAGE} IS NOT NULL" +
                        " ORDER BY ${DBContract.BookTable.COLUMN_NAME_LANGUAGE}",
                null
            ).use { rs ->
                if (rs.moveToFirst()) {
                    var i = 0L
                    do {
                        val entry = Handbook.HandbookItem()
                        // fake id
                        entry.id = i
                        entry.name = rs.getString(0)
                        handbook.add(entry)
                        i++
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadReferencedLanguagesHandbook: $e")
        }
    }

    private fun loadKeywordsHandbook(handbook: Handbook) {
        try {
            db.rawQuery(DBContract.KeywordTable.SQL_QUERY_ALL, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val entry = Handbook.HandbookItem()
                        entry.id = rs.getLong(0)
                        entry.name = rs.getString(1)
                        handbook.add(entry)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadKeywordsHandbook: $e")
        }
    }

    private fun loadDirectoriesHandbook(handbook: Handbook) {
        try {
            db.rawQuery(DBContract.DirectoryTable.SQL_QUERY_ALL, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val entry = Handbook.HandbookItem()
                        entry.id = rs.getLong(0)
                        entry.name = rs.getString(1)
                        handbook.add(entry)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadDirectoriesHandbook: $e")
        }
    }

    private fun loadUnsupportedGenresHandbook(handbook: Handbook) {
        try {
            db.rawQuery(DBContract.UnsupportedGenreTable.SQL_QUERY_ALL, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val entry = Handbook.HandbookItem()
                        entry.id = rs.getLong(0)
                        entry.name = rs.getString(1)
                        handbook.add(entry)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadUnsupportedGenresHandbook: $e")
        }
    }

    private fun getBookId(bookInfo: BookInfo): Long? {
        if (null != bookInfo.id)
            return bookInfo.id
        var bookId: Long? = null
        val bi = BookInfo(bookInfo)
        if (loadByPathname(bi))
            bookId = bi.id
        return bookId
    }

    private inner class QueryHelper(private val tableName: String) {

        private var fields = ArrayList<String>()
        private var values = ArrayList<Any?>()

        constructor(
            newValue: BookInfo,
            oldValue: BookInfo
        ) : this(DBContract.BookTable.TABLE_NAME) {
            add(
                DBContract.BookTable.COLUMN_NAME_FILEPATH,
                newValue.fileInfo.pathNameWA,
                oldValue.fileInfo.pathNameWA
            )
            add(
                DBContract.BookTable.COLUMN_NAME_DIRECTORY,
                getDirectoryId(newValue.fileInfo.dirPath),
                getDirectoryId(oldValue.fileInfo.dirPath, false)
            )
            add(
                DBContract.BookTable.COLUMN_NAME_FILENAME,
                newValue.fileInfo.fileName,
                oldValue.fileInfo.fileName
            )
            add(DBContract.BookTable.COLUMN_NAME_TITLE, newValue.title, oldValue.title)
            add(
                DBContract.BookTable.COLUMN_NAME_SERIES,
                getSeriesId(newValue.series),
                getSeriesId(oldValue.series, false)
            )
            add(
                DBContract.BookTable.COLUMN_NAME_SERIES_NUMBER,
                newValue.seriesNumber,
                oldValue.seriesNumber
            )
            add(
                DBContract.BookTable.COLUMN_NAME_FORMAT,
                documentFormatToInt(newValue.format),
                documentFormatToInt(oldValue.format),
                true
            )
            add(
                DBContract.BookTable.COLUMN_NAME_FILESIZE,
                newValue.fileInfo.size,
                oldValue.fileInfo.size,
                true
            )
            add(
                DBContract.BookTable.COLUMN_NAME_ARCSIZE,
                newValue.fileInfo.arcSize,
                oldValue.fileInfo.arcSize
            )
            add(
                DBContract.BookTable.COLUMN_NAME_PACKSIZE,
                newValue.fileInfo.packSize,
                oldValue.fileInfo.packSize
            )
            add(
                DBContract.BookTable.COLUMN_NAME_LAST_VISITED_TIME,
                newValue.fileInfo.lastAccessTime,
                oldValue.fileInfo.lastAccessTime
            )
            add(
                DBContract.BookTable.COLUMN_NAME_MODIFICATION_TIME,
                newValue.fileInfo.modificationTime,
                oldValue.fileInfo.modificationTime
            )
            add(DBContract.BookTable.COLUMN_NAME_FLAGS, newValue.flags, oldValue.flags)
            add(DBContract.BookTable.COLUMN_NAME_LANGUAGE, newValue.language, oldValue.language)
            add(
                DBContract.BookTable.COLUMN_NAME_DESCRIPTION,
                newValue.description,
                oldValue.description
            )
            add(
                DBContract.BookTable.COLUMN_NAME_FINGERPRINT,
                newValue.fileInfo.fingerprint,
                oldValue.fileInfo.fingerprint
            )
            add(
                DBContract.BookTable.COLUMN_NAME_FILE_MISSING,
                if (newValue.isFileMissing) 1 else 0,
                if (oldValue.isFileMissing) 1 else 0,
                true
            )
            add(
                DBContract.BookTable.COLUMN_NAME_DOMVERSION,
                newValue.domVersion,
                oldValue.domVersion
            )
            add(
                DBContract.BookTable.COLUMN_NAME_RENDFLAGS,
                newValue.blockRenderingFlags,
                oldValue.blockRenderingFlags
            )
            add(
                DBContract.BookTable.COLUMN_NAME_STATUS,
                readingStatusToInt(newValue.readingStatus),
                readingStatusToInt(oldValue.readingStatus)
            )
            add(DBContract.BookTable.COLUMN_NAME_RATING, newValue.rating, oldValue.rating)
            add(DBContract.BookTable.COLUMN_NAME_EXTRA, newValue.extraData, oldValue.extraData)
            // Who saves a book without having looked into its file doesn't know better
            add(
                DBContract.BookTable.COLUMN_NAME_ENCRYPTION,
                (newValue.encryption ?: oldValue.encryption)?.id,
                oldValue.encryption?.id
            )
        }

        constructor(newValue: Bookmark, oldValue: Bookmark, bookId: Long) : this("bookmark") {
            add(
                DBContract.BookmarkTable.COLUMN_NAME_BOOK,
                bookId,
                if (oldValue.id != null) bookId else null
            )
            add(DBContract.BookmarkTable.COLUMN_NAME_TYPE, newValue.type, oldValue.type)
            add(DBContract.BookmarkTable.COLUMN_NAME_PERCENT, newValue.percent, oldValue.percent)
            add(
                DBContract.BookmarkTable.COLUMN_NAME_TIME_STAMP,
                newValue.timeStamp,
                oldValue.timeStamp
            )
            add(
                DBContract.BookmarkTable.COLUMN_NAME_START_POS,
                newValue.startPos,
                oldValue.startPos
            )
            add(DBContract.BookmarkTable.COLUMN_NAME_END_POS, newValue.endPos, oldValue.endPos)
            add(
                DBContract.BookmarkTable.COLUMN_NAME_TITLE_TEXT,
                newValue.titleText,
                oldValue.titleText
            )
            add(DBContract.BookmarkTable.COLUMN_NAME_POS_TEXT, newValue.posText, oldValue.posText)
            add(
                DBContract.BookmarkTable.COLUMN_NAME_SNIPPET_TEXT,
                newValue.snippetText,
                oldValue.snippetText
            )
            add(
                DBContract.BookmarkTable.COLUMN_NAME_COMMENT_TEXT,
                newValue.commentText,
                oldValue.commentText
            )
            add(
                DBContract.BookmarkTable.COLUMN_NAME_READING_TIME,
                newValue.readingTime,
                oldValue.readingTime
            )
        }

        fun add(fieldName: String, value: Int?, oldValue: Int?, mandatory: Boolean = false): QueryHelper {
            if (mandatory || oldValue != value) {
                fields.add(fieldName)
                values.add(value)
            }
            return this
        }

        fun add(fieldName: String, value: Long?, oldValue: Long?, mandatory: Boolean = false): QueryHelper {
            if (mandatory || oldValue != value) {
                fields.add(fieldName)
                values.add(value)
            }
            return this
        }

        fun add(fieldName: String, value: String?, oldValue: String?): QueryHelper {
            if (oldValue != value) {
                fields.add(fieldName)
                values.add(value)
            }
            return this
        }

        fun add(fieldName: String, value: Double?, oldValue: Double?): QueryHelper {
            if (oldValue != value) {
                fields.add(fieldName)
                values.add(value)
            }
            return this
        }

        fun add(fieldName: String, value: ByteArray?, oldValue: ByteArray?): QueryHelper {
            if (!Utils.byteArrayIsEquals(value, oldValue)) {
                fields.add(fieldName)
                values.add(value)
            }
            return this
        }

        fun insert(): Long? {
            if (fields.isEmpty()) {
                log.verbose("QueryHelper: no fields to insert")
                return null
            }
            val valueBuf = StringBuilder()
            try {
                val ignoreOption = "" //"OR IGNORE ";
                val buf = StringBuilder("INSERT $ignoreOption INTO ")
                buf.append(tableName)
                buf.append(" (_id")
                for (field in fields) {
                    buf.append(",")
                    buf.append(field)
                }
                buf.append(") VALUES (NULL")
                for (i in fields.indices) {
                    buf.append(",")
                    buf.append("?")
                }
                buf.append(")")
                val sql = buf.toString()
                log.debug("going to execute $sql")
                var stmt: SQLiteStatement? = null
                val id: Long
                try {
                    stmt = db.compileStatement(sql)
                    for (i in 1..values.size) {
                        val v = values[i - 1]
                        valueBuf.append(v.toString())
                        valueBuf.append(",")
                        if (null == v) {
                            stmt!!.bindNull(i)
                        } else {
                            when (v) {
                                is String -> stmt!!.bindString(i, v)
                                is Int -> stmt!!.bindLong(i, v.toLong())
                                is Long -> stmt!!.bindLong(i, v)
                                is Double -> stmt!!.bindDouble(i, v)
                                is ByteArray -> stmt!!.bindBlob(i, v)
                                else -> stmt!!.bindString(i, v.toString())
                            }
                        }
                    }
                    id = stmt!!.executeInsert()
                    log.debug("added entry, id=$id, query=$sql")
                } finally {
                    stmt?.close()
                }
                return id
            } catch (e: Exception) {
                log.error("insert failed: " + e.message)
                log.error("values: $valueBuf")
            }
            return null
        }

        fun update(id: Long?): Boolean {
            if (fields.isEmpty()) {
                log.verbose("QueryHelper: no fields to update")
                return false
            }
            val buf = StringBuilder("UPDATE ")
            buf.append(tableName)
            buf.append(" SET ")
            var first = true
            for (field in fields) {
                if (!first)
                    buf.append(",")
                buf.append(field)
                buf.append("=?")
                first = false
            }
            buf.append(" WHERE ${BaseColumns._ID}=${id}")
            log.verbose("executing $buf")
            try {
                db.execSQL(buf.toString(), values.toTypedArray())
                return true
            } catch (e: Exception) {
                log.error("update failed", e)
            }
            return false
        }
    }

    private fun loadByPathname(bookInfo: BookInfo): Boolean {
        if (findBookBy(
                bookInfo,
                DBContract.BookTable.COLUMN_NAME_FILEPATH,
                bookInfo.fileInfo.pathNameWA
            )
        ) {
            return true
        }
        if (bookInfo.fileInfo.fingerprint?.isNotEmpty() == true) {
            if (findBookBy(
                    bookInfo,
                    DBContract.BookTable.COLUMN_NAME_FINGERPRINT,
                    bookInfo.fileInfo.fingerprint
                )
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Find book by any specified field value
     * @param resBookInfo BookInfo to write result
     * @param fieldName field name to search
     * @param fieldValue field value
     * @return true if the book is found, false otherwise
     */
    private fun findBookBy(resBookInfo: BookInfo, fieldName: String, fieldValue: Any?): Boolean {
        val whereClause = StringBuilder(" WHERE ")
        whereClause.append(fieldName)
        if (fieldValue == null) {
            whereClause.append(" IS NULL")
        } else {
            whereClause.append("=")
            DatabaseUtils.appendValueToSql(whereClause, fieldValue)
        }
        var found = false
        try {
            db.rawQuery("${DBContract.BookTable.SQL_QUERY_ALL} $whereClause", null).use { rs ->
                if (rs.moveToFirst()) {
                    readBookInfoFromCursor(resBookInfo, rs)
                    found = true
                }
            }
        } catch (e: SQLException) {
            log.error("findBookBy() error", e)
        }
        return found
    }

    /**
     * Find books by any specified field value
     * @param fieldName field name to search
     * @param fieldValue field value
     * @return books collection if found, null otherwise
     */
    private fun findBooksBy(fieldName: String, fieldValue: Any?): Collection<BookInfo>? {
        val resList = ArrayList<BookInfo>()
        val whereClause = StringBuilder(" WHERE ")
        whereClause.append(fieldName)
        if (fieldValue == null) {
            whereClause.append(" IS NULL")
        } else {
            whereClause.append("=")
            DatabaseUtils.appendValueToSql(whereClause, fieldValue)
        }
        try {
            db.rawQuery("${DBContract.BookTable.SQL_QUERY_ALL} $whereClause", null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val bi = BookInfo()
                        readBookInfoFromCursor(bi, rs)
                        resList.add(bi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("findBooksBy() error", e)
        }
        if (resList.isNotEmpty())
            return resList
        return null
    }

    /**
     * Find books by book's metadata
     * @param bookInfo book metadata
     * @return books collection if found, null otherwise
     */
    private fun findBooksByMetadata(bookInfo: BookInfo): Collection<BookInfo>? {
        val resList = ArrayList<BookInfo>()
        val whereClause = StringBuilder(" WHERE ")
        whereClause.append(DBContract.BookTable.COLUMN_NAME_TITLE)
        if (bookInfo.title == null) {
            whereClause.append(" IS NULL")
        } else {
            whereClause.append("=")
            DatabaseUtils.appendValueToSql(whereClause, bookInfo.title)
        }
        whereClause.append(" AND ")
        whereClause.append(DBContract.BookTable.COLUMN_NAME_SERIES)
        if (bookInfo.series == null) {
            whereClause.append(" IS NULL")
        } else {
            whereClause.append("=")
            DatabaseUtils.appendValueToSql(whereClause, bookInfo.series)
        }
        whereClause.append(" AND ")
        whereClause.append(DBContract.BookTable.COLUMN_NAME_SERIES_NUMBER)
        if (bookInfo.seriesNumber == null) {
            whereClause.append(" IS NULL")
        } else {
            whereClause.append("=")
            DatabaseUtils.appendValueToSql(whereClause, bookInfo.seriesNumber)
        }
        whereClause.append(" AND ")
        whereClause.append(DBContract.BookTable.COLUMN_NAME_FORMAT)
        whereClause.append("=")
        DatabaseUtils.appendValueToSql(whereClause, documentFormatToInt(bookInfo.format))
        whereClause.append(" AND ")
        whereClause.append(DBContract.BookTable.COLUMN_NAME_FILESIZE)
        whereClause.append("=")
        DatabaseUtils.appendValueToSql(whereClause, bookInfo.fileInfo.size)
        whereClause.append(" AND ")
        whereClause.append(DBContract.BookTable.COLUMN_NAME_LANGUAGE)
        if (bookInfo.language == null) {
            whereClause.append(" IS NULL")
        } else {
            whereClause.append("=")
            DatabaseUtils.appendValueToSql(whereClause, bookInfo.language)
        }
        whereClause.append(" AND ")
        whereClause.append(DBContract.BookTable.COLUMN_NAME_DESCRIPTION)
        if (bookInfo.description == null) {
            whereClause.append(" IS NULL")
        } else {
            whereClause.append("=")
            DatabaseUtils.appendValueToSql(whereClause, bookInfo.description)
        }
        // TODO: authors, keywords, genresIds
        try {
            db.rawQuery("${DBContract.BookTable.SQL_QUERY_ALL} $whereClause", null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val bi = BookInfo()
                        readBookInfoFromCursor(bi, rs)
                        resList.add(bi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("findBooksByMetadata() error", e)
        }
        if (resList.isNotEmpty())
            return resList
        return null
    }

    private fun findBookmarkBy(bm: Bookmark, condition: String): Boolean {
        var found = false
        try {
            db.rawQuery("${DBContract.BookmarkTable.SQL_QUERY_ALL} WHERE $condition", null)
                .use { rs ->
                    if (rs.moveToFirst()) {
                        readBookmarkFromCursor(bm, rs)
                        found = true
                    }
                }
        } catch (e: SQLException) {
            log.error("findBookmarkBy() error", e)
        }
        return found
    }

    private fun loadBookmarks(bookInfo: BookInfo): Boolean {
        if (bookInfo.id == null)
            return false // unknown book id
        val bookmarks: ArrayList<Bookmark> = ArrayList()
        if (loadBookmarks(
                bookmarks,
                "${DBContract.BookmarkTable.COLUMN_NAME_BOOK}=${bookInfo.id} ORDER BY" +
                        " ${DBContract.BookmarkTable.COLUMN_NAME_PERCENT}, ${DBContract.BookmarkTable.COLUMN_NAME_TYPE}"
            )
        ) {
            bookInfo.setBookmarks(bookmarks)
            return true
        }
        return false
    }

    private fun loadBookmarksHash(bookInfo: BookInfo): HashMap<String, Bookmark> {
        val map: HashMap<String, Bookmark> = HashMap()
        if (bookInfo.id != null) {
            val bookmarks: ArrayList<Bookmark> = ArrayList()
            if (loadBookmarks(
                    bookmarks,
                    "${DBContract.BookmarkTable.COLUMN_NAME_BOOK}=${bookInfo.id} ORDER BY" +
                            " ${DBContract.BookmarkTable.COLUMN_NAME_TYPE}, ${DBContract.BookmarkTable.COLUMN_NAME_PERCENT}"
                )
            ) {
                for (bm in bookmarks) {
                    // delete non-unique bookmarks
                    val key = bm.uniqueKey
                    if (!map.containsKey(key)) {
                        map[key] = bm
                    } else {
                        log.warn("Removing non-unique bookmark " + bm + " for " + bookInfo.fileInfo.pathNameWA)
                        deleteBookmark(bm)
                    }
                }
            }
        }
        return map
    }

    private fun saveMainBookInfo(bookInfo: BookInfo): Boolean {
        try {
            var authorsChanged = true
            var keywordsChanged = true
            var genresChanged = true
            var unsupportedGenresChanged = true
            val fileInfo = bookInfo.fileInfo
            val oldValue = BookInfo()
            val isStoredBookUnknownToCaller = null == bookInfo.id

            var found = false
            if (null != bookInfo.id) {
                if (findBookBy(
                        oldValue,
                        "${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID}",
                        bookInfo.id
                    )
                )
                    found = true
            }
            if (!found && fileInfo.fingerprint?.isNotEmpty() == true) {
                if (findBookBy(
                        oldValue,
                        DBContract.BookTable.COLUMN_NAME_FINGERPRINT,
                        fileInfo.fingerprint
                    )
                ) {
                    found = true
                }
            }
            // There is no need to use findBooksBy() here as there is a chance of overwriting an existing entry
            if (!found && fileInfo.pathNameWA?.isNotEmpty() == true) {
                if (findBookBy(
                        oldValue,
                        DBContract.BookTable.COLUMN_NAME_FILEPATH,
                        fileInfo.pathNameWA
                    )
                )
                    found = true
            }
            if (found) {
                // found, updating
                if (null == bookInfo.id && null != oldValue.id)
                    bookInfo.id = oldValue.id
                if (isStoredBookUnknownToCaller) {
                    log.debug("book is already stored, preserving reading data: '${fileInfo.pathNameWA}'")
                    loadBookmarks(oldValue)
                    keepReadingData(bookInfo, oldValue)
                }
                if (bookInfo != oldValue) {
                    log.debug("updating book '${fileInfo.pathNameWA}'")
                    val h = QueryHelper(bookInfo, oldValue)
                    h.update(bookInfo.id)
                }
                authorsChanged = bookInfo.authors != oldValue.authors
                keywordsChanged = bookInfo.keywords != oldValue.keywords
                genresChanged = bookInfo.genresIds != oldValue.genresIds
                unsupportedGenresChanged = bookInfo.unsupportedGenres != oldValue.unsupportedGenres
            } else {
                // inserting
                log.debug("inserting new file '${fileInfo.pathNameWA}'")
                val h = QueryHelper(bookInfo, BookInfo())
                bookInfo.id = h.insert()
                authorsChanged = true
                keywordsChanged = true
                genresChanged = true
                unsupportedGenresChanged = true
            }
            bookInfo.id?.let { bookId ->
                if (authorsChanged) {
                    log.debug("updating authors for file '${fileInfo.pathNameWA}'")
                    val toInsert = HashSet<Long>()
                    val toRemove = HashSet<Long>()
                    val newAuthorsIds = getAuthorIds(bookInfo.authors, true)
                    val oldAuthorsIds = getAuthorIds(oldValue.authors, false)
                    oldAuthorsIds?.let { toRemove.addAll(it) }
                    newAuthorsIds?.let { newAuthors ->
                        toInsert.addAll(newAuthors)
                        oldAuthorsIds?.let { toInsert.removeAll(it.toSet()) }
                        toRemove.removeAll(newAuthors.toSet())
                    }
                    saveBookAuthors(bookId, toInsert, toRemove)
                }
                if (keywordsChanged) {
                    log.debug("updating keywords for file '${fileInfo.pathNameWA}'")
                    val toInsert = HashSet<Long>()
                    val toRemove = HashSet<Long>()
                    val newKeywordsIds = getKeywordIds(bookInfo.keywords, true)
                    val oldKeywordsIds = getKeywordIds(oldValue.keywords, false)
                    oldKeywordsIds?.let { toRemove.addAll(it) }
                    newKeywordsIds?.let { newKeywords ->
                        toInsert.addAll(newKeywords)
                        oldKeywordsIds?.let { toInsert.removeAll(it.toSet()) }
                        toRemove.removeAll(newKeywords.toSet())
                    }
                    saveBookKeywords(bookId, toInsert, toRemove)
                }
                if (genresChanged) {
                    log.debug("updating genres for file '${fileInfo.pathNameWA}'")
                    val toInsert = HashSet<Int>()
                    val toRemove = HashSet<Int>()
                    oldValue.genresIds?.let { toRemove.addAll(it) }
                    bookInfo.genresIds?.let { newGenres ->
                        toInsert.addAll(newGenres)
                        oldValue.genresIds?.let { toInsert.removeAll(it) }
                        toRemove.removeAll(newGenres)
                    }
                    saveBookGenres(bookId, toInsert, toRemove)
                }
                if (unsupportedGenresChanged) {
                    log.debug("updating unsupported genres for file '${fileInfo.pathNameWA}'")
                    val toInsert = HashSet<Long>()
                    val toRemove = HashSet<Long>()
                    val newUnGenresIds = getUnsupportedGenreIds(bookInfo.unsupportedGenres, true)
                    val oldUnGenresIds = getUnsupportedGenreIds(oldValue.unsupportedGenres, false)
                    oldUnGenresIds?.let { toRemove.addAll(it) }
                    newUnGenresIds?.let { newUnGenres ->
                        toInsert.addAll(newUnGenres)
                        oldUnGenresIds?.let { toInsert.removeAll(it.toSet()) }
                        toRemove.removeAll(newUnGenres.toSet())
                    }
                    saveBookUnsupportedGenres(bookId, toInsert, toRemove)
                }
                return true
            }
        } catch (e: SQLiteException) {
            log.error("error while writing to DB", e)
        }
        return false
    }

    /**
     * Fill in everything the reader has stored about the book and the new record does not have.
     * Bookmarks missing in the saved record are deleted, so they must be carried over too.
     */
    private fun keepReadingData(bookInfo: BookInfo, stored: BookInfo) {
        if (0 == bookInfo.rating)
            bookInfo.rating = stored.rating
        if (BookInfo.ReadingStatus.NONE == bookInfo.readingStatus)
            bookInfo.readingStatus = stored.readingStatus
        if (null == bookInfo.extraData)
            bookInfo.extraData = stored.extraData
        if (0 == bookInfo.flags)
            bookInfo.flags = stored.flags
        if (0 == bookInfo.domVersion)
            bookInfo.domVersion = stored.domVersion
        if (0 == bookInfo.blockRenderingFlags)
            bookInfo.blockRenderingFlags = stored.blockRenderingFlags
        if (bookInfo.fileInfo.lastAccessTime < stored.fileInfo.lastAccessTime)
            bookInfo.fileInfo.lastAccessTime = stored.fileInfo.lastAccessTime
        if (null == bookInfo.lastPosition)
            stored.lastPosition?.let { bookInfo.setLastPosition(Bookmark(it)) }
        for (i in 0 until stored.bookmarkCount)
            bookInfo.addBookmark(Bookmark(stored.getBookmark(i)))
        // The same path means that the user wants to have the file read again
        if (bookInfo.fileInfo.pathNameWA != stored.fileInfo.pathNameWA)
            bookInfo.keepEditsOf(stored)
    }

    private fun saveBookmark(bookId: Long, bm: Bookmark): Boolean {
        log.debug("saving bookmark id=${bm.id}, bookId=$bookId, pos=${bm.startPos}")
        var oldValue = Bookmark()
        if (bm.id != null) {
            // update
            oldValue.id = bm.id
            if (findBookmarkBy(
                    oldValue,
                    "${DBContract.BookmarkTable.COLUMN_NAME_BOOK}=$bookId AND ${BaseColumns._ID}=${bm.id}"
                )
            ) {
                // found, updating
                val h = QueryHelper(bm, oldValue, bookId)
                h.update(bm.id)
            } else {
                oldValue = Bookmark()
                val h = QueryHelper(bm, oldValue, bookId)
                bm.id = h.insert()
            }
        } else {
            val h = QueryHelper(bm, oldValue, bookId)
            bm.id = h.insert()
        }
        return true
    }

    private fun deleteBookmark(bm: Bookmark): Boolean {
        return try {
            db.execSQL("DELETE FROM ${DBContract.BookmarkTable.TABLE_NAME} WHERE ${BaseColumns._ID}=${bm.id}")
            true
        } catch (e: SQLException) {
            false
        }
    }

    /**
     * Load bookmarks of many books with a single query instead of one query per book.
     */
    private fun loadBookmarksOfAll(books: Collection<BookInfo>) {
        if (books.size < BULK_BOOKMARKS_THRESHOLD) {
            for (bi in books)
                loadBookmarks(bi)
            return
        }
        val bookmarks = HashMap<Long, ArrayList<Bookmark>>()
        try {
            db.rawQuery(
                "${DBContract.BookmarkTable.SQL_QUERY_ALL} ORDER BY" +
                        " ${DBContract.BookmarkTable.COLUMN_NAME_PERCENT}," +
                        " ${DBContract.BookmarkTable.COLUMN_NAME_TYPE}",
                null
            ).use { rs ->
                while (rs.moveToNext()) {
                    val bm = Bookmark()
                    readBookmarkFromCursor(bm, rs)
                    bookmarks.getOrPut(rs.getLong(1)) { ArrayList() }.add(bm)
                }
            }
        } catch (e: SQLException) {
            log.error("loadBookmarksOfAll() error", e)
        }
        for (bi in books)
            bookmarks[bi.id]?.let { bi.setBookmarks(it) }
    }

    private fun loadBookmarks(list: ArrayList<Bookmark>, condition: String): Boolean {
        var found = false
        try {
            db.rawQuery("${DBContract.BookmarkTable.SQL_QUERY_ALL} WHERE $condition", null)
                .use { rs ->
                    if (rs.moveToFirst()) {
                        do {
                            val bm = Bookmark()
                            readBookmarkFromCursor(bm, rs)
                            list.add(bm)
                            found = true
                        } while (rs.moveToNext())
                    }
                }
        } catch (e: SQLException) {
            log.error("loadBookmarks() error", e)
        }
        return found
    }

    private fun saveBookAuthors(
        bookId: Long,
        authorIdsToInsert: Collection<Long>?,
        authorIdsToRemove: Collection<Long>?
    ) {
        if (authorIdsToInsert.isNullOrEmpty() && authorIdsToRemove.isNullOrEmpty()) {
            log.debug("saveBookAuthors(): nothing to save, exiting")
            return
        }
        var insertStmt: SQLiteStatement? = null
        try {
            if (!authorIdsToInsert.isNullOrEmpty()) {
                insertStmt = db.compileStatement(
                    "INSERT OR IGNORE INTO ${DBContract.BookAuthorTable.TABLE_NAME} " +
                            "(${DBContract.BookAuthorTable.COLUMN_NAME_BOOK},${DBContract.BookAuthorTable.COLUMN_NAME_AUTHOR}) " +
                            "VALUES ($bookId,?)"
                )
                for (id in authorIdsToInsert) {
                    insertStmt.bindLong(1, id)
                    insertStmt.executeInsert()
                }
            }
            if (!authorIdsToRemove.isNullOrEmpty()) {
                for (id in authorIdsToRemove) {
                    db.execSQL(
                        "DELETE FROM ${DBContract.BookAuthorTable.TABLE_NAME} " +
                                "WHERE ${DBContract.BookAuthorTable.COLUMN_NAME_BOOK}=$bookId AND " +
                                "${DBContract.BookAuthorTable.COLUMN_NAME_AUTHOR}=$id"
                    )
                }
            }
        } finally {
            insertStmt?.close()
        }
    }

    private fun saveBookKeywords(
        bookId: Long,
        keywordIdsToInsert: Collection<Long>?,
        keywordIdsToRemove: Collection<Long>?
    ) {
        if (keywordIdsToInsert.isNullOrEmpty() && keywordIdsToRemove.isNullOrEmpty()) {
            log.debug("saveBookKeywords(): nothing to save, exiting")
            return
        }
        var insertStmt: SQLiteStatement? = null
        try {
            if (!keywordIdsToInsert.isNullOrEmpty()) {
                insertStmt = db.compileStatement(
                    "INSERT OR IGNORE INTO ${DBContract.BookKeywordTable.TABLE_NAME} " +
                            "(${DBContract.BookKeywordTable.COLUMN_NAME_BOOK},${DBContract.BookKeywordTable.COLUMN_NAME_KEYWORD}) " +
                            "VALUES ($bookId,?)"
                )
                for (id in keywordIdsToInsert) {
                    insertStmt.bindLong(1, id)
                    insertStmt.executeInsert()
                }
            }
            if (!keywordIdsToRemove.isNullOrEmpty()) {
                for (id in keywordIdsToRemove) {
                    db.execSQL(
                        "DELETE FROM ${DBContract.BookKeywordTable.TABLE_NAME} " +
                                "WHERE ${DBContract.BookKeywordTable.COLUMN_NAME_BOOK}=$bookId AND " +
                                "${DBContract.BookKeywordTable.COLUMN_NAME_KEYWORD}=$id"
                    )
                }
            }
        } finally {
            insertStmt?.close()
        }
    }

    private fun saveBookGenres(
        bookId: Long,
        genresIdsToInsert: Collection<Int>?,
        genresIdsToRemove: Collection<Int>?
    ) {
        if (genresIdsToInsert.isNullOrEmpty() && genresIdsToRemove.isNullOrEmpty()) {
            log.debug("saveBookGenres(): nothing to save, exiting")
            return
        }
        var insertStmt: SQLiteStatement? = null
        try {
            if (!genresIdsToInsert.isNullOrEmpty()) {
                insertStmt = db.compileStatement(
                    "INSERT OR IGNORE INTO ${DBContract.BookGenreTable.TABLE_NAME} " +
                            "(${DBContract.BookGenreTable.COLUMN_NAME_BOOK},${DBContract.BookGenreTable.COLUMN_NAME_GENRE}) " +
                            "VALUES ($bookId,?)"
                )
                for (id in genresIdsToInsert) {
                    insertStmt.bindLong(1, id.toLong())
                    insertStmt.executeInsert()
                }
            }
            if (!genresIdsToRemove.isNullOrEmpty()) {
                for (id in genresIdsToRemove) {
                    db.execSQL(
                        "DELETE FROM ${DBContract.BookGenreTable.TABLE_NAME} " +
                                "WHERE ${DBContract.BookGenreTable.COLUMN_NAME_BOOK}=$bookId AND " +
                                "${DBContract.BookGenreTable.COLUMN_NAME_GENRE}=$id"
                    )
                }
            }
        } finally {
            insertStmt?.close()
        }
    }

    private fun saveBookUnsupportedGenres(
        bookId: Long,
        genresIdsToInsert: Collection<Long>?,
        genresIdsToRemove: Collection<Long>?
    ) {
        if (genresIdsToInsert.isNullOrEmpty() && genresIdsToRemove.isNullOrEmpty()) {
            log.debug("saveBookUnsupportedGenres(): nothing to save, exiting")
            return
        }
        var insertStmt: SQLiteStatement? = null
        try {
            if (!genresIdsToInsert.isNullOrEmpty()) {
                insertStmt = db.compileStatement(
                    "INSERT OR IGNORE INTO ${DBContract.BookUnsupportedGenreTable.TABLE_NAME} " +
                            "(${DBContract.BookUnsupportedGenreTable.COLUMN_NAME_BOOK},${DBContract.BookUnsupportedGenreTable.COLUMN_NAME_UNSUPPORTED_GENRE}) " +
                            "VALUES ($bookId,?)"
                )
                for (id in genresIdsToInsert) {
                    insertStmt.bindLong(1, id)
                    insertStmt.executeInsert()
                }
            }
            if (!genresIdsToRemove.isNullOrEmpty()) {
                for (id in genresIdsToRemove) {
                    db.execSQL(
                        "DELETE FROM ${DBContract.BookUnsupportedGenreTable.TABLE_NAME} " +
                                "WHERE ${DBContract.BookUnsupportedGenreTable.COLUMN_NAME_BOOK}=$bookId AND " +
                                "${DBContract.BookUnsupportedGenreTable.COLUMN_NAME_UNSUPPORTED_GENRE}=$id"
                    )
                }
            }
        } finally {
            insertStmt?.close()
        }
    }

    /**
     * Load all books with reading information (status, rating, progress or bookmarks)
     * @return collection of books with reading info
     */
    fun loadAllReadingInfo(): Collection<BookInfo>? {
        val resList = ArrayList<BookInfo>()
        val query = "${DBContract.BookTable.SQL_QUERY_ALL} " +
                "WHERE ${DBContract.BookTable.COLUMN_NAME_STATUS} > 0 " +
                "OR ${DBContract.BookTable.COLUMN_NAME_RATING} > 0 " +
                "OR EXISTS (SELECT 1 FROM ${DBContract.BookmarkTable.TABLE_NAME} B " +
                "WHERE B.${DBContract.BookmarkTable.COLUMN_NAME_BOOK} = ${DBContract.BookTable.TABLE_NAME}.${BaseColumns._ID})"
        try {
            db.rawQuery(query, null).use { rs ->
                if (rs.moveToFirst()) {
                    do {
                        val bi = BookInfo()
                        readBookInfoFromCursor(bi, rs)
                        resList.add(bi)
                    } while (rs.moveToNext())
                }
            }
        } catch (e: SQLException) {
            log.error("loadAllReadingInfo() error", e)
        }
        loadBookmarksOfAll(resList)
        return if (resList.isEmpty()) null else resList
    }

    /**
     * Restore reading information for multiple books.
     * Searches existing books by fingerprint and updates them,
     * or creates a placeholder record if book is not found.
     * @param books collection of books with reading info to restore
     * @param mergeMode if true, merge imported bookmarks with existing ones
     *                  instead of replacing them. Existing bookmarks not present
     *                  in the import are preserved.
     * @return true if at least one book was restored
     */
    fun restoreReadingInfo(
        books: Collection<BookInfo>,
        mergeMode: Boolean = false,
        sessions: Collection<ReadingInfoBackup.ReadingHistoryEntry> = emptyList()
    ): Boolean {
        var successCount = 0
        try {
            db.beginTransaction()
            for (book in books) {
                val fingerprint = book.fileInfo.fingerprint
                if (fingerprint.isNullOrEmpty()) continue

                val existingList = findBooksByFingerprint(fingerprint)
                if (existingList != null && existingList.isNotEmpty()) {
                    for (existing in existingList) {
                        existing.readingStatus = book.readingStatus
                        existing.rating = book.rating
                        restoreDescription(existing, book)
                        if (mergeMode) {
                            mergeBookmarks(existing, book)
                        } else {
                            existing.setBookmarks(book.allBookmarks)
                        }
                        if (saveBookInfo(existing)) {
                            successCount++
                        }
                    }
                } else {
                    val placeholder = BookInfo(book)
                    placeholder.id = null
                    placeholder.fileInfo.isRestoredPlaceholder = true
                    placeholder.fileInfo.pathName = "restored://$fingerprint"
                    placeholder.fileInfo.dirPath = null
                    if (saveBookInfo(placeholder)) {
                        successCount++
                    }
                }
            }
            restoreReadingSessions(sessions)
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            log.error("restoreReadingInfo() failed", e)
            successCount = 0
        } finally {
            db.endTransaction()
        }
        if (successCount == 0) loadHandbooks()
        return successCount > 0
    }

    /** What the user may have edited comes from [imported]; an export can also be made without it. */
    private fun restoreDescription(existing: BookInfo, imported: BookInfo) {
        if (!imported.title.isNullOrBlank())
            existing.title = imported.title
        if (!imported.authors.isNullOrEmpty())
            existing.authors = imported.authors
        if (!imported.series.isNullOrBlank()) {
            existing.series = imported.series
            existing.seriesNumber = imported.seriesNumber
        }
        if (existing.language.isNullOrBlank())
            existing.language = imported.language
        if (existing.description.isNullOrBlank())
            existing.description = imported.description
    }

    /** Adds the sessions that are not known yet: the same export can be imported more than once. */
    private fun restoreReadingSessions(sessions: Collection<ReadingInfoBackup.ReadingHistoryEntry>) {
        if (sessions.isEmpty())
            return
        val known = HashSet<Pair<Long, Long>>()
        db.rawQuery(
            "SELECT ${DBContract.ReadingSessionTable.COLUMN_NAME_BOOK_ID}," +
                    " ${DBContract.ReadingSessionTable.COLUMN_NAME_START_TIME}" +
                    " FROM ${DBContract.ReadingSessionTable.TABLE_NAME}",
            null
        ).use { rs ->
            while (rs.moveToNext())
                known.add(Pair(rs.getLong(0), rs.getLong(1)))
        }
        var added = 0
        for ((fingerprint, ofBook) in sessions.groupBy { it.fingerprint }) {
            val bookId = findBooksByFingerprint(fingerprint)?.firstOrNull()?.id
            if (bookId == null) {
                log.warn("no book for ${ofBook.size} reading sessions")
                continue
            }
            for (session in ofBook) {
                if (known.add(Pair(bookId, session.startTime)) &&
                    saveReadingSession(
                        ReadingSession(bookId = bookId, startTime = session.startTime, duration = session.duration)
                    )
                )
                    added++
            }
        }
        log.info("restored $added of ${sessions.size} reading sessions")
    }

    /**
     * Merge bookmarks from imported book into existing book.
     * - Imported bookmarks overwrite existing ones with the same uniqueKey
     * - Existing bookmarks not in the import are preserved
     * - For TYPE_LAST_POSITION, keeps the one with higher readingTime/percent
     */
    private fun mergeBookmarks(existing: BookInfo, imported: BookInfo) {
        val existingBookmarks = existing.allBookmarks
        val importedBookmarks = imported.allBookmarks

        val existingByKey = HashMap<String, Bookmark>()
        for (bm in existingBookmarks) {
            existingByKey[bm.uniqueKey] = bm
        }

        val merged = ArrayList<Bookmark>()
        val processedKeys = HashSet<String>()

        for (importedBm in importedBookmarks) {
            val key = importedBm.uniqueKey
            processedKeys.add(key)
            val existingBm = existingByKey[key]
            if (existingBm != null) {
                if (key == "l") {
                    // For last position, keep the one with more progress
                    val importedTime = importedBm.readingTime
                    val existingTime = existingBm.readingTime
                    val importedPct = importedBm.percent
                    val existingPct = existingBm.percent
                    if (importedTime > existingTime || (importedTime == existingTime && importedPct >= existingPct)) {
                        merged.add(importedBm)
                    } else {
                        merged.add(existingBm)
                    }
                } else {
                    // For other bookmarks, imported wins
                    merged.add(importedBm)
                }
            } else {
                // New bookmark from import
                merged.add(importedBm)
            }
        }

        // Keep existing bookmarks not present in the import
        for (existingBm in existingBookmarks) {
            val key = existingBm.uniqueKey
            if (!processedKeys.contains(key)) {
                merged.add(existingBm)
            }
        }

        existing.setBookmarks(merged)
    }

    private fun readBookInfoFromCursor(bookInfo: BookInfo, rs: Cursor) {
        val fileInfo = bookInfo.fileInfo
        bookInfo.id = rs.getLong(0)
        val filePath = rs.getString(1)
        fileInfo.dirPath = rs.getString(2)
        fileInfo.fileName = rs.getString(3)
        bookInfo.title = rs.getString(4)
        val authorsRead = rs.getString(5)
        val keywordsRead = rs.getString(6)
        val genresRead = rs.getString(7)
        val unsupportedGenresRead = rs.getString(8)
        bookInfo.series = rs.getStringWithNull(9)
        bookInfo.seriesNumber = rs.getIntWithNull(10)
        bookInfo.format = DocumentFormat.byId(rs.getInt(11))
        fileInfo.size = rs.getLongAllowNull(12, 0)
        fileInfo.arcSize = rs.getLongAllowNull(13, 0)
        fileInfo.packSize = rs.getLongAllowNull(14, 0)
        fileInfo.lastAccessTime = rs.getLong(15)
        fileInfo.modificationTime = rs.getLong(16)
        bookInfo.flags = rs.getInt(17)
        bookInfo.language = rs.getStringWithNull(18)
        bookInfo.description = AndroidUtils.sanitizeHtmlText(rs.getStringWithNull(19))
        fileInfo.fingerprint = rs.getStringWithNull(20)
        bookInfo.isFileMissing = rs.getIntAllowNull(21, 0) != 0
        val defaultMode = ReaderEngines.active.defaultRenderingMode
        bookInfo.domVersion = rs.getIntAllowNull(22, defaultMode.domVersion)
        bookInfo.blockRenderingFlags =
            rs.getIntAllowNull(23, defaultMode.blockRenderingFlags)
        bookInfo.readingStatus = BookInfo.ReadingStatus.byOrdinal(rs.getInt(24))
        bookInfo.rating = rs.getInt(25)
        bookInfo.extraData = rs.getBlobWithNull(26)
        bookInfo.encryption = BookEncryption.byId(rs.getIntWithNull(27))

        val parts = FileInfo.splitArcName(filePath)
        if (null != parts[1]) {
            fileInfo.isArchive = true
        }
        fileInfo.pathName = parts[0]
        fileInfo.archiveName = parts[1]

        val authorsArray = authorsRead?.split("|")
        if (authorsArray?.isNotEmpty() == true) {
            val authorsFab = HashSet<String>(authorsArray.size)
            for (author in authorsArray) {
                if (author.isNotEmpty())
                    authorsFab.add(author)
            }
            bookInfo.authors = authorsFab
        } else {
            bookInfo.authors = null
        }

        val keywordsArray = keywordsRead?.split("|")
        if (keywordsArray?.isNotEmpty() == true) {
            val keywordsFab = HashSet<String>(keywordsArray.size)
            for (keyword in keywordsArray) {
                if (keyword.isNotEmpty())
                    keywordsFab.add(keyword)
            }
            bookInfo.keywords = keywordsFab
        } else {
            bookInfo.keywords = null
        }

        val genresArray = genresRead?.split("|")
        if (genresArray?.isNotEmpty() == true) {
            val genresFab = HashSet<Int>(genresArray.size)
            for (sId in genresArray) {
                val id = try {
                    sId.toInt(10)
                } catch (e: Exception) {
                    null
                }
                if (null != id)
                    genresFab.add(id)
            }
            bookInfo.genresIds = genresFab
        } else {
            bookInfo.genresIds = null
        }

        val unsupportedGenresArray = unsupportedGenresRead?.split("|")
        if (unsupportedGenresArray?.isNotEmpty() == true) {
            val genresFab = HashSet<String>(unsupportedGenresArray.size)
            for (genre in unsupportedGenresArray) {
                if (genre.isNotEmpty())
                    genresFab.add(genre)
            }
            bookInfo.unsupportedGenres = genresFab
        } else {
            bookInfo.unsupportedGenres = null
        }
    }

    private fun readBookmarkFromCursor(bookmark: Bookmark, rs: Cursor) {
        bookmark.id = rs.getLong(0)
        bookmark.type = rs.getInt(2)
        bookmark.percent = rs.getInt(3)
        bookmark.timeStamp = rs.getLong(4)
        bookmark.startPos = rs.getString(5)
        bookmark.endPos = rs.getString(6)
        bookmark.titleText = rs.getString(7)
        bookmark.posText = rs.getString(8)
        bookmark.snippetText = rs.getString(9)
        bookmark.setCommentText(rs.getString(10))
        bookmark.readingTime = rs.getLong(11)
    }

    fun saveReadingSession(session: ReadingSession): Boolean {
        try {
            val cv = ContentValues()
            cv.put(DBContract.ReadingSessionTable.COLUMN_NAME_BOOK_ID, session.bookId)
            cv.put(DBContract.ReadingSessionTable.COLUMN_NAME_START_TIME, session.startTime)
            cv.put(DBContract.ReadingSessionTable.COLUMN_NAME_DURATION, session.duration)
            val id = db.insertOrThrow(DBContract.ReadingSessionTable.TABLE_NAME, null, cv)
            if (id > 0) return true
        } catch (e: Exception) {
            log.error("saveReadingSession() failed", e)
        }
        return false
    }

    fun loadGlobalReadingHistory(): List<ReadingSession> {
        val list = mutableListOf<ReadingSession>()
        var cursor: Cursor? = null
        try {
            cursor = db.query(
                DBContract.ReadingSessionTable.TABLE_NAME,
                null,
                null,
                null,
                null,
                null,
                "${DBContract.ReadingSessionTable.COLUMN_NAME_START_TIME} DESC"
            )
            val idCol = cursor.getColumnIndexOrThrow(BaseColumns._ID)
            val bookIdCol = cursor.getColumnIndexOrThrow(DBContract.ReadingSessionTable.COLUMN_NAME_BOOK_ID)
            val startTimeCol = cursor.getColumnIndexOrThrow(DBContract.ReadingSessionTable.COLUMN_NAME_START_TIME)
            val durationCol = cursor.getColumnIndexOrThrow(DBContract.ReadingSessionTable.COLUMN_NAME_DURATION)
            while (cursor.moveToNext()) {
                list.add(
                    ReadingSession(
                        id = cursor.getLong(idCol),
                        bookId = cursor.getLong(bookIdCol),
                        startTime = cursor.getLong(startTimeCol),
                        duration = cursor.getLong(durationCol)
                    )
                )
            }
        } catch (e: Exception) {
            log.error("loadGlobalReadingHistory() failed", e)
        } finally {
            cursor?.close()
        }
        return list
    }

    fun deleteReadingSessionsByBookAndDay(bookId: Long, dayStart: Long, dayEnd: Long): Boolean {
        var res = false
        try {
            db.delete(
                DBContract.ReadingSessionTable.TABLE_NAME,
                "${DBContract.ReadingSessionTable.COLUMN_NAME_BOOK_ID} = ? AND ${DBContract.ReadingSessionTable.COLUMN_NAME_START_TIME} >= ? AND ${DBContract.ReadingSessionTable.COLUMN_NAME_START_TIME} < ?",
                arrayOf(bookId.toString(), dayStart.toString(), dayEnd.toString())
            )
            res = true
        } catch (e: Exception) {
            log.error("deleteReadingSessionsByBookAndDay() failed", e)
        }
        return res
    }

    fun loadBookReadingHistory(bookId: Long): List<ReadingSession> {
        val list = mutableListOf<ReadingSession>()
        var cursor: Cursor? = null
        try {
            cursor = db.query(
                DBContract.ReadingSessionTable.TABLE_NAME,
                null,
                "${DBContract.ReadingSessionTable.COLUMN_NAME_BOOK_ID} = ?",
                arrayOf(bookId.toString()),
                null,
                null,
                "${DBContract.ReadingSessionTable.COLUMN_NAME_START_TIME} DESC"
            )
            val idCol = cursor.getColumnIndexOrThrow(BaseColumns._ID)
            val bookIdCol = cursor.getColumnIndexOrThrow(DBContract.ReadingSessionTable.COLUMN_NAME_BOOK_ID)
            val startTimeCol = cursor.getColumnIndexOrThrow(DBContract.ReadingSessionTable.COLUMN_NAME_START_TIME)
            val durationCol = cursor.getColumnIndexOrThrow(DBContract.ReadingSessionTable.COLUMN_NAME_DURATION)
            while (cursor.moveToNext()) {
                list.add(
                    ReadingSession(
                        id = cursor.getLong(idCol),
                        bookId = cursor.getLong(bookIdCol),
                        startTime = cursor.getLong(startTimeCol),
                        duration = cursor.getLong(durationCol)
                    )
                )
            }
        } catch (e: Exception) {
            log.error("loadBookReadingHistory() failed", e)
        } finally {
            cursor?.close()
        }
        return list
    }

    fun saveAudiobooks(audiobooks: Collection<AudiobookInfo>): Boolean {
        try {
            db.beginTransaction()
            for (audiobook in audiobooks) {
                val seriesId = audiobook.series?.let { saveAudioSeries(it) }
                val audiobookId = saveAudiobook(audiobook, seriesId)
                if (audiobookId != null) {
                    saveAudioChapters(audiobookId, audiobook.chapters)
                    audiobook.progress?.let { saveAudiobookProgress(it.copy(audiobookId = audiobookId)) }
                }
            }
            db.setTransactionSuccessful()
            invalidateAudiobookCache()
            return true
        } catch (e: Exception) {
            log.error("saveAudiobooks() failed", e)
        } finally {
            db.endTransaction()
        }
        return false
    }

    fun loadAudiobooks(): List<AudiobookInfo> {
        mAudiobookCache?.let { return it }
        val audiobooks = mutableListOf<AudiobookInfo>()
        val seriesMap = mutableMapOf<Long, AudioSeries>()
        try {
            db.rawQuery(
                "SELECT ${BaseColumns._ID}, ${DBContract.AudioSeriesTable.COLUMN_NAME_ROOT_PATH}, ${DBContract.AudioSeriesTable.COLUMN_NAME_NAME}, ${DBContract.AudioSeriesTable.COLUMN_NAME_DISPLAY_NAME}, ${DBContract.AudioSeriesTable.COLUMN_NAME_SCANNER_DISPLAY_NAME}, ${DBContract.AudioSeriesTable.COLUMN_NAME_LAST_SCAN_TIME} FROM ${DBContract.AudioSeriesTable.TABLE_NAME}",
                null
            ).use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(BaseColumns._ID)
                val rootPathCol = cursor.getColumnIndexOrThrow(DBContract.AudioSeriesTable.COLUMN_NAME_ROOT_PATH)
                val nameCol = cursor.getColumnIndexOrThrow(DBContract.AudioSeriesTable.COLUMN_NAME_NAME)
                val displayNameCol = cursor.getColumnIndexOrThrow(DBContract.AudioSeriesTable.COLUMN_NAME_DISPLAY_NAME)
                val scannerDisplayNameCol = cursor.getColumnIndexOrThrow(DBContract.AudioSeriesTable.COLUMN_NAME_SCANNER_DISPLAY_NAME)
                val lastScanCol = cursor.getColumnIndexOrThrow(DBContract.AudioSeriesTable.COLUMN_NAME_LAST_SCAN_TIME)
                while (cursor.moveToNext()) {
                    val series = AudioSeries(
                        id = cursor.getLong(idCol),
                        rootPath = cursor.getString(rootPathCol),
                        name = cursor.getString(nameCol),
                        displayName = cursor.getString(displayNameCol),
                        scannerDisplayName = cursor.getStringWithNull(scannerDisplayNameCol),
                        lastScanTime = cursor.getLong(lastScanCol)
                    )
                    seriesMap[series.id!!] = series
                }
            }

            db.rawQuery(
                "SELECT ${BaseColumns._ID}, ${DBContract.AudiobookTable.COLUMN_NAME_FOLDER_PATH}, ${DBContract.AudiobookTable.COLUMN_NAME_FOLDER_NAME}, ${DBContract.AudiobookTable.COLUMN_NAME_TITLE}, ${DBContract.AudiobookTable.COLUMN_NAME_DESCRIPTION}, ${DBContract.AudiobookTable.COLUMN_NAME_COVER_URI}, ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_TITLE}, ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_DESCRIPTION}, ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_COVER_URI}, ${DBContract.AudiobookTable.COLUMN_NAME_SERIES}, ${DBContract.AudiobookTable.COLUMN_NAME_ARTIST}, ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_ARTIST}, ${DBContract.AudiobookTable.COLUMN_NAME_ALBUM}, ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_ALBUM}, ${DBContract.AudiobookTable.COLUMN_NAME_TOTAL_DURATION_MS}, ${DBContract.AudiobookTable.COLUMN_NAME_LAST_SCAN_TIME} FROM ${DBContract.AudiobookTable.TABLE_NAME} ORDER BY ${DBContract.AudiobookTable.COLUMN_NAME_TITLE} COLLATE NOCASE",
                null
            ).use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(BaseColumns._ID)
                val folderPathCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_FOLDER_PATH)
                val folderNameCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_FOLDER_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_TITLE)
                val descriptionCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_DESCRIPTION)
                val coverUriCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_COVER_URI)
                val scannerTitleCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_TITLE)
                val scannerDescriptionCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_DESCRIPTION)
                val scannerCoverUriCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_COVER_URI)
                val seriesCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_SERIES)
                val artistCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_ARTIST)
                val scannerArtistCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_ALBUM)
                val scannerAlbumCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_ALBUM)
                val totalDurationCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_TOTAL_DURATION_MS)
                val lastScanCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookTable.COLUMN_NAME_LAST_SCAN_TIME)
                while (cursor.moveToNext()) {
                    val audiobookId = cursor.getLong(idCol)
                    val seriesId = if (cursor.isNull(seriesCol)) null else cursor.getLong(seriesCol)
                    val audiobookSeries = seriesId?.let { seriesMap[it] }
                    val audiobook = AudiobookInfo(
                        id = audiobookId,
                        folderPath = cursor.getString(folderPathCol),
                        folderName = cursor.getString(folderNameCol),
                        title = cursor.getString(titleCol),
                        scannerTitle = cursor.getStringWithNull(scannerTitleCol),
                        description = AndroidUtils.sanitizeHtmlText(cursor.getStringWithNull(descriptionCol)),
                        scannerDescription = AndroidUtils.sanitizeHtmlText(cursor.getStringWithNull(scannerDescriptionCol)),
                        coverUri = cursor.getString(coverUriCol),
                        scannerCoverUri = cursor.getStringWithNull(scannerCoverUriCol),
                        series = audiobookSeries,
                        scannerSeries = audiobookSeries?.copy(displayName = audiobookSeries.scannerDisplayName),
                        artist = cursor.getString(artistCol),
                        scannerArtist = cursor.getStringWithNull(scannerArtistCol),
                        album = cursor.getString(albumCol),
                        scannerAlbum = cursor.getStringWithNull(scannerAlbumCol),
                        totalDurationMs = cursor.getLong(totalDurationCol),
                        chapters = loadAudioChapters(audiobookId),
                        progress = loadAudiobookProgress(audiobookId),
                        lastScanTime = cursor.getLong(lastScanCol)
                    )
                    audiobooks.add(audiobook)
                }
            }
        } catch (e: Exception) {
            log.error("loadAudiobooks() failed", e)
        }
        cacheAudiobooks(audiobooks)
        return audiobooks
    }

    fun loadAudiobookById(audiobookId: Long): AudiobookInfo? {
        mAudiobookCacheById[audiobookId]?.let { return it }
        return loadAudiobooks().firstOrNull { it.id == audiobookId }
    }

    fun saveAudiobookProgress(progress: AudiobookProgress): Boolean {
        try {
            val cv = ContentValues()
            cv.put(DBContract.AudiobookProgressTable.COLUMN_NAME_AUDIOBOOK, progress.audiobookId)
            cv.put(DBContract.AudiobookProgressTable.COLUMN_NAME_CHAPTER_INDEX, progress.chapterIndex)
            cv.put(DBContract.AudiobookProgressTable.COLUMN_NAME_POSITION_MS, progress.positionMs)
            cv.put(DBContract.AudiobookProgressTable.COLUMN_NAME_UPDATED_AT, progress.updatedAt)
            db.insertWithOnConflict(
                DBContract.AudiobookProgressTable.TABLE_NAME,
                null,
                cv,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            invalidateAudiobookCache()
            return true
        } catch (e: Exception) {
            log.error("saveAudiobookProgress() failed", e)
        }
        return false
    }

    fun loadAudiobookProgress(audiobookId: Long): AudiobookProgress? {
        mAudiobookCacheById[audiobookId]?.progress?.let { return it }
        try {
            db.query(
                DBContract.AudiobookProgressTable.TABLE_NAME,
                null,
                "${DBContract.AudiobookProgressTable.COLUMN_NAME_AUDIOBOOK} = ?",
                arrayOf(audiobookId.toString()),
                null,
                null,
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    val chapterIndexCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookProgressTable.COLUMN_NAME_CHAPTER_INDEX)
                    val positionCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookProgressTable.COLUMN_NAME_POSITION_MS)
                    val updatedCol = cursor.getColumnIndexOrThrow(DBContract.AudiobookProgressTable.COLUMN_NAME_UPDATED_AT)
                    return AudiobookProgress(
                        audiobookId = audiobookId,
                        chapterIndex = cursor.getInt(chapterIndexCol),
                        positionMs = cursor.getLong(positionCol),
                        updatedAt = cursor.getLong(updatedCol)
                    )
                }
            }
        } catch (e: Exception) {
            log.error("loadAudiobookProgress() failed", e)
        }
        return null
    }

    fun saveAudiobookSeries(series: AudioSeries): Long? {
        val result = saveAudioSeries(series)
        if (result != null) invalidateAudiobookCache()
        return result
    }

    private fun saveAudioSeries(series: AudioSeries): Long? {
        try {
            val existing = findAudioSeriesId(series.rootPath)
            val cv = ContentValues()
            cv.put(DBContract.AudioSeriesTable.COLUMN_NAME_ROOT_PATH, series.rootPath)
            cv.put(DBContract.AudioSeriesTable.COLUMN_NAME_NAME, series.name)
            cv.put(DBContract.AudioSeriesTable.COLUMN_NAME_DISPLAY_NAME, series.displayName)
            cv.put(DBContract.AudioSeriesTable.COLUMN_NAME_SCANNER_DISPLAY_NAME, series.scannerDisplayName)
            cv.put(DBContract.AudioSeriesTable.COLUMN_NAME_LAST_SCAN_TIME, series.lastScanTime)
            return if (existing == null) {
                db.insertOrThrow(DBContract.AudioSeriesTable.TABLE_NAME, null, cv)
            } else {
                db.update(DBContract.AudioSeriesTable.TABLE_NAME, cv, "${BaseColumns._ID} = ?", arrayOf(existing.toString()))
                existing
            }
        } catch (e: Exception) {
            log.error("saveAudioSeries() failed", e)
        }
        return null
    }

    private fun saveAudiobook(audiobook: AudiobookInfo, seriesId: Long?): Long? {
        try {
            val existing = findAudiobookId(audiobook.folderPath)
            val cv = ContentValues()
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_FOLDER_PATH, audiobook.folderPath)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_FOLDER_NAME, audiobook.folderName)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_TITLE, audiobook.title)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_DESCRIPTION, audiobook.description)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_COVER_URI, audiobook.coverUri)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_TITLE, audiobook.scannerTitle)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_DESCRIPTION, audiobook.scannerDescription)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_COVER_URI, audiobook.scannerCoverUri)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_SERIES, seriesId)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_ARTIST, audiobook.artist)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_ARTIST, audiobook.scannerArtist)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_ALBUM, audiobook.album)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_SCANNER_ALBUM, audiobook.scannerAlbum)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_TOTAL_DURATION_MS, audiobook.totalDurationMs)
            cv.put(DBContract.AudiobookTable.COLUMN_NAME_LAST_SCAN_TIME, audiobook.lastScanTime)
            return if (existing == null) {
                db.insertOrThrow(DBContract.AudiobookTable.TABLE_NAME, null, cv)
            } else {
                db.update(DBContract.AudiobookTable.TABLE_NAME, cv, "${BaseColumns._ID} = ?", arrayOf(existing.toString()))
                existing
            }
        } catch (e: Exception) {
            log.error("saveAudiobook() failed", e)
        }
        return null
    }

    private fun saveAudioChapters(audiobookId: Long, chapters: List<AudioChapter>) {
        try {
            db.delete(
                DBContract.AudioChapterTable.TABLE_NAME,
                "${DBContract.AudioChapterTable.COLUMN_NAME_AUDIOBOOK} = ?",
                arrayOf(audiobookId.toString())
            )
            for (chapter in chapters) {
                val cv = ContentValues()
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_AUDIOBOOK, audiobookId)
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_TITLE, chapter.title)
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_FILE_NAME, chapter.fileName)
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_URI, chapter.uri)
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_SORT_ORDER, chapter.sortOrder)
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_TRACK_NUMBER, chapter.trackNumber)
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_ARTIST, chapter.artist)
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_ALBUM, chapter.album)
                cv.put(DBContract.AudioChapterTable.COLUMN_NAME_DURATION_MS, chapter.durationMs)
                db.insertOrThrow(DBContract.AudioChapterTable.TABLE_NAME, null, cv)
            }
        } catch (e: Exception) {
            log.error("saveAudioChapters() failed", e)
        }
    }

    private fun loadAudioChapters(audiobookId: Long): List<AudioChapter> {
        val chapters = mutableListOf<AudioChapter>()
        try {
            db.query(
                DBContract.AudioChapterTable.TABLE_NAME,
                null,
                "${DBContract.AudioChapterTable.COLUMN_NAME_AUDIOBOOK} = ?",
                arrayOf(audiobookId.toString()),
                null,
                null,
                "${DBContract.AudioChapterTable.COLUMN_NAME_SORT_ORDER} ASC, ${DBContract.AudioChapterTable.COLUMN_NAME_FILE_NAME} COLLATE NOCASE"
            ).use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(BaseColumns._ID)
                val titleCol = cursor.getColumnIndexOrThrow(DBContract.AudioChapterTable.COLUMN_NAME_TITLE)
                val fileNameCol = cursor.getColumnIndexOrThrow(DBContract.AudioChapterTable.COLUMN_NAME_FILE_NAME)
                val uriCol = cursor.getColumnIndexOrThrow(DBContract.AudioChapterTable.COLUMN_NAME_URI)
                val sortOrderCol = cursor.getColumnIndexOrThrow(DBContract.AudioChapterTable.COLUMN_NAME_SORT_ORDER)
                val trackNumberCol = cursor.getColumnIndexOrThrow(DBContract.AudioChapterTable.COLUMN_NAME_TRACK_NUMBER)
                val artistCol = cursor.getColumnIndexOrThrow(DBContract.AudioChapterTable.COLUMN_NAME_ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(DBContract.AudioChapterTable.COLUMN_NAME_ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(DBContract.AudioChapterTable.COLUMN_NAME_DURATION_MS)
                while (cursor.moveToNext()) {
                    chapters.add(
                        AudioChapter(
                            id = cursor.getLong(idCol),
                            audiobookId = audiobookId,
                            title = cursor.getString(titleCol),
                            fileName = cursor.getString(fileNameCol),
                            uri = cursor.getString(uriCol),
                            sortOrder = cursor.getInt(sortOrderCol),
                            trackNumber = if (cursor.isNull(trackNumberCol)) null else cursor.getInt(trackNumberCol),
                            artist = cursor.getString(artistCol),
                            album = cursor.getString(albumCol),
                            durationMs = cursor.getLong(durationCol)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            log.error("loadAudioChapters() failed", e)
        }
        return chapters
    }

    private fun findAudioSeriesId(rootPath: String): Long? {
        try {
            db.query(
                DBContract.AudioSeriesTable.TABLE_NAME,
                arrayOf(BaseColumns._ID),
                "${DBContract.AudioSeriesTable.COLUMN_NAME_ROOT_PATH} = ?",
                arrayOf(rootPath),
                null,
                null,
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) return cursor.getLong(0)
            }
        } catch (e: Exception) {
            log.error("findAudioSeriesId() failed", e)
        }
        return null
    }

    private fun findAudiobookId(folderPath: String): Long? {
        try {
            db.query(
                DBContract.AudiobookTable.TABLE_NAME,
                arrayOf(BaseColumns._ID),
                "${DBContract.AudiobookTable.COLUMN_NAME_FOLDER_PATH} = ?",
                arrayOf(folderPath),
                null,
                null,
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) return cursor.getLong(0)
            }
        } catch (e: Exception) {
            log.error("findAudiobookId() failed", e)
        }
        return null
    }

    /** Also needed after a transaction was undone: names added in it have ids that don't exist any more. */
    private fun loadHandbooks() {
        val handbooks = listOf(
            mAuthorsHandbook, mSeriesHandbook, mKeywordsHandbook, mDirectoriesHandbook, mUnsupportedGenresHandbook
        )
        handbooks.forEach { it.clear() }
        loadAuthorsHandbook(mAuthorsHandbook)
        loadSeriesHandbook(mSeriesHandbook)
        loadKeywordsHandbook(mKeywordsHandbook)
        loadDirectoriesHandbook(mDirectoriesHandbook)
        loadUnsupportedGenresHandbook(mUnsupportedGenresHandbook)
    }

    init {
        loadHandbooks()
    }

    companion object {
        private const val BULK_BOOKMARKS_THRESHOLD = 10
        private val log = SRLog.create("dbwrapper")

        private fun documentFormatToInt(format: DocumentFormat): Int {
            return format.ordinal
        }

        private fun readingStatusToInt(status: BookInfo.ReadingStatus): Int {
            return status.ordinal
        }
    }
}
