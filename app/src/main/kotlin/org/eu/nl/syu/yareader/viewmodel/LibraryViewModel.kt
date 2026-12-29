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

package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.edit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookSnapshot
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.library.LibraryProcessingService
import org.eu.nl.syu.yareader.library.SeriesSuggestion
import org.eu.nl.syu.yareader.library.SeriesSuggestions
import org.eu.nl.syu.yareader.library.detectEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.models.isEncrypted
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitAddBooksToSeries
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitDisbandSeries
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitFindBooksByPathName
import org.eu.nl.syu.yareader.db.awaitGlobalReadingHistory
import org.eu.nl.syu.yareader.db.awaitGroupIntoSeries
import org.eu.nl.syu.yareader.db.awaitLoadSeriesIcons
import org.eu.nl.syu.yareader.db.awaitPortBookInfo
import org.eu.nl.syu.yareader.db.awaitRecentBooks
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBooksFromRecent
import org.eu.nl.syu.yareader.db.awaitRenameSeries
import org.eu.nl.syu.yareader.db.awaitSaveSeriesIcon
import org.eu.nl.syu.yareader.db.awaitSearchBooks
import org.eu.nl.syu.yareader.db.awaitSetBookEncryption
import org.json.JSONArray
import org.json.JSONObject

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private fun SharedPreferences.getBooleanCompat(key: String, defaultValue: Boolean): Boolean {
        return when (val value = all[key]) {
            is Boolean -> value
            is String -> value == "1" || value.equals("true", ignoreCase = true)
            is Number -> value.toInt() != 0
            else -> defaultValue
        }
    }

    data class DeleteBooksResult(
        val deletedCount: Int,
        val deleteFailed: List<BookInfo>,
        val infoDeleteFailed: List<BookInfo>
    )

    private val dbServiceAccessor = DBServiceAccessor(application)

    private val _recentBooks = MutableStateFlow<List<BookInfo>>(emptyList())
    val recentBooks: StateFlow<List<BookInfo>> = _recentBooks.asStateFlow()

    private val _currentBook = MutableStateFlow<BookInfo?>(null)
    val currentBook: StateFlow<BookInfo?> = _currentBook.asStateFlow()

    /**
     * The reading time of the current week.
     *
     * @property days milliseconds for each day, from the first day of the week.
     * @property today the index of today in [days].
     */
    data class ReadingWeek(val firstDay: Long, val days: List<Long>, val today: Int)

    private val _readingWeek = MutableStateFlow<ReadingWeek?>(null)
    val readingWeek: StateFlow<ReadingWeek?> = _readingWeek.asStateFlow()

    private val _homeLoading = MutableStateFlow(false)
    val homeLoading: StateFlow<Boolean> = _homeLoading.asStateFlow()

    // The library is loaded when the activity resumes: until then it is not known to be empty
    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _catalogBooks = MutableStateFlow<List<BookInfo>>(emptyList())
    val catalogBooks: StateFlow<List<BookInfo>> = _catalogBooks.asStateFlow()

    private val _allBooks = MutableStateFlow<List<BookInfo>>(emptyList())
    val allBooks: StateFlow<List<BookInfo>> = _allBooks.asStateFlow()

    private val _seriesIcons = MutableStateFlow<Map<String, SeriesIcon>>(emptyMap())

    /** What was chosen to stand for a series, by its name. The others are shown with their first book. */
    val seriesIcons: StateFlow<Map<String, SeriesIcon>> = _seriesIcons.asStateFlow()

    private val _seriesSuggestions = MutableStateFlow<List<SeriesSuggestion>>(emptyList())

    /** Books that look like a series, about which the user has not decided yet. */
    val seriesSuggestions: StateFlow<List<SeriesSuggestion>> = _seriesSuggestions.asStateFlow()

    private val _allAuthors = MutableStateFlow<Set<String>>(emptySet())
    val allAuthors: StateFlow<Set<String>> = _allAuthors.asStateFlow()

    private val _bookmarkBooks = MutableStateFlow<List<BookInfo>>(emptyList())
    val bookmarkBooks: StateFlow<List<BookInfo>> = _bookmarkBooks.asStateFlow()

    data class BookmarkEntry(
        val bookInfo: BookInfo,
        val bookmark: Bookmark
    )

    private val _bookmarkEntries = MutableStateFlow<List<BookmarkEntry>>(emptyList())
    val bookmarkEntries: StateFlow<List<BookmarkEntry>> = _bookmarkEntries.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sorting = MutableStateFlow(DBService.BooksSorting())
    val sorting: StateFlow<DBService.BooksSorting> = _sorting.asStateFlow()

    private val _filters = MutableStateFlow(DBService.BookFilters())
    val filters: StateFlow<DBService.BookFilters> = _filters.asStateFlow()

    private val _missingBook = MutableStateFlow<BookInfo?>(null)
    val missingBook: StateFlow<BookInfo?> = _missingBook.asStateFlow()

    private val _moveFailures = MutableStateFlow<List<BookInfo>>(emptyList())
    val moveFailures: StateFlow<List<BookInfo>> = _moveFailures.asStateFlow()

    private val libraryRefreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val refreshing = Mutex()
    private var encryptionCheck: Job? = null
    private val encryptionTried = HashSet<Long>()

    init {
        dbServiceAccessor.bind()
        loadPersistedSearchQuery()
        viewModelScope.launch {
            libraryRefreshRequests.collectLatest {
                refreshLibraryData()
            }
        }
        viewModelScope.launch {
            LibraryProcessingService.libraryChanges.collect {
                requestLibraryRefresh()
            }
        }
        viewModelScope.launch {
            DeviceSync.libraryChanges.collect {
                requestLibraryRefresh()
            }
        }
        loadPersistedSorting()
        loadPersistedFilters()
    }

    private fun loadPersistedSorting() {
        val prefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        val sortTypeName = prefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_SORT_TYPE, null) ?: return
        val sortType = runCatching { DBService.BookSortType.valueOf(sortTypeName) }.getOrNull() ?: return
        val sortDesc = prefs.getBooleanCompat(SettingsPrefs.PREF_KEY_LIBRARY_SORT_DESC, false)
        _sorting.value = DBService.BooksSorting(sortType, sortDesc)
    }

    private fun persistSorting(sorting: DBService.BooksSorting) {
        val prefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs.edit()
            .putString(SettingsPrefs.PREF_KEY_LIBRARY_SORT_TYPE, sorting.sortType.name)
            .putString(SettingsPrefs.PREF_KEY_LIBRARY_SORT_DESC, if (sorting.sortDesc) "1" else "0")
            .apply()
    }

    private fun loadPersistedFilters() {
        val prefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (prefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, "0") != "1") {
            _filters.value = DBService.BookFilters()
            return
        }

        val rawFilters = prefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_FILTERS, null) ?: return
        val parsedFilters = decodeFilters(rawFilters)
        if (parsedFilters != null) {
            _filters.value = parsedFilters
        }
    }

    private fun persistFilters(filters: DBService.BookFilters) {
        val prefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (prefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, "0") == "1") {
            prefs.edit()
                .putString(SettingsPrefs.PREF_KEY_LIBRARY_FILTERS, encodeFilters(filters))
                .apply()
        } else {
            prefs.edit()
                .remove(SettingsPrefs.PREF_KEY_LIBRARY_FILTERS)
                .apply()
        }
    }

    private fun loadPersistedSearchQuery() {
        val prefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (prefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY, "0") == "1") {
            _searchQuery.value = prefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_SEARCH_QUERY, "").orEmpty()
        } else {
            _searchQuery.value = ""
        }
    }

    private fun persistSearchQuery(query: String) {
        val prefs = getApplication<Application>().getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (prefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY, "0") == "1") {
            prefs.edit()
                .putString(SettingsPrefs.PREF_KEY_LIBRARY_SEARCH_QUERY, query)
                .apply()
        } else {
            prefs.edit()
                .remove(SettingsPrefs.PREF_KEY_LIBRARY_SEARCH_QUERY)
                .apply()
        }
    }

    private fun encodeFilters(filters: DBService.BookFilters): String {
        val array = JSONArray()
        for (filter in filters) {
            array.put(JSONObject().apply {
                put("field", filter.filterField.name)
                put("value", filter.filterValue)
            })
        }
        return array.toString()
    }

    private fun decodeFilters(raw: String): DBService.BookFilters? {
        return try {
            val array = JSONArray(raw)
            val filters = DBService.BookFilters(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val fieldName = item.optString("field", "")
                val value = item.optString("value", "")
                val field = runCatching { DBService.BookFilterType.valueOf(fieldName) }.getOrNull() ?: continue
                filters.add(DBService.BookFilter(field, value))
            }
            filters
        } catch (_: Exception) {
            null
        }
    }

    fun loadRecentBooks() {
        viewModelScope.launch(Dispatchers.Default) {
            _isLoading.value = true
            try {
                _recentBooks.value = dbServiceAccessor.awaitRecentBooks(100)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun loadHomeDashboard() {
        viewModelScope.launch(Dispatchers.Default) {
            _homeLoading.value = true
            try {
                _currentBook.value = findCurrentBook()
                _readingWeek.value = buildReadingWeek(dbServiceAccessor.awaitGlobalReadingHistory())
            } finally {
                _homeLoading.value = false
            }
        }
    }

    /** It is remembered by its path. If no book has that path any more, the one read last is the best guess. */
    private suspend fun findCurrentBook(): BookInfo? {
        val path = dbServiceAccessor.awaitCurrentBook().trim().ifEmpty { return null }
        return dbServiceAccessor.awaitFindBooksByPathName(resolveLookupPath(path)).firstOrNull()
            ?: dbServiceAccessor.awaitRecentBooks(1).firstOrNull()
    }

    fun loadCurrentBook() {
        viewModelScope.launch(Dispatchers.Default) {
            _currentBook.value = findCurrentBook()
        }
    }

    fun loadCatalogBooks() {
        val query = _searchQuery.value
        val sort = _sorting.value
        val filter = _filters.value

        viewModelScope.launch(Dispatchers.Default) {
            _isLoading.value = true
            try {
                val books = if (query.isNotEmpty()) {
                    dbServiceAccessor.awaitSearchBooks(query, sort)
                } else {
                    dbServiceAccessor.awaitBookList(sort, filter)
                }
                _catalogBooks.value = books
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun loadBookmarkBooks() {
        viewModelScope.launch(Dispatchers.Default) {
            val books = dbServiceAccessor.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
            _bookmarkBooks.value = books.filter { it.bookmarkCount > 0 }
        }
    }

    fun loadBookmarkEntries() {
        viewModelScope.launch(Dispatchers.Default) {
            val books = dbServiceAccessor.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
            _bookmarkEntries.value = buildBookmarkEntries(books)
        }
    }

    fun requestLibraryRefresh() {
        libraryRefreshRequests.tryEmit(Unit)
    }

    fun refreshLibrary() {
        requestLibraryRefresh()
    }

    fun reloadBook(bookId: Long, onResult: (BookInfo?) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.Default) {
            val book = dbServiceAccessor.awaitFindBooks(BookInfo().apply { id = bookId }).firstOrNull()
            onResult(book)
        }
    }

    /** Shows how far the last books have been read now, without loading the whole library again. */
    fun refreshAfterReading() {
        if (_sorting.value.sortType == DBService.BookSortType.SortByLastReadTime) {
            // The order changes too
            requestLibraryRefresh()
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            // Not at the same time as a full refresh: the later one would bring back what is outdated
            refreshing.withLock {
                val recentBooks = dbServiceAccessor.awaitRecentBooks(100)
                val positions = recentBooks.associate { it.id to it.lastPosition }
                fun List<BookInfo>.updated() = map { book ->
                    val position = positions[book.id]
                    val shown = book.lastPosition
                    if (position == null || (position.startPos == shown?.startPos && position.percent == shown?.percent)) {
                        book
                    } else {
                        BookInfo(book).apply { setLastPosition(Bookmark(position)) }
                    }
                }
                _recentBooks.value = recentBooks
                _catalogBooks.update { it.updated() }
                _allBooks.update { it.updated() }
            }
            loadHomeDashboard()
        }
    }

    private suspend fun refreshLibraryData() {
        withContext(Dispatchers.Default) {
            refreshing.withLock {
            _isLoading.value = true
            try {
                val query = _searchQuery.value
                val sort = _sorting.value
                val filter = _filters.value
                val recentBooks = dbServiceAccessor.awaitRecentBooks(100)
                val catalogBooks = if (query.isNotEmpty()) {
                    dbServiceAccessor.awaitSearchBooks(query, sort)
                } else {
                    dbServiceAccessor.awaitBookList(sort, filter)
                }
                // Loading a large library takes time: do not do it twice for the same books
                val allBooks = if (query.isEmpty() && filter.isEmpty())
                    catalogBooks
                else
                    dbServiceAccessor.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
                val seriesIcons = dbServiceAccessor.awaitLoadSeriesIcons()?.filterValues { !it.isDefault } ?: _seriesIcons.value
                val homeCurrentBook = findCurrentBook()
                val readingWeek = buildReadingWeek(dbServiceAccessor.awaitGlobalReadingHistory())

                _recentBooks.value = recentBooks
                _seriesIcons.value = seriesIcons
                _catalogBooks.value = catalogBooks
                _allBooks.value = allBooks
                // The books don't have to wait for this
                _seriesSuggestions.value = SeriesSuggestions.find(getApplication(), allBooks)
                _allAuthors.value = allBooks.asSequence()
                    .flatMap { it.authors.orEmpty().asSequence() }
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toSortedSet()
                _bookmarkBooks.value = allBooks.filter { it.bookmarkCount > 0 }
                _bookmarkEntries.value = buildBookmarkEntries(allBooks)
                _currentBook.value = homeCurrentBook
                _readingWeek.value = readingWeek
                checkEncryption(allBooks)
            } finally {
                _isLoading.value = false
            }
            }
        }
    }

    /** Looks into the files that were added before the library knew about encryption, each of them only once. */
    private fun checkEncryption(books: Collection<BookInfo>) {
        if (encryptionCheck?.isActive == true) return
        val unchecked = books.filter { book ->
            val id = book.id
            book.encryption == null && !book.isFileMissing && id != null && id !in encryptionTried
        }
        if (unchecked.isEmpty()) return
        encryptionCheck = viewModelScope.launch(Dispatchers.IO) {
            var isAnyEncrypted = false
            for (book in unchecked) {
                ensureActive()
                val id = book.id ?: continue
                encryptionTried.add(id)
                val encryption = book.detectEncryption(getApplication()) ?: continue
                dbServiceAccessor.awaitSetBookEncryption(id, encryption)
                if (encryption.isEncrypted) isAnyEncrypted = true
            }
            if (isAnyEncrypted) requestLibraryRefresh()
        }
    }

    private fun handleCatalogBooksResult(books: Collection<BookInfo>?) {
        _catalogBooks.value = books?.toList() ?: emptyList()
        _isLoading.value = false
    }

    private fun buildBookmarkEntries(books: Collection<BookInfo>): List<BookmarkEntry> {
        val entries = ArrayList<BookmarkEntry>()
        books.forEach { book ->
            book.allBookmarks.forEach { bookmark ->
                if (bookmark.type != Bookmark.TYPE_LAST_POSITION) {
                    entries.add(BookmarkEntry(BookInfo(book), Bookmark(bookmark)))
                }
            }
        }
        return entries
    }

    private fun buildReadingWeek(sessions: List<ReadingSession>): ReadingWeek {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val today = Math.floorMod(calendar.get(Calendar.DAY_OF_WEEK) - calendar.firstDayOfWeek, 7)
        calendar.add(Calendar.DAY_OF_YEAR, -today)
        val firstDay = calendar.timeInMillis
        val recent = sessions.filter { it.startTime + it.duration > firstDay }
        // Day by day, because a day is not always 24 hours long
        val days = List(7) {
            val from = calendar.timeInMillis
            calendar.add(Calendar.DAY_OF_YEAR, 1)
            val to = calendar.timeInMillis
            // Somebody who reads past midnight reads on two days
            recent.sumOf { (minOf(it.startTime + it.duration, to) - maxOf(it.startTime, from)).coerceAtLeast(0L) }
        }
        return ReadingWeek(firstDay, days, today)
    }

    private fun resolveLookupPath(rawPath: String): String {
        return runCatching {
            val uri = Uri.parse(rawPath)
            if (uri.scheme == "file") uri.path ?: rawPath else rawPath
        }.getOrDefault(rawPath)
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        persistSearchQuery(query)
        loadCatalogBooks()
    }

    fun updateSorting(sorting: DBService.BooksSorting) {
        _sorting.value = sorting
        persistSorting(sorting)
        loadCatalogBooks()
    }

    fun updateFilters(filters: DBService.BookFilters) {
        _filters.value = filters
        persistFilters(filters)
        loadCatalogBooks()
    }

    fun showMissingBook(book: BookInfo) {
        _missingBook.value = BookInfo(book).apply { isFileMissing = true }
    }

    fun dismissMissingBook() {
        _missingBook.value = null
    }

    fun portMissingBookData(source: BookInfo, target: BookInfo, onComplete: (Boolean) -> Unit = {}) {
        val sourceId = source.id ?: return onComplete(false)
        val targetId = target.id ?: return onComplete(false)
        viewModelScope.launch(Dispatchers.Default) {
            val result = dbServiceAccessor.awaitPortBookInfo(sourceId, targetId)
            if (result) {
                requestLibraryRefresh()
            }
            withContext(Dispatchers.Main) { onComplete(result) }
        }
    }

    fun removeBooksFromRecent(
        books: Collection<BookInfo>,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (books.isEmpty()) {
            onComplete(true)
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val result = dbServiceAccessor.awaitRemoveMultipleBooksFromRecent(books)
            val success = result.values.all { it }
            requestLibraryRefresh()
            onComplete(success)
        }
    }

    fun deleteBooks(
        books: Collection<BookInfo>,
        saveBookInfo: Boolean,
        isEverywhere: Boolean = false,
        onComplete: (DeleteBooksResult) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val deletedBooks = ArrayList<BookInfo>()
            val moveFailed = ArrayList<BookInfo>()
            val deleteFailed = ArrayList<BookInfo>()
            val appContext = getApplication<Application>().applicationContext
            for (book in books) {
                val result = book.deleteBookFile(appContext)
                when (result) {
                    FileInfo.DeleteResult.SUCCESS, FileInfo.DeleteResult.NOT_SYNC_FILE_SKIPPED -> {
                        deletedBooks.add(book)
                    }
                    FileInfo.DeleteResult.MOVE_FAILED -> {
                        moveFailed.add(book)
                    }
                }
            }

            if (moveFailed.isNotEmpty()) {
                _moveFailures.value = moveFailed
            }

            if (saveBookInfo || deletedBooks.isEmpty()) {
                viewModelScope.launch {
                    requestLibraryRefresh()
                    onComplete(
                        DeleteBooksResult(
                            deletedCount = deletedBooks.size,
                            deleteFailed = deleteFailed,
                            infoDeleteFailed = emptyList()
                        )
                    )
                }
                return@launch
            }

            viewModelScope.launch {
                // Whoever still has one of them to save, the reader or an exchange with other devices, would bring it back
                val result = DeviceSync.holdingAll(getApplication()) { dbServiceAccessor.awaitRemoveMultipleBookInfo(deletedBooks) }
                forgetBooks(deletedBooks, isEverywhere)
                val infoDeleteFailed = ArrayList<BookInfo>()
                result.forEach { (book, removed) ->
                    if (!removed) {
                        infoDeleteFailed.add(book)
                    }
                }
                requestLibraryRefresh()
                onComplete(
                    DeleteBooksResult(
                        deletedCount = deletedBooks.size,
                        deleteFailed = deleteFailed,
                        infoDeleteFailed = infoDeleteFailed
                    )
                )
            }
        }
    }

    /** If there already is a series called [newName], the books are added to it. */
    fun renameSeries(name: String, newName: String, onComplete: (Boolean) -> Unit) =
        changeSeries(onComplete) { dbServiceAccessor.awaitRenameSeries(name, newName) }

    /** The books stay in the library, but they don't belong to a series any more. */
    fun disbandSeries(name: String, onComplete: (Boolean) -> Unit) =
        changeSeries(onComplete) { dbServiceAccessor.awaitDisbandSeries(name) }

    /** The [books] leave the series they are in now. */
    fun addToSeries(books: Collection<BookInfo>, name: String, onComplete: (Boolean) -> Unit) =
        changeSeries(onComplete) { dbServiceAccessor.awaitAddBooksToSeries(books.mapNotNull { it.id }, name) }

    /** @param numbers the number of each book, by its id. The books leave the series they are in now. */
    fun createSeries(name: String, numbers: Map<Long, Int?>, onComplete: (Boolean) -> Unit) =
        changeSeries(onComplete) { dbServiceAccessor.awaitGroupIntoSeries(name, numbers, canMove = true) }

    fun acceptSeries(suggestion: SeriesSuggestion, onComplete: (Boolean) -> Unit) = changeSeries(onComplete) {
        val numbers = suggestion.books.mapNotNull { (book, number) -> book.id?.let { it to number } }.toMap()
        dbServiceAccessor.awaitGroupIntoSeries(suggestion.name, numbers, canMove = false)
    }

    /** It is not suggested again. */
    fun declineSeries(suggestion: SeriesSuggestion) {
        _seriesSuggestions.update { it - suggestion }
        viewModelScope.launch(Dispatchers.IO) {
            SeriesSuggestions.decline(getApplication(), suggestion)
            // A refresh that has begun before may bring it back
            refreshing.withLock { _seriesSuggestions.value = SeriesSuggestions.find(getApplication(), _allBooks.value) }
        }
    }

    private fun changeSeries(onComplete: (Boolean) -> Unit, change: suspend () -> Boolean) {
        viewModelScope.launch {
            val isDone = DeviceSync.holdingAll(getApplication()) { change().also { _seriesChanges.tryEmit(Unit) } }
            // Whoever asks for the books of the series next must not get the old ones
            refreshLibraryData()
            onComplete(isDone)
        }
    }

    /** @param bookId the book whose cover is used, or else the [picture]; the first book if both are null. */
    fun setSeriesIcon(name: String, bookId: Long?, picture: ByteArray?, onComplete: (Boolean) -> Unit) =
        changeSeries(onComplete) { dbServiceAccessor.awaitSaveSeriesIcon(name, bookId, picture, System.currentTimeMillis()) }

    /** What is kept about books apart from their records. */
    private suspend fun forgetBooks(books: Collection<BookInfo>, isEverywhere: Boolean = false) = withContext(Dispatchers.IO) {
        LastBookSnapshot.forget(getApplication(), books)
        SeriesSuggestions.forget(getApplication(), books)
        DeviceSync.onBooksRemoved(getApplication(), books, isEverywhere)
        books.forEach { BookOverviewCache.forget(dbServiceAccessor, it) }
    }

    fun removeBooksFromAppOnly(books: Collection<BookInfo>) {
        viewModelScope.launch(Dispatchers.Default) {
            dbServiceAccessor.awaitRemoveMultipleBookInfo(books)
            forgetBooks(books)
            _moveFailures.value = _moveFailures.value.filter { it !in books }
            requestLibraryRefresh()
        }
    }

    fun dismissMoveFailures() {
        _moveFailures.value = emptyList()
    }

    override fun onCleared() {
        super.onCleared()
        dbServiceAccessor.unbind()
    }

    companion object {
        private val _seriesChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        /** Emits when the user has changed series, in whichever window of the app. */
        val seriesChanges: SharedFlow<Unit> = _seriesChanges.asSharedFlow()
    }
}
