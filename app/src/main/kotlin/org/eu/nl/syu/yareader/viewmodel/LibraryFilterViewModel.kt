package org.eu.nl.syu.yareader.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.genrescollection.GenreRecord
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.CREngineNGBinding
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.db.Handbook
import android.content.Context

class LibraryFilterViewModel : ViewModel() {

    enum class SelectionMode {
        Author, Series, Genre, Keyword, Language, Status, Rating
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
        if (_selectionMode.value == SelectionMode.Genre) {
            loadHandbook(SelectionMode.Genre, forceRefresh = true)
        }
    }

    private fun loadHandbook(mode: SelectionMode, forceRefresh: Boolean = false) {
        if (!forceRefresh && handbooks.containsKey(mode) && mode != SelectionMode.Genre) {
            _handbookItems.value = handbooks[mode]!!.toList()
            return
        }

        _isLoading.value = true
        when (mode) {
            SelectionMode.Status -> loadStatusHandbook()
            SelectionMode.Rating -> loadRatingHandbook()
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

    private fun loadGenreHandbook() {
        // Genres have complex loading logic in Fragment
        // We'll need access to GenresCollection.
        // For now, emit a placeholder or simple logic if we can.
        // Needs Context for GenresCollection.getInstance.
    }

    fun loadGenreHandbookWithContext(context: Context) {
        _isLoading.value = true
        val h = Handbook(allowDuplicateIds = true)
        
        fun enumGenreFunc(genre: GenreRecord, level: Int) {
            val prefix = "  ".repeat(level)
            h.addEntry(genre.id.toLong(), "${prefix}${genre.name}")
            if (genre.hasChilds()) {
                for (child in genre.childs) {
                    enumGenreFunc(child, level + 1)
                }
            }
        }

        val genresCollection = GenresCollection.getInstance(context)
        for ((_, genre) in genresCollection.collection) {
            enumGenreFunc(genre, 0)
        }

        val type = if (_onlyReferencedGenres.value) 
            DBService.HandbookType.HandbookReferencedGenre 
            else DBService.HandbookType.HandbookUnsupportedGenres

        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                // Fragment logic was more complex (merged Referenced + Unsupported)
                // We'll simplify or match it if possible.
                binder.getHandbook(DBService.HandbookType.HandbookUnsupportedGenres, object : DBService.HandbookLoadingCallback {
                    override fun onHandbookLoaded(handbook: Handbook?) {
                        handbook?.forEach { 
                            h.addEntry(it.id + DBService.UnsupportedGenreIdBase, it.name) 
                        }
                        handbooks[SelectionMode.Genre] = h
                        _handbookItems.value = h.toList()
                        _isLoading.value = false
                    }
                })
            }
        })
    }

    private fun loadDbHandbook(mode: SelectionMode) {
        val type = when (mode) {
            SelectionMode.Author -> DBService.HandbookType.HandbookAuthor
            SelectionMode.Series -> DBService.HandbookType.HandbookSeries
            SelectionMode.Keyword -> DBService.HandbookType.HandbookKeywords
            SelectionMode.Language -> DBService.HandbookType.HandbookLanguage
            else -> return
        }

        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.getHandbook(type, object : DBService.HandbookLoadingCallback {
                    override fun onHandbookLoaded(handbook: Handbook?) {
                        if (handbook != null) {
                            val sorted = if (mode == SelectionMode.Author) handbook.sortedBy { it.name } else handbook.toList()
                            val h = Handbook()
                            h.addAll(sorted)
                            handbooks[mode] = h
                            _handbookItems.value = sorted
                        }
                        _isLoading.value = false
                    }
                })
            }
        })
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
            }
            val filtered = current.filter { it.filterField !in filterTypes }
            val newFilters = DBService.BookFilters()
            newFilters.addAll(filtered)
            _filters.value = newFilters
        }
    }

    fun selectItem(item: Handbook.HandbookItem) {
        val mode = _selectionMode.value ?: return
        val current = _filters.value ?: DBService.BookFilters()
        
        val filterType1ToRemove: DBService.BookFilterType?
        var filterType2ToRemove: DBService.BookFilterType? = null
        val filterToAdd: DBService.BookFilter

        when (mode) {
            SelectionMode.Author -> {
                filterType1ToRemove = DBService.BookFilterType.FilterAuthor
                filterType2ToRemove = DBService.BookFilterType.FilterAuthorId
                filterToAdd = DBService.BookFilter(DBService.BookFilterType.FilterAuthorId, item.id.toString())
            }
            SelectionMode.Series -> {
                filterType1ToRemove = DBService.BookFilterType.FilterSeries
                filterType2ToRemove = DBService.BookFilterType.FilterSeriesId
                filterToAdd = DBService.BookFilter(DBService.BookFilterType.FilterSeriesId, item.id.toString())
            }
            SelectionMode.Genre -> {
                filterType1ToRemove = DBService.BookFilterType.FilterGenreId
                filterToAdd = DBService.BookFilter(DBService.BookFilterType.FilterGenreId, item.id.toString())
            }
            SelectionMode.Keyword -> {
                filterType1ToRemove = DBService.BookFilterType.FilterKeyword
                filterType2ToRemove = DBService.BookFilterType.FilterKeywordId
                filterToAdd = DBService.BookFilter(DBService.BookFilterType.FilterKeywordId, item.id.toString())
            }
            SelectionMode.Language -> {
                filterType1ToRemove = DBService.BookFilterType.FilterLanguage
                filterToAdd = DBService.BookFilter(DBService.BookFilterType.FilterLanguage, item.name)
            }
            SelectionMode.Status -> {
                filterType1ToRemove = DBService.BookFilterType.FilterStatus
                filterToAdd = DBService.BookFilter(DBService.BookFilterType.FilterStatus, item.id.toString())
            }
            SelectionMode.Rating -> {
                filterType1ToRemove = DBService.BookFilterType.FilterRating
                filterToAdd = DBService.BookFilter(DBService.BookFilterType.FilterRating, item.id.toString())
            }
        }

        val filtered = current.filter { it.filterField != filterType1ToRemove && (filterType2ToRemove == null || it.filterField != filterType2ToRemove) }
        val newFilters = DBService.BookFilters()
        newFilters.addAll(filtered)
        newFilters.add(filterToAdd)
        _filters.value = newFilters
        _selectionMode.value = null
    }
}
