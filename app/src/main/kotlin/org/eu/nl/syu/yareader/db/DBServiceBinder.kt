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

import android.database.SQLException
import android.os.Binder
import org.eu.nl.syu.yareader.backup.ReadingInfoBackup
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.audio.AudioSeries
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress


/**
 * Class used for the client Binder.  Because we know this service always
 * runs in the same process as its clients, we don't need to deal with IPC.
 *
 * Most of the functions in this class use callbacks to return a result.
 * We use the caller's thread handle for this, so the callback is executed on the caller's thread.
 */
class DBServiceBinder(val service: DBService) : Binder() {

    private fun callerQueue() = TaskQueues.currentOrMain()

    fun isDatabaseReady(): Boolean {
        return service.isDatabaseOpened()
    }

    fun databaseOpenError(): SQLException? = service.databaseOpenError()

    fun loadBookInfo(fileInfo: FileInfo, callback: DBService.BookInfoLoadingCallback) {
        service.loadBookInfo(FileInfo(fileInfo), callback, callerQueue())
    }

    /**
     * Save book information
     * @param bookInfo book information to save
     * @param callback callback to run at the end of the save operation
     *
     * If the callback is not null, the callback will be called even if no books are saved.
     */
    fun saveBookInfo(bookInfo: BookInfo, callback: DBService.BooleanResultCallback? = null) {
        service.saveBookInfo(BookInfo(bookInfo), callback, callerQueue())
    }

    /**
     * Saving information about multiple books
     * @param books collection of the book information
     * @param callback callback to run at the end of the save operation
     *
     * If the callback is not null, the callback will be called even if no books are saved.
     */
    fun saveMultipleBookInfo(
        books: Collection<BookInfo>,
        callback: DBService.BooksOperationCallback? = null
    ) {
        service.saveMultipleBookInfo(books, callback, callerQueue())
    }

    /**
     * Find books by fingerprint or by book metadata (if fingerprint not specified)
     * @param bookInfo book metadata
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if no books are found. In this case, the `books` callback argument will be null.
     */
    fun findBooks(bookInfo: BookInfo, callback: DBService.BookSearchCallback) {
        service.findBooks(bookInfo, callback, callerQueue())
    }

    /**
     * Find book by path
     * @param path full path to book
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if no books are found. In this case, the `books` callback argument will be null.
     */
    fun findBooksByPathName(path: String, callback: DBService.BookSearchCallback) {
        service.findBooksByPathName(path, callback, callerQueue())
    }

    /**
     * Find book by fingerprint
     * @param fingerprint fingerprint to search
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if no books are found. In this case, the `books` callback argument will be null.
     */
    fun findBooksByFingerprint(fingerprint: String, callback: DBService.BookSearchCallback) {
        service.findBooksByFingerprint(fingerprint, callback, callerQueue())
    }

    /**
     * Load the paths of all books in the library.
     */
    fun loadBookPaths(callback: DBService.BookPathsCallback) {
        service.loadBookPaths(callback, callerQueue())
    }

    fun loadMissingBooks(callback: DBService.BooksLoadingCallback) {
        service.loadMissingBooks(callback, callerQueue())
    }

    fun recordMissingBooks(changes: List<MissingChange>, callback: DBService.StringResultCallback? = null) {
        service.recordMissingBooks(changes, callback, callerQueue())
    }

    fun updateBookPathByFingerprint(
        fingerprint: String,
        newPath: String,
        newDirPath: String?,
        newFileName: String?,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.updateBookPathByFingerprint(
            fingerprint,
            newPath,
            newDirPath,
            newFileName,
            callback,
            callerQueue()
        )
    }

    fun markBookMissing(bookId: Long, callback: DBService.BooleanResultCallback? = null) {
        service.markBookMissing(bookId, callback, callerQueue())
    }

    fun setBookEncryption(bookId: Long, encryption: BookEncryption, callback: DBService.BooleanResultCallback? = null) {
        service.setBookEncryption(bookId, encryption, callback, callerQueue())
    }

    fun clearBookMissing(bookId: Long, callback: DBService.BooleanResultCallback? = null) {
        service.clearBookMissing(bookId, callback, callerQueue())
    }

    fun portBookInfo(
        sourceBookId: Long,
        targetBookId: Long,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.portBookInfo(sourceBookId, targetBookId, callback, callerQueue())
    }

    /**
     * Get book cover image data
     * @param bookInfo book information for which to get the book cover image
     * @param callback callback to run when cover data is loaded
     */
    fun getBookCoverData(bookInfo: BookInfo, callback: DBService.BookCoverDataResultCallback) {
        service.getBookCoverData(bookInfo, callback, callerQueue())
    }

    fun loadOverviewCacheRecord(
        cacheKey: String,
        callback: DBService.OverviewCacheRecordLoadingCallback
    ) {
        service.loadOverviewCacheRecord(cacheKey, callback, callerQueue())
    }

    fun loadRecentOverviewCacheRecords(
        maxCount: Int,
        callback: DBService.OverviewCacheRecordsLoadingCallback
    ) {
        service.loadRecentOverviewCacheRecords(maxCount, callback, callerQueue())
    }

    /**
     * Save book cover image data
     * @param bookInfo book information for which to get the book cover image
     * @param data book cover image data to save
     * @param callback callback to run when cover data is saved
     */
    internal fun saveBookCoverData(
        bookInfo: BookInfo,
        data: ByteArray?,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.saveBookCoverData(bookInfo, data, callback, callerQueue())
    }

    fun saveOverviewCacheRecord(
        record: OverviewCacheRecord,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.saveOverviewCacheRecord(record, callback, callerQueue())
    }

    /**
     * Saving book cover image data for multiple books
     * @param covers image data map for multiple books
     * @param callback callback to run when cover data is saved
     *
     * If the callback is not null, the callback will be called even if no book covers are saved.
     */
    internal fun saveMultipleBookCoverData(
        covers: Map<BookInfo, ByteArray?>,
        callback: DBService.BooksOperationCallback? = null
    ) {
        service.saveMultipleBookCoverData(covers, callback, callerQueue())
    }

    /**
     * Delete all stored book cover images so they will be re-extracted on next access.
     * @param callback callback with success result
     */
    fun clearAllBookCovers(callback: DBService.BooleanResultCallback? = null) {
        service.clearAllBookCovers(callback, callerQueue())
    }

    fun clearOverviewCache(callback: DBService.BooleanResultCallback? = null) {
        service.clearOverviewCache(callback, callerQueue())
    }

    fun clearOverviewCacheByBookId(bookId: Long, callback: DBService.BooleanResultCallback? = null) {
        service.clearOverviewCacheByBookId(bookId, callback, callerQueue())
    }

    fun clearOverviewCacheByPathKey(pathKey: String, callback: DBService.BooleanResultCallback? = null) {
        service.clearOverviewCacheByPathKey(pathKey, callback, callerQueue())
    }

    fun clearOverviewCacheByType(cacheType: String, callback: DBService.BooleanResultCallback? = null) {
        service.clearOverviewCacheByType(cacheType, callback, callerQueue())
    }

    /**
     * Load recent books (with bookmarks)
     * @param maxCount maximum items count in result
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if no recent books are found. In this case, the `books` callback argument will be empty.
     */
    fun loadRecentBooks(maxCount: Int, callback: DBService.BooksLoadingCallback) {
        service.loadRecentBooks(maxCount, callback, callerQueue())
    }

    /**
     * Remove book from recent list
     * @param bookInfo book info to remove from recent list
     * @param callback callback to run at the end of remove process
     *
     * The callback will be called regardless of result.
     */
    fun removeBooksFromRecent(bookInfo: BookInfo, callback: DBService.BooleanResultCallback) {
        service.removeBooksFromRecent(bookInfo, callback, callerQueue())
    }

    /**
     * Remove multiple books from recent list
     * @param books books collection to be deleted
     * @param callback callback to run at the end of operation
     */
    fun removeMultipleBooksFromRecent(
        books: Collection<BookInfo>,
        callback: DBService.BooksOperationCallback? = null
    ) {
        service.removeMultipleBooksFromRecent(books, callback, callerQueue())
    }

    /**
     * Load filtered book list (with bookmarks)
     * @param sorting book sorting attribute
     * @param filters book filters collection
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if no books are found. In this case, the `books` callback argument will be empty.
     */
    fun loadBookList(
        sorting: DBService.BooksSorting,
        filters: DBService.BookFilters,
        callback: DBService.BooksLoadingCallback
    ) {
        service.loadBookList(sorting, filters, callback, callerQueue())
    }

    /**
     * Remove book record from database
     * @param bookInfo book to be deleted
     * @param callback callback to run at the end of operation
     */
    fun removeBookInfo(bookInfo: BookInfo, callback: DBService.BooleanResultCallback? = null) {
        service.removeBookInfo(bookInfo, callback, callerQueue())
    }

    /**
     * Remove multiple book records from database
     * @param books books collection to be deleted
     * @param callback callback to run at the end of operation
     */
    fun removeMultipleBookInfo(
        books: Collection<BookInfo>,
        callback: DBService.BooksOperationCallback? = null
    ) {
        service.removeMultipleBookInfo(books, callback, callerQueue())
    }

    /**
     * Gets the specified handbook
     * @param handbookType type of the handbook
     * @param callback callback to return loaded data
     */
    fun getHandbook(
        handbookType: DBService.HandbookType,
        callback: DBService.HandbookLoadingCallback
    ) {
        service.getHandbook(handbookType, callback, callerQueue())
    }

    /**
     * Load book search history
     * @param maxCount maximum items count in result
     * @param callback callback to run at the end of the loading
     *
     * The callback will be called even if no history are found. In this case, the `history` callback argument will be null.
     */
    fun loadBookSearchHistory(maxCount: Int, callback: DBService.SearchHistoryLoadingCallback) {
        service.loadBookSearchHistory(maxCount, callback, callerQueue())
    }

    /**
     * Save new book search history item
     * @param searchItem book search history item
     * @param callback callback to run at the end of the loading
     *
     * The callback will be called on any result.
     */
    fun saveBookSearchHistoryItem(
        searchItem: DBService.SearchHistoryItem,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.saveBookSearchHistoryItem(searchItem, callback, callerQueue())
    }

    /**
     * Remove book search history item
     * @param searchItem book search history item
     * @param callback callback to run at the end of the loading
     *
     * The callback will be called on any result.
     */
    fun removeBookSearchHistoryItem(
        searchItem: DBService.SearchHistoryItem,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.removeBookSearchHistoryItem(searchItem, callback, callerQueue())
    }

    /**
     * Clear book search history
     * @param callback callback to run at the end of the loading
     *
     * The callback will be called on any result.
     */
    fun clearBookSearchHistoryItem(callback: DBService.BooleanResultCallback? = null) {
        service.clearBookSearchHistoryItem(callback, callerQueue())
    }

    /**
     * Search books by search query
     * @param searchQuery search query
     * @param sorting book sorting attribute
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if no books are found. In this case, the `books` callback argument will be empty.
     * Search is carried out only by author, title and series.
     */
    fun searchBooks(
        searchQuery: String,
        sorting: DBService.BooksSorting,
        callback: DBService.BookSearchCallback
    ) {
        service.searchBooks(searchQuery, sorting, callback, callerQueue())
    }

    /**
     * Load text search history
     * @param maxCount maximum items count in result
     * @param callback callback to run at the end of the loading
     *
     * The callback will be called even if no history are found. In this case, the `history` callback argument will be null.
     */
    fun loadTextSearchHistory(maxCount: Int, callback: DBService.SearchHistoryLoadingCallback) {
        service.loadTextSearchHistory(maxCount, callback, callerQueue())
    }

    fun loadDefinitionHistory(maxCount: Int, callback: DBService.SearchHistoryLoadingCallback) {
        service.loadDefinitionHistory(maxCount, callback, callerQueue())
    }

    /**
     * Save new text search history item
     * @param searchItem text search history item
     * @param callback callback to run at the end of the loading
     *
     * The callback will be called on any result.
     */
    fun saveTextSearchHistoryItem(
        searchItem: DBService.SearchHistoryItem,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.saveTextSearchHistoryItem(searchItem, callback, callerQueue())
    }

    fun saveDefinitionHistoryItem(
        searchItem: DBService.SearchHistoryItem,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.saveDefinitionHistoryItem(searchItem, callback, callerQueue())
    }

    /**
     * Remove text search history item
     * @param searchItem text search history item
     * @param callback callback to run at the end of the loading
     *
     * The callback will be called on any result.
     */
    fun removeTextSearchHistoryItem(
        searchItem: DBService.SearchHistoryItem,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.removeTextSearchHistoryItem(searchItem, callback, callerQueue())
    }

    /**
     * Clear text search history
     * @param callback callback to run at the end of the loading
     *
     * The callback will be called on any result.
     */
    fun clearTextSearchHistoryItem(callback: DBService.BooleanResultCallback? = null) {
        service.clearTextSearchHistoryItem(callback, callerQueue())
    }

    fun removeDefinitionHistoryItem(
        searchItem: DBService.SearchHistoryItem,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.removeDefinitionHistoryItem(searchItem, callback, callerQueue())
    }

    fun clearDefinitionHistoryItem(callback: DBService.BooleanResultCallback? = null) {
        service.clearDefinitionHistoryItem(callback, callerQueue())
    }

    /**
     * Gets the currently read book
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if no books are found. In this case, the `result` callback argument will be empty.
     */
    fun getCurrentBook(callback: DBService.StringResultCallback) {
        service.getCurrentBook(callback, callerQueue())
    }

    /**
     * Sets the currently read book
     * @param filePath full file path to book file
     * @param timestamp file open event timestamp
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if error occurred. In this case, the `result` callback argument will be false.
     */
    fun setCurrentBook(
        filePath: String,
        timestamp: Long,
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.setCurrentBook(filePath, timestamp, callback, callerQueue())
    }

    /**
     * Unset the currently read book
     * @param callback callback to run at the end of the search
     *
     * The callback will be called even if error occurred. In this case, the `result` callback argument will be false.
     */
    fun unsetCurrentBook(callback: DBService.BooleanResultCallback? = null) {
        service.unsetCurrentBook(callback, callerQueue())
    }

    /**
     * Load all books with reading information (status, rating, progress or bookmarks)
     * @param callback callback to run at the end of the loading
     */
    fun loadAllReadingInfo(callback: DBService.BooksLoadingCallback) {
        service.loadAllReadingInfo(callback, callerQueue())
    }

    /**
     * Restore reading information for multiple books
     * @param books reading info for books
     * @param callback callback to run at the end of operation
     */
    fun restoreReadingInfo(
        books: Collection<BookInfo>,
        mergeMode: Boolean = false,
        sessions: Collection<ReadingInfoBackup.ReadingHistoryEntry> = emptyList(),
        callback: DBService.BooleanResultCallback? = null
    ) {
        service.restoreReadingInfo(books, mergeMode, sessions, callback, callerQueue())
    }

    fun saveReadingSession(session: ReadingSession, callback: DBService.BooleanResultCallback? = null) {
        service.saveReadingSession(session, callback, callerQueue())
    }

    fun loadGlobalReadingHistory(callback: DBService.ReadingSessionsLoadingCallback) {
        service.loadGlobalReadingHistory(callback, callerQueue())
    }

    fun loadBookReadingHistory(bookId: Long, callback: DBService.ReadingSessionsLoadingCallback) {
        service.loadBookReadingHistory(bookId, callback, callerQueue())
    }

    fun deleteReadingSessionsByBookAndDay(bookId: Long, dayStart: Long, dayEnd: Long, callback: DBService.BooleanResultCallback? = null) {
        service.deleteReadingSessionsByBookAndDay(bookId, dayStart, dayEnd, callback, callerQueue())
    }

    fun saveAudiobooks(audiobooks: Collection<AudiobookInfo>, callback: DBService.BooleanResultCallback? = null) {
        service.saveAudiobooks(audiobooks, callback, callerQueue())
    }

    fun loadAudiobooks(callback: DBService.AudiobooksLoadingCallback) {
        service.loadAudiobooks(callback, callerQueue())
    }

    fun loadAudiobookById(audiobookId: Long, callback: DBService.AudiobookLoadingCallback) {
        service.loadAudiobookById(audiobookId, callback, callerQueue())
    }

    fun saveAudiobookProgress(progress: AudiobookProgress, callback: DBService.BooleanResultCallback? = null) {
        service.saveAudiobookProgress(progress, callback, callerQueue())
    }

    fun loadAudiobookProgress(audiobookId: Long, callback: DBService.AudiobookProgressLoadingCallback) {
        service.loadAudiobookProgress(audiobookId, callback, callerQueue())
    }

    fun saveAudiobookSeries(series: AudioSeries, callback: DBService.LongResultCallback? = null) {
        service.saveAudiobookSeries(series, callback, callerQueue())
    }

    /**
     * Give a series another name. If there already is a series of that name, both become one.
     */
    fun renameSeries(name: String, newName: String, callback: DBService.BooleanResultCallback) {
        service.renameSeries(name, newName, callback, callerQueue())
    }

    /**
     * Take all books out of a series, which is gone after that.
     */
    fun disbandSeries(name: String, callback: DBService.BooleanResultCallback) {
        service.disbandSeries(name, callback, callerQueue())
    }

    /**
     * Choose what stands for a series in the library
     * @param bookId the book whose cover is used
     * @param picture an image to use instead. If both are null, the first book is used
     * @param changed when that was decided
     */
    fun saveSeriesIcon(name: String, bookId: Long?, picture: ByteArray?, changed: Long, callback: DBService.BooleanResultCallback) {
        service.saveSeriesIcon(name, bookId, picture, changed, callback, callerQueue())
    }

    /**
     * Put books into a series, which is created if there is none of that name.
     * @param numbers the number of each book in the series, by the id of the book
     * @param canMove whether books may leave the series they are in; otherwise those stay there
     */
    fun groupIntoSeries(name: String, numbers: Map<Long, Int?>, canMove: Boolean, callback: DBService.BooleanResultCallback) {
        service.groupIntoSeries(name, numbers, canMove, callback, callerQueue())
    }

    /**
     * Put books into a series that exists already. Those that come from elsewhere have no number in it.
     */
    fun addBooksToSeries(bookIds: Collection<Long>, name: String, callback: DBService.BooleanResultCallback) {
        service.addBooksToSeries(bookIds, name, callback, callerQueue())
    }

    fun loadSeriesIcons(callback: DBService.SeriesIconsLoadingCallback) {
        service.loadSeriesIcons(callback, callerQueue())
    }

    fun loadSeriesPicture(name: String, callback: DBService.BookCoverDataResultCallback) {
        service.loadSeriesPicture(name, callback, callerQueue())
    }

}
