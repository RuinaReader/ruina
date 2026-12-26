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
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.Handbook
import org.eu.nl.syu.yareader.db.awaitHandbook

class LibraryFilterViewModel : ViewModel() {

    enum class SelectionMode {
        Author, Series, Genre, Keyword, Language, Status, Rating, Encryption
    }

    private val _filters = MutableStateFlow<DBService.BookFilters?>(null)
    val filters = _filters.asStateFlow()

    private val _selectionMode = MutableStateFlow<SelectionMode?>(null)
    val selectionMode = _selectionMode.asStateFlow()

    private val _handbookItems = MutableStateFlow<List<Handbook.HandbookItem>>(emptyList())
    val handbookItems = _handbookItems.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _onlyReferencedGenres = MutableStateFlow(false)
    val onlyReferencedGenres = _onlyReferencedGenres.asStateFlow()

    private val _referencedGenreIds = MutableStateFlow<Set<Int>>(emptySet())
    val referencedGenreIds = _referencedGenreIds.asStateFlow()

    private val _unsupportedGenreItems = MutableStateFlow<List<Handbook.HandbookItem>>(emptyList())
    val unsupportedGenreItems = _unsupportedGenreItems.asStateFlow()

    private val handbooks = mutableMapOf<SelectionMode, Handbook>()
    private var dbServiceAccessor: DBServiceAccessor? = null

    fun init(initialFilters: DBService.BookFilters?, accessor: DBServiceAccessor?) {
        _filters.value = initialFilters
        this.dbServiceAccessor = accessor
    }

    fun setSelectionMode(mode: SelectionMode?) {
        _selectionMode.value = mode
        if (mode != null) {
            loadHandbook(mode)
        }
    }

    fun setOnlyReferencedGenres(only: Boolean) {
        _onlyReferencedGenres.value = only
    }

    private fun loadHandbook(mode: SelectionMode, forceRefresh: Boolean = false) {
        if (!forceRefresh && handbooks.containsKey(mode) && mode != SelectionMode.Genre) {
            _handbookItems.value = handbooks[mode]!!.toList()
            return
        }

        if (mode == SelectionMode.Genre) {
            return
        }

        _isLoading.value = true
        when (mode) {
            SelectionMode.Status -> loadStatusHandbook()
            SelectionMode.Rating -> loadRatingHandbook()
            SelectionMode.Encryption -> loadEncryptionHandbook()
            SelectionMode.Genre -> loadGenreHandbook()
            else -> loadDbHandbook(mode)
        }
    }

    private fun loadStatusHandbook() {
        val h = Handbook()
        // These need to be localized, but ViewModel shouldn't hold Context. 
        // We'll pass raw strings or let UI handle display if possible.
        // Actually, Status names are simple enough.
        h.addEntry(BookInfo.ReadingStatus.NONE.ordinal.toLong(), "Unspecified")
        h.addEntry(BookInfo.ReadingStatus.IN_READING.ordinal.toLong(), "In Reading")
        h.addEntry(BookInfo.ReadingStatus.DONE.ordinal.toLong(), "Finished")
        h.addEntry(BookInfo.ReadingStatus.PLANNED.ordinal.toLong(), "Planned")
        handbooks[SelectionMode.Status] = h
        _handbookItems.value = h.toList()
        _isLoading.value = false
    }

    private fun loadRatingHandbook() {
        val h = Handbook()
        h.addEntry(0, "Unrated")
        (1..5).forEach { h.addEntry(it.toLong(), "$it Stars") }
        handbooks[SelectionMode.Rating] = h
        _handbookItems.value = h.toList()
        _isLoading.value = false
    }

    private fun loadEncryptionHandbook() {
        val h = Handbook()
        h.addEntry(1, "Encrypted")
        h.addEntry(0, "Not encrypted")
        handbooks[SelectionMode.Encryption] = h
        _handbookItems.value = h.toList()
        _isLoading.value = false
    }

    private fun loadGenreHandbook() {
        // Loaded from the screen with a Context.
    }

    fun loadGenreHandbookWithContext(context: Context) {
        _isLoading.value = true
        viewModelScope.launch {
            try {
                val genresCollection = GenresCollection.getInstance(context)
                val referenced = dbServiceAccessor
                    ?.awaitHandbook(DBService.HandbookType.HandbookReferencedGenre)
                    ?.map { it.id.toInt() }
                    ?.toSet()
                    ?: emptySet()
                val unsupported = dbServiceAccessor
                    ?.awaitHandbook(DBService.HandbookType.HandbookUnsupportedGenres)
                    ?.toList()
                    .orEmpty()

                _referencedGenreIds.value = referenced
                _unsupportedGenreItems.value = unsupported
                _handbookItems.value = genresCollection.collection.values
                    .flatMap { group -> group.childs }
                    .map { genre -> Handbook.HandbookItem(genre.id.toLong(), genre.name) }
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun loadDbHandbook(mode: SelectionMode) {
        val type = when (mode) {
            SelectionMode.Author -> DBService.HandbookType.HandbookAuthor
            SelectionMode.Series -> DBService.HandbookType.HandbookSeries
            SelectionMode.Keyword -> DBService.HandbookType.HandbookKeywords
            SelectionMode.Language -> DBService.HandbookType.HandbookLanguage
            else -> return
        }

        viewModelScope.launch {
            try {
                val handbook = dbServiceAccessor?.awaitHandbook(type)
                if (handbook != null) {
                    val sorted = if (mode == SelectionMode.Author) handbook.sortedBy { it.name } else handbook.toList()
                    val h = Handbook()
                    h.addAll(sorted)
                    handbooks[mode] = h
                    _handbookItems.value = sorted
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun toggleFilter(type: SelectionMode, checked: Boolean) {
        val current = _filters.value ?: DBService.BookFilters()
        if (checked) {
            // If checking, we might need to open selection if no value exists
            // But for now just handle the boolean state if possible
        } else {
            val filterTypes = when (type) {
                SelectionMode.Author -> listOf(DBService.BookFilterType.FilterAuthor, DBService.BookFilterType.FilterAuthorId)
                SelectionMode.Series -> listOf(DBService.BookFilterType.FilterSeries, DBService.BookFilterType.FilterSeriesId)
                SelectionMode.Genre -> listOf(DBService.BookFilterType.FilterGenreId)
                SelectionMode.Keyword -> listOf(DBService.BookFilterType.FilterKeyword, DBService.BookFilterType.FilterKeywordId)
                SelectionMode.Language -> listOf(DBService.BookFilterType.FilterLanguage)
                SelectionMode.Status -> listOf(DBService.BookFilterType.FilterStatus)
                SelectionMode.Rating -> listOf(DBService.BookFilterType.FilterRating)
                SelectionMode.Encryption -> listOf(DBService.BookFilterType.FilterEncrypted)
            }
            val filtered = current.filter { it.filterField !in filterTypes }
            val newFilters = DBService.BookFilters()
            newFilters.addAll(filtered)
            _filters.value = newFilters
        }
    }

    fun isItemSelected(item: Handbook.HandbookItem): Boolean {
        val mode = _selectionMode.value ?: return false
        val filter = getFilterForItem(mode, item)
        return _filters.value?.any {
            it.filterField == filter.filterField && it.filterValue == filter.filterValue
        } == true
    }

    fun selectItem(item: Handbook.HandbookItem) {
        val mode = _selectionMode.value ?: return
        val current = _filters.value ?: DBService.BookFilters()

        val filterToToggle = getFilterForItem(mode, item)
        val hasFilter = current.any {
            it.filterField == filterToToggle.filterField && it.filterValue == filterToToggle.filterValue
        }

        val newFilters = DBService.BookFilters()
        if (hasFilter) {
            newFilters.addAll(current.filterNot {
                it.filterField == filterToToggle.filterField && it.filterValue == filterToToggle.filterValue
            })
        } else {
            newFilters.addAll(current)
            newFilters.add(filterToToggle)
        }
        _filters.value = newFilters
    }

    private fun getFilterForItem(mode: SelectionMode, item: Handbook.HandbookItem): DBService.BookFilter {
        return when (mode) {
            SelectionMode.Author -> DBService.BookFilter(DBService.BookFilterType.FilterAuthorId, item.id.toString())
            SelectionMode.Series -> DBService.BookFilter(DBService.BookFilterType.FilterSeriesId, item.id.toString())
            SelectionMode.Genre -> DBService.BookFilter(DBService.BookFilterType.FilterGenreId, item.id.toString())
            SelectionMode.Keyword -> DBService.BookFilter(DBService.BookFilterType.FilterKeywordId, item.id.toString())
            SelectionMode.Language -> DBService.BookFilter(DBService.BookFilterType.FilterLanguage, item.name)
            SelectionMode.Status -> DBService.BookFilter(DBService.BookFilterType.FilterStatus, item.id.toString())
            SelectionMode.Rating -> DBService.BookFilter(DBService.BookFilterType.FilterRating, item.id.toString())
            SelectionMode.Encryption -> DBService.BookFilter(DBService.BookFilterType.FilterEncrypted, item.id.toString())
        }
    }
}
