/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

/** [HandbookType.HandbookUnsupportedGenres] have ids from here on, so that they can be told from the known genres. */
const val UNSUPPORTED_GENRE_ID_BASE = 1000000L

enum class BookSortType {
    SortNone,
    SortByAuthor,
    SortByTitle,
    SortBySeries,
    SortByLastReadTime
}

data class BooksSorting(
    var sortType: BookSortType = BookSortType.SortNone,
    var sortDesc: Boolean = false
) : java.io.Serializable {
    companion object {
        private const val serialVersionUID: Long = -4841719078921000591L
    }
}

enum class BookFilterType {
    FilterAuthor,
    FilterAuthorId,
    FilterSeries,
    FilterSeriesId,
    FilterGenreId,
    FilterKeyword,
    FilterKeywordId,
    FilterLanguage,
    FilterStatus,
    FilterRating,
    FilterEncrypted
}

data class BookFilter(
    var filterField: BookFilterType,
    var filterValue: String
)

class BookFilters(initialCapacity: Int) : ArrayList<BookFilter>(initialCapacity) {
    constructor() : this(6)

    fun copy(): BookFilters {
        val list = BookFilters(size)
        for (filter in this)
            list.add(filter.copy())
        return list
    }

    fun replace(other: BookFilters) {
        clear()
        for (filter in other) {
            add(filter)
        }
    }

    companion object {
        private const val serialVersionUID: Long = 6043610339827755817L
    }
}

/** The lists of names that books refer to. */
enum class HandbookType {
    HandbookAuthor,
    HandbookSeries,
    HandbookReferencedGenre,
    HandbookKeywords,
    HandbookUnsupportedGenres,
    HandbookLanguage,
    HandbookDirectories
}

data class SearchHistoryItem(
    var timeStamp: Long,
    var searchQuery: String,
    var caseSensitivity: Boolean = false,
    var wholeWords: Boolean = false
)
