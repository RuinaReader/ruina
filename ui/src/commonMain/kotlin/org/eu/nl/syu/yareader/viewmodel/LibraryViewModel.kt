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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import java.net.URI
import java.util.Calendar
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.library.DeleteResult
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.isOn
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.library.SeriesSuggestion
import org.eu.nl.syu.yareader.library.detectEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.isEncrypted
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.reader.ReadingStats
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.db.BookFilter
import org.eu.nl.syu.yareader.db.BookFilterType
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BookSortType
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.awaitAddBooksToSeries
import org.eu.nl.syu.yareader.db.MissingChange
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
import org.eu.nl.syu.yareader.db.awaitRecordMissingBooks
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBooksFromRecent
import org.eu.nl.syu.yareader.db.awaitRenameSeries
import org.eu.nl.syu.yareader.db.awaitSaveSeriesIcon
import org.eu.nl.syu.yareader.db.awaitSearchBooks
import org.eu.nl.syu.yareader.db.awaitSetBookEncryption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put

class LibraryViewModel(private val app: AppServices = AppServices.current) : ViewModel() {

    data class DeleteBooksResult(
        val deletedCount: Int,
        val deleteFailed: List<BookInfo>,
        val infoDeleteFailed: List<BookInfo>
    )

    private val dbServiceAccessor = app.connectToLibrary()

    private val _recentBooks = MutableStateFlow<List<BookInfo>>(emptyList())
    val recentBooks: StateFlow<List<BookInfo>> = _recentBooks.asStateFlow()

    private val _currentBook = MutableStateFlow<BookInfo?>(null)
    val currentBook: StateFlow<BookInfo?> = _currentBook.asStateFlow()

    /**
     * The reading time of the current week.
     *
     * @property days milliseconds for each day, from the first day of the week.
     * @property today the index of today in [days].
     * @property yearToLookBackOn is offered around the turn of the year.
     */
    data class ReadingWeek(val firstDay: Long, val days: List<Long>, val today: Int, val yearToLookBackOn: Int?)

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

    private val _sorting = MutableStateFlow(BooksSorting())
    val sorting: StateFlow<BooksSorting> = _sorting.asStateFlow()

    private val _filters = MutableStateFlow(BookFilters())
    val filters: StateFlow<BookFilters> = _filters.asStateFlow()

    private val _missingBook = MutableStateFlow<BookInfo?>(null)
    val missingBook: StateFlow<BookInfo?> = _missingBook.asStateFlow()

    private val _moveFailures = MutableStateFlow<List<BookInfo>>(emptyList())
    val moveFailures: StateFlow<List<BookInfo>> = _moveFailures.asStateFlow()

    private val libraryRefreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val refreshing = Mutex()
    private var encryptionCheck: Job? = null
    private val encryptionTried = HashSet<Long>()

    init {
        loadPersistedSearchQuery()
        viewModelScope.launch {
            libraryRefreshRequests.collectLatest {
                refreshLibraryData()
            }
        }
        viewModelScope.launch {
            app.libraryImports.collect {
                requestLibraryRefresh()
            }
        }
        viewModelScope.launch {
            DeviceSync.current.libraryChanges.collect {
                requestLibraryRefresh()
            }
        }
        loadPersistedSorting()
        loadPersistedFilters()
    }

    private fun loadPersistedSorting() {
        val sortType = app.settings.getString(SettingsPrefs.PREF_KEY_LIBRARY_SORT_TYPE)
            ?.let { name -> BookSortType.entries.find { it.name == name } } ?: return
        _sorting.value = BooksSorting(sortType, app.settings.isOn(SettingsPrefs.PREF_KEY_LIBRARY_SORT_DESC))
    }

    private fun persistSorting(sorting: BooksSorting) = app.settings.changeSoon(
        SettingsPrefs.PREF_KEY_LIBRARY_SORT_TYPE to sorting.sortType.name,
        SettingsPrefs.PREF_KEY_LIBRARY_SORT_DESC to if (sorting.sortDesc) "1" else "0"
    )

    private fun loadPersistedFilters() {
        if (!app.settings.isOn(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER)) return
        app.settings.getString(SettingsPrefs.PREF_KEY_LIBRARY_FILTERS)?.let(::decodeFilters)?.let { _filters.value = it }
    }

    private fun persistFilters(filters: BookFilters) = app.settings.changeSoon(
        SettingsPrefs.PREF_KEY_LIBRARY_FILTERS to encodeFilters(filters).takeIf { app.settings.isOn(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER) }
    )

    private fun loadPersistedSearchQuery() {
        if (!app.settings.isOn(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY)) return
        _searchQuery.value = app.settings.getString(SettingsPrefs.PREF_KEY_LIBRARY_SEARCH_QUERY).orEmpty()
    }

    private fun persistSearchQuery(query: String) = app.settings.changeSoon(
        SettingsPrefs.PREF_KEY_LIBRARY_SEARCH_QUERY to query.takeIf { app.settings.isOn(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY) }
    )

    private fun encodeFilters(filters: BookFilters): String = buildJsonArray {
        for (filter in filters) addJsonObject {
            put("field", filter.filterField.name)
            put("value", filter.filterValue)
        }
    }.toString()

    private fun decodeFilters(raw: String): BookFilters? = try {
        val filters = BookFilters()
        for (item in Json.parseToJsonElement(raw).jsonArray) {
            fun text(name: String) = ((item as? JsonObject)?.get(name) as? JsonPrimitive)?.content.orEmpty()
            val field = BookFilterType.entries.find { it.name == text("field") } ?: continue
            filters.add(BookFilter(field, text("value")))
        }
        filters
    } catch (_: IllegalArgumentException) {
        null // Not JSON, or something else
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

    /**
     * It is remembered by its path. If no book has that path any more, the one read last is the best guess. That one is
     * also shown if it was read on another device since then, unless the user only wants those of this one.
     */
    private suspend fun findCurrentBook(): BookInfo? {
        val path = dbServiceAccessor.awaitCurrentBook().trim()
        val last = dbServiceAccessor.awaitRecentBooks(1).firstOrNull()?.takeUnless { it.isGhostBook || it.isEncrypted }
        val current = if (path.isEmpty()) null else dbServiceAccessor.awaitFindBooksByPathName(resolveLookupPath(path)).firstOrNull()
        val isOnlyHere = app.settings.getString(PropNames.App.HOME_LAST_READ) == PropNames.LastRead.HERE
        if (current == null || last == null || isOnlyHere) return current ?: last?.takeIf { path.isNotEmpty() || it.lastPosition != null }
        return if (last.fileInfo.lastAccessTime > current.fileInfo.lastAccessTime) last else current
    }

    fun loadCurrentBook() {
        viewModelScope.launch(Dispatchers.Default) {
            _currentBook.value = findCurrentBook()
        }
    }

    /** What was asked for later may be there earlier. It must not be replaced: what is shown is also what gets deleted. */
    private fun isStillAsked(query: String, sort: BooksSorting, filter: BookFilters) =
        query == _searchQuery.value && sort == _sorting.value && filter == _filters.value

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
                if (isStillAsked(query, sort, filter)) _catalogBooks.value = books
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun loadBookmarkBooks() {
        viewModelScope.launch(Dispatchers.Default) {
            val books = dbServiceAccessor.awaitBookList(BooksSorting(), BookFilters())
            _bookmarkBooks.value = books.filter { it.bookmarkCount > 0 }
        }
    }

    fun loadBookmarkEntries() {
        viewModelScope.launch(Dispatchers.Default) {
            val books = dbServiceAccessor.awaitBookList(BooksSorting(), BookFilters())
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
        if (_sorting.value.sortType == BookSortType.SortByLastReadTime) {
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
                    dbServiceAccessor.awaitBookList(BooksSorting(), BookFilters())
                val seriesIcons = dbServiceAccessor.awaitLoadSeriesIcons()?.filterValues { !it.isDefault } ?: _seriesIcons.value
                val homeCurrentBook = findCurrentBook()
                val readingWeek = buildReadingWeek(dbServiceAccessor.awaitGlobalReadingHistory())

                _recentBooks.value = recentBooks
                _seriesIcons.value = seriesIcons
                if (isStillAsked(query, sort, filter)) _catalogBooks.value = catalogBooks
                _allBooks.value = allBooks
                // The books don't have to wait for this
                _seriesSuggestions.value = app.seriesSuggestions.find(allBooks.filterNot { it.isOnlyListed })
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
            // (The import that has listed a file looks into it anyway)
            book.encryption == null && !book.isFileMissing && !book.isOnlyListed && id != null && id !in encryptionTried
        }
        if (unchecked.isEmpty()) return
        encryptionCheck = viewModelScope.launch(Dispatchers.IO) {
            var isAnyEncrypted = false
            for (book in unchecked) {
                ensureActive()
                val id = book.id ?: continue
                encryptionTried.add(id)
                val encryption = book.detectEncryption(app.storage) ?: continue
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
        return ReadingWeek(firstDay, days, today, ReadingStats.yearToLookBackOn(System.currentTimeMillis(), sessions, firstDay = 20))
    }

    private fun resolveLookupPath(rawPath: String): String =
        if (rawPath.startsWith("file:")) runCatching { URI(rawPath).path }.getOrNull() ?: rawPath.removePrefix("file://") else rawPath

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        persistSearchQuery(query)
        loadCatalogBooks()
    }

    fun updateSorting(sorting: BooksSorting) {
        _sorting.value = sorting
        persistSorting(sorting)
        loadCatalogBooks()
    }

    fun updateFilters(filters: BookFilters) {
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

    fun treatAsMissing(book: BookInfo) {
        val change = MissingChange(book.id ?: return, book.fileInfo.pathNameWA ?: return, isMissing = true)
        viewModelScope.launch {
            dbServiceAccessor.awaitRecordMissingBooks(listOf(change))
            requestLibraryRefresh()
        }
    }

    fun saveEditedBook(book: BookInfo) = dbServiceAccessor.withLibrary { library ->
        library.saveBookInfo(book) { isSaved -> if (isSaved) requestLibraryRefresh() }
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
            for (book in books) {
                when (book.fileInfo.address?.let { app.storage.delete(it, book.title) }) {
                    // A linked file stays, only the library forgets it
                    DeleteResult.DONE, DeleteResult.LEFT_ALONE, null -> deletedBooks.add(book)
                    DeleteResult.FAILED -> moveFailed.add(book)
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
                val result = DeviceSync.current.holdingAll { dbServiceAccessor.awaitRemoveMultipleBookInfo(deletedBooks) }
                val removedBooks = deletedBooks.filter { result[it] == true }
                if (removedBooks.isNotEmpty()) forgetBooks(removedBooks, isEverywhere)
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
            app.seriesSuggestions.decline(suggestion)
            // A refresh that has begun before may bring it back
            refreshing.withLock { _seriesSuggestions.value = app.seriesSuggestions.find(_allBooks.value) }
        }
    }

    private fun changeSeries(onComplete: (Boolean) -> Unit, change: suspend () -> Boolean) {
        viewModelScope.launch {
            val isDone = DeviceSync.current.holdingAll { change().also { _seriesChanges.tryEmit(Unit) } }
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
        app.forget(books)
        app.seriesSuggestions.forget(books)
        DeviceSync.current.onBooksRemoved(books, isEverywhere)
        books.forEach { BookOverviewCache.forget(dbServiceAccessor, it) }
    }

    fun removeBooksFromAppOnly(books: Collection<BookInfo>) {
        viewModelScope.launch {
            DeviceSync.current.holdingAll { dbServiceAccessor.awaitRemoveMultipleBookInfo(books) }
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
        dbServiceAccessor.close()
    }

    companion object {
        private val _seriesChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        /** Emits when the user has changed series, in whichever window of the app. */
        val seriesChanges: SharedFlow<Unit> = _seriesChanges.asSharedFlow()
    }
}
