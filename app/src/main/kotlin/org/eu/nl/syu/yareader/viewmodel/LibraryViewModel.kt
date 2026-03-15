package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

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

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sorting = MutableStateFlow(DBService.BooksSorting())
    val sorting: StateFlow<DBService.BooksSorting> = _sorting.asStateFlow()

    private val _filters = MutableStateFlow(DBService.BookFilters())
    val filters: StateFlow<DBService.BookFilters> = _filters.asStateFlow()

    init {
        dbServiceAccessor.bind()
        loadRecentBooks()
        loadCatalogBooks()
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
        loadCatalogBooks()
    }

    fun updateFilters(filters: DBService.BookFilters) {
        _filters.value = filters
        loadCatalogBooks()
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
