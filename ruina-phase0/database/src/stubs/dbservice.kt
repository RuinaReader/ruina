@file:Suppress("unused")
package org.eu.nl.syu.yareader.db

import java.io.Serial
import java.io.Serializable

object DBService {
    enum class BookSortType {
        SortNone,
        SortByAuthor,
        SortByTitle,
        SortBySeries,
        SortByLastReadTime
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

    enum class HandbookType {
        HandbookAuthor,
        HandbookSeries,
        HandbookReferencedGenre,
        HandbookKeywords,
        HandbookUnsupportedGenres,
        HandbookLanguage,
        HandbookDirectories
    }

    data class BooksSorting(
        var sortType: BookSortType = BookSortType.SortNone,
        var sortDesc: Boolean = false
    ) : Serializable {
        companion object {
            @Serial
            private const val serialVersionUID: Long = -4841719078921000591L
        }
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
            @Serial
            private const val serialVersionUID: Long = 6043610339827755817L
        }
    }

    data class SearchHistoryItem(
        var timeStamp: Long,
        var searchQuery: String,
        var caseSensitivity: Boolean = false,
        var wholeWords: Boolean = false
    )

    const val UnsupportedGenreIdBase = 1000000
}
