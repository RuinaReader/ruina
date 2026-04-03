package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.Bookmark
import org.eu.nl.syu.yareader.SettingsPrefs
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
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

    init {
        dbServiceAccessor.bind()
        loadPersistedSorting()
        loadPersistedFilters()
        loadRecentBooks()
        loadCatalogBooks()
        loadBookmarkBooks()
        loadBookmarkEntries()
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
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadRecentBooks(100, object : DBService.BooksLoadingCallback {
                    override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                        viewModelScope.launch {
                            _recentBooks.value = books?.toList() ?: emptyList()
                            _isLoading.value = false
                        }
                    }
                })
            }
        })
    }

    fun loadCatalogBooks() {
        val query = _searchQuery.value
        val sort = _sorting.value
        val filter = _filters.value

        _isLoading.value = true
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                if (query.isNotEmpty()) {
                    binder.searchBooks(query, sort, object : DBService.BookSearchCallback {
                        override fun onBooksFound(books: Collection<BookInfo>?) {
                            handleCatalogBooksResult(books)
                        }
                    })
                } else {
                    binder.loadBookList(sort, filter, object : DBService.BooksLoadingCallback {
                        override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                            handleCatalogBooksResult(books)
                        }
                    })
                }
            }
        })
    }

    fun loadBookmarkBooks() {
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadBookList(
                    DBService.BooksSorting(),
                    DBService.BookFilters(),
                    object : DBService.BooksLoadingCallback {
                        override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                            viewModelScope.launch {
                                _bookmarkBooks.value = books?.filter { it.bookmarkCount > 0 }?.toList() ?: emptyList()
                            }
                        }
                    }
                )
            }
        })
    }

    fun loadBookmarkEntries() {
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadBookList(
                    DBService.BooksSorting(),
                    DBService.BookFilters(),
                    object : DBService.BooksLoadingCallback {
                        override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                            viewModelScope.launch {
                                val entries = ArrayList<BookmarkEntry>()
                                books?.forEach { book ->
                                    book.allBookmarks.forEach { bm ->
                                        if (bm.type != Bookmark.TYPE_LAST_POSITION) {
                                            entries.add(BookmarkEntry(BookInfo(book), Bookmark(bm)))
                                        }
                                    }
                                }
                                _bookmarkEntries.value = entries
                            }
                        }
                    }
                )
            }
        })
    }

    private fun handleCatalogBooksResult(books: Collection<BookInfo>?) {
        viewModelScope.launch {
            _catalogBooks.value = books?.toList() ?: emptyList()
            _isLoading.value = false
        }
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
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadMissingBooks(object : DBService.BooksLoadingCallback {
                    override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                        viewModelScope.launch {
                            _catalogBooks.value = _catalogBooks.value.map { current ->
                                val missing = books?.firstOrNull { it.id == current.id }
                                if (missing != null) BookInfo(missing) else current
                            }
                            onComplete(books?.size ?: 0)
                        }
                    }
                })
            }
        })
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
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.portBookInfo(sourceId, targetId, object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        viewModelScope.launch {
                            if (result) {
                                loadRecentBooks()
                                loadCatalogBooks()
                                loadBookmarkBooks()
                                loadBookmarkEntries()
                            }
                            onComplete(result)
                        }
                    }
                })
            }
        })
    }

    fun removeBooksFromRecent(
        books: Collection<BookInfo>,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (books.isEmpty()) {
            onComplete(true)
            return
        }
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.removeMultipleBooksFromRecent(books, object : DBService.BooksOperationCallback {
                    override fun onBooksProcessed(result: Map<BookInfo, Boolean>?) {
                        val success = result?.values?.all { it } == true
                        viewModelScope.launch {
                            loadRecentBooks()
                            onComplete(success)
                        }
                    }
                })
            }
        })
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
                val deleted = if (book.isBookFileExists) book.deleteBookFile(appContext) else true
                if (deleted) {
                    deletedBooks.add(book)
                } else {
                    deleteFailed.add(book)
                }
            }

            if (saveBookInfo || deletedBooks.isEmpty()) {
                viewModelScope.launch {
            loadRecentBooks()
            loadCatalogBooks()
            loadBookmarkBooks()
            loadBookmarkEntries()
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
                dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                    override fun run(binder: DBServiceBinder) {
                        binder.removeMultipleBookInfo(deletedBooks, object : DBService.BooksOperationCallback {
                            override fun onBooksProcessed(result: Map<BookInfo, Boolean>?) {
                                val infoDeleteFailed = ArrayList<BookInfo>()
                                result?.forEach { (book, removed) ->
                                    if (!removed) {
                                        infoDeleteFailed.add(book)
                                    }
                                }
                                viewModelScope.launch {
                    loadRecentBooks()
                    loadCatalogBooks()
                    loadBookmarkBooks()
                    loadBookmarkEntries()
                    onComplete(
                                        DeleteBooksResult(
                                            deletedCount = deletedBooks.size,
                                            deleteFailed = deleteFailed,
                                            infoDeleteFailed = infoDeleteFailed
                                        )
                                    )
                                }
                            }
                        })
                    }
                })
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        dbServiceAccessor.unbind()
    }
}
