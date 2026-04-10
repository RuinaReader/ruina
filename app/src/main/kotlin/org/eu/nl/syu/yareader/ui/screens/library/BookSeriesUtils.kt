/*
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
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

package org.eu.nl.syu.yareader.ui.screens.library

/**
 * Utility functions for series detection and management
 */

import org.eu.nl.syu.yareader.models.BookInfo

/**
 * Groups books by series name and returns them sorted by series number
 */
fun groupBooksBySeries(books: List<BookInfo>): Map<String, List<BookInfo>> {
    return books
        .filter { !it.series.isNullOrEmpty() }
        .groupBy { it.series!! }
        .mapValues { (_, booksInSeries) ->
            booksInSeries.sortedWith(compareBy({ it.seriesNumber }, { it.title }))
        }
}

/**
 * Gets the series books for a given book, including the book itself.
 * Returns null if the book is not in a series.
 */
fun getSeriesBooks(book: BookInfo, allBooks: List<BookInfo>): List<BookInfo>? {
    if (book.series.isNullOrEmpty()) return null
    
    return allBooks
        .filter { it.series == book.series }
        .sortedWith(compareBy({ it.seriesNumber }, { it.title }))
}

/**
 * Gets all unique series names from a list of books
 */
fun getAllSeriesNames(books: List<BookInfo>): Set<String> {
    return books
        .mapNotNull { it.series }
        .filter { it.isNotEmpty() }
        .toSet()
}
