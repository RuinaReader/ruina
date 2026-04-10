/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitClearDefinitionHistory
import org.eu.nl.syu.yareader.db.awaitClearTextSearchHistory
import org.eu.nl.syu.yareader.db.awaitDefinitionHistory
import org.eu.nl.syu.yareader.db.awaitRemoveDefinitionHistoryItem
import org.eu.nl.syu.yareader.db.awaitSaveDefinitionHistoryItem
import org.eu.nl.syu.yareader.db.awaitSaveTextSearchHistoryItem
import org.eu.nl.syu.yareader.db.awaitTextSearchHistory
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.engine.LVDocViewWrapper
import org.eu.nl.syu.yareader.reader.SearchResultItem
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
        viewModelScope.launch {
            _searchHistory.value = dbServiceAccessor?.awaitTextSearchHistory(100) ?: emptyList()
        }
    }

    private fun loadDefinitionHistory() {
        viewModelScope.launch {
            _definitionHistory.value = dbServiceAccessor?.awaitDefinitionHistory(100) ?: emptyList()
        }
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

        viewModelScope.launch {
            val accessor = dbServiceAccessor ?: return@launch
            if (accessor.awaitSaveTextSearchHistoryItem(item)) {
                loadHistory()
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            val accessor = dbServiceAccessor ?: return@launch
            if (accessor.awaitClearTextSearchHistory()) {
                _searchHistory.value = emptyList()
            }
        }
    }

    fun saveDefinitionLookup(query: String) {
        if (query.isBlank()) return
        val item = DBService.SearchHistoryItem(Utils.timeStamp(), query)
        viewModelScope.launch {
            val accessor = dbServiceAccessor ?: return@launch
            if (accessor.awaitSaveDefinitionHistoryItem(item)) {
                loadDefinitionHistory()
            }
        }
    }

    fun removeDefinitionLookup(item: DBService.SearchHistoryItem) {
        viewModelScope.launch {
            val accessor = dbServiceAccessor ?: return@launch
            if (accessor.awaitRemoveDefinitionHistoryItem(item)) {
                loadDefinitionHistory()
            }
        }
    }

    fun clearDefinitionHistory() {
        viewModelScope.launch {
            val accessor = dbServiceAccessor ?: return@launch
            if (accessor.awaitClearDefinitionHistory()) {
                _definitionHistory.value = emptyList()
            }
        }
    }
}
