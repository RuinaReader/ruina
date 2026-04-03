package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.Bookmark
import org.eu.nl.syu.yareader.SettingsPrefs
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitLoadMissingBooks
import org.eu.nl.syu.yareader.db.awaitPortBookInfo
import org.eu.nl.syu.yareader.db.awaitRecentBooks
import org.eu.nl.syu.yareader.db.awaitRefreshBookFileAvailability
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBooksFromRecent
import org.eu.nl.syu.yareader.db.awaitSearchBooks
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

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _catalogBooks = MutableStateFlow<List<BookInfo>>(emptyList())
    val catalogBooks: StateFlow<List<BookInfo>> = _catalogBooks.asStateFlow()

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

    private val libraryRefreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        dbServiceAccessor.bind()
        viewModelScope.launch {
            libraryRefreshRequests.collectLatest {
                refreshLibraryData()
            }
        }
        loadPersistedSorting()
        loadPersistedFilters()
        viewModelScope.launch {
            refreshLibraryData()
        }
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
        if (prefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_FILTER, "0") != "1") return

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
        _isLoading.value = true
        viewModelScope.launch {
            try {
                _recentBooks.value = dbServiceAccessor.awaitRecentBooks(100)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun loadCatalogBooks() {
        val query = _searchQuery.value
        val sort = _sorting.value
        val filter = _filters.value

        _isLoading.value = true
        viewModelScope.launch {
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
        viewModelScope.launch {
            val books = dbServiceAccessor.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
            _bookmarkBooks.value = books.filter { it.bookmarkCount > 0 }
        }
    }

    fun loadBookmarkEntries() {
        viewModelScope.launch {
            val books = dbServiceAccessor.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
            _bookmarkEntries.value = buildBookmarkEntries(books)
        }
    }

    fun requestLibraryRefresh() {
        libraryRefreshRequests.tryEmit(Unit)
    }

    fun refreshLibraryMissingState() {
        viewModelScope.launch {
            dbServiceAccessor.awaitRefreshBookFileAvailability()
            refreshLibraryData()
        }
    }

    private suspend fun refreshLibraryData() {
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
            val allBooks = dbServiceAccessor.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())

            _recentBooks.value = recentBooks
            _catalogBooks.value = catalogBooks
            _bookmarkBooks.value = allBooks.filter { it.bookmarkCount > 0 }
            _bookmarkEntries.value = buildBookmarkEntries(allBooks)
        } finally {
            _isLoading.value = false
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

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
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

    fun syncMissingBooks(onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val books = dbServiceAccessor.awaitLoadMissingBooks()
            _catalogBooks.value = _catalogBooks.value.map { current ->
                val missing = books.firstOrNull { it.id == current.id }
                if (missing != null) BookInfo(missing) else current
            }
            onComplete(books.size)
        }
    }

    fun showMissingBook(book: BookInfo) {
        _missingBook.value = BookInfo(book)
    }

    fun dismissMissingBook() {
        _missingBook.value = null
    }

    fun portMissingBookData(source: BookInfo, target: BookInfo, onComplete: (Boolean) -> Unit = {}) {
        val sourceId = source.id ?: return onComplete(false)
        val targetId = target.id ?: return onComplete(false)
        viewModelScope.launch {
            val result = dbServiceAccessor.awaitPortBookInfo(sourceId, targetId)
            if (result) {
                requestLibraryRefresh()
            }
            onComplete(result)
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
        viewModelScope.launch {
            val result = dbServiceAccessor.awaitRemoveMultipleBooksFromRecent(books)
            val success = result.values.all { it }
            requestLibraryRefresh()
            onComplete(success)
        }
    }

    fun deleteBooks(
        books: Collection<BookInfo>,
        saveBookInfo: Boolean,
        onComplete: (DeleteBooksResult) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val deletedBooks = ArrayList<BookInfo>()
            val deleteFailed = ArrayList<BookInfo>()
            val appContext = getApplication<Application>().applicationContext
            for (book in books) {
                val deleted = if (book.isBookFileExists(appContext)) book.deleteBookFile(appContext) else true
                if (deleted) {
                    deletedBooks.add(book)
                } else {
                    deleteFailed.add(book)
                }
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
                val result = dbServiceAccessor.awaitRemoveMultipleBookInfo(deletedBooks)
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

    override fun onCleared() {
        super.onCleared()
        dbServiceAccessor.unbind()
    }
}
