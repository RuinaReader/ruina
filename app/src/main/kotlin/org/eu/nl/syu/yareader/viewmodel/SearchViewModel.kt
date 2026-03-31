package org.eu.nl.syu.yareader.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.eu.nl.syu.yareader.*
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SearchViewModel : ViewModel() {

    private val _searchHistory = MutableStateFlow<List<DBService.SearchHistoryItem>>(emptyList())
    val searchHistory = _searchHistory.asStateFlow()

    private val _definitionHistory = MutableStateFlow<List<DBService.SearchHistoryItem>>(emptyList())
    val definitionHistory = _definitionHistory.asStateFlow()

    private val _searchResults = MutableStateFlow<List<SearchResultItem>>(emptyList())
    val searchResults = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching = _isSearching.asStateFlow()

    private val _searchNotFound = MutableStateFlow(false)
    val searchNotFound = _searchNotFound.asStateFlow()

    private var dbServiceAccessor: DBServiceAccessor? = null
    private var docView: LVDocViewWrapper? = null

    fun init(dbServiceAccessor: DBServiceAccessor?, docView: LVDocViewWrapper?) {
        this.dbServiceAccessor = dbServiceAccessor
        this.docView = docView
        loadHistory()
        loadDefinitionHistory()
    }

    fun initDefinitionHistory(dbServiceAccessor: DBServiceAccessor?) {
        this.dbServiceAccessor = dbServiceAccessor
        loadDefinitionHistory()
    }

    fun getDefinitionHistory(): List<DBService.SearchHistoryItem> = _definitionHistory.value

    private fun loadHistory() {
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadTextSearchHistory(100, object : DBService.SearchHistoryLoadingCallback {
                    override fun onHistoryLoaded(history: Collection<DBService.SearchHistoryItem>?) {
                        _searchHistory.value = history?.toList() ?: emptyList()
                    }
                })
            }
        })
    }

    private fun loadDefinitionHistory() {
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadDefinitionHistory(100, object : DBService.SearchHistoryLoadingCallback {
                    override fun onHistoryLoaded(history: Collection<DBService.SearchHistoryItem>?) {
                        _definitionHistory.value = history?.toList() ?: emptyList()
                    }
                })
            }
        })
    }

    fun performSearch(query: String, caseSensitive: Boolean) {
        if (query.isEmpty()) return

        _isSearching.value = true
        _searchNotFound.value = false
        
        // Save to history first (mimic original logic)
        saveToHistory(query, caseSensitive)

        BackgroundThread.postBackground {
            val results = docView?.findTextAll(query, caseSensitive, 10000)
            BackgroundThread.postGUI {
                _isSearching.value = false
                if (results == null || results.isEmpty()) {
                    _searchResults.value = emptyList()
                    _searchNotFound.value = true
                } else {
                    _searchResults.value = results.toList()
                    _searchNotFound.value = false
                }
            }
        }
    }

    private fun saveToHistory(query: String, caseSensitive: Boolean) {
        val item = DBService.SearchHistoryItem(
            Utils.timeStamp(),
            query,
            caseSensitive,
            false // wholeWords TODO
        )
        
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.saveTextSearchHistoryItem(item, object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        if (result) loadHistory()
                    }
                })
            }
        })
    }

    fun clearHistory() {
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.clearTextSearchHistoryItem(object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        if (result) _searchHistory.value = emptyList()
                    }
                })
            }
        })
    }

    fun saveDefinitionLookup(query: String) {
        if (query.isBlank()) return
        val item = DBService.SearchHistoryItem(Utils.timeStamp(), query)
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.saveDefinitionHistoryItem(item, object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        if (result) loadDefinitionHistory()
                    }
                })
            }
        })
    }

    fun removeDefinitionLookup(item: DBService.SearchHistoryItem) {
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.removeDefinitionHistoryItem(item, object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        if (result) loadDefinitionHistory()
                    }
                })
            }
        })
    }

    fun clearDefinitionHistory() {
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.clearDefinitionHistoryItem(object : DBService.BooleanResultCallback {
                    override fun onResult(result: Boolean) {
                        if (result) _definitionHistory.value = emptyList()
                    }
                })
            }
        })
    }
}
