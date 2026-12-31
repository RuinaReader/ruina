/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.models.isEncrypted
import org.eu.nl.syu.yareader.audio.naturalCompare
import org.eu.nl.syu.yareader.models.normalizeSeriesName
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import kotlin.math.roundToInt

data class SeriesProgress(
    val percentHundredths: Int,
    val isPageBased: Boolean
)

/**
 * Groups books by series name and returns them sorted by series number
 */
fun groupBooksBySeries(books: List<BookInfo>): Map<String, List<BookInfo>> {
    return books
        .mapNotNull { book ->
            val seriesName = normalizeSeriesName(book.series)
            if (seriesName.isEmpty()) {
                null
            } else {
                seriesName to book
            }
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, booksInSeries) ->
            booksInSeries.sortedWith { a, b ->
                val sn1 = a.seriesNumber
                val sn2 = b.seriesNumber
                if (sn1 != null && sn2 != null) {
                    val res = sn1.compareTo(sn2)
                    if (res != 0) return@sortedWith res
                } else if (sn1 != null) {
                    return@sortedWith -1
                } else if (sn2 != null) {
                    return@sortedWith 1
                }
                naturalCompare(a.title ?: "", b.title ?: "")
            }
        }
}

/** The book that stands for the series if nothing else was chosen: the first one that can be read. */
fun List<BookInfo>.representative(): BookInfo? =
    firstOrNull { !it.isGhostBook && !it.isEncrypted } ?: firstOrNull { !it.isGhostBook } ?: firstOrNull()

/** The book whose cover was chosen for the series; null if none was, or if it is no longer in the series. */
fun List<BookInfo>.chosenFor(icon: SeriesIcon?): BookInfo? {
    val id = icon?.bookId ?: return null
    return firstOrNull { it.id == id }
}

/**
 * Gets the series books for a given book, including the book itself.
 * Returns null if the book is not in a series.
 */
fun getSeriesBooks(book: BookInfo, allBooks: List<BookInfo>): List<BookInfo>? {
    val seriesName = normalizeSeriesName(book.series)
    if (seriesName.isEmpty()) return null
    
    return allBooks
        .filter { normalizeSeriesName(it.series) == seriesName }
        .sortedWith { a, b ->
            val sn1 = a.seriesNumber
            val sn2 = b.seriesNumber
            if (sn1 != null && sn2 != null) {
                val res = sn1.compareTo(sn2)
                if (res != 0) return@sortedWith res
            } else if (sn1 != null) {
                return@sortedWith -1
            } else if (sn2 != null) {
                return@sortedWith 1
            }
            naturalCompare(a.title ?: "", b.title ?: "")
        }
}

/**
 * Calculates a series progress value in hundredths of a percent.
 *
 * If page counters are available for every book, progress is based on the
 * total pages read across the whole series.
 * Otherwise, progress is the average of the per-book reading percentages,
 * with unopened books contributing 0%.
 */
fun calculateSeriesProgress(seriesBooks: List<BookInfo>): SeriesProgress {
    if (seriesBooks.isEmpty()) {
        return SeriesProgress(0, false)
    }

    val totalBooks = seriesBooks.size
    val pageCounters = seriesBooks.mapNotNull { book ->
        parsePageCounter(book.lastPosition?.posText)?.let { if (book.readingStatus == BookInfo.ReadingStatus.DONE) it.copy(first = it.second) else it }
    }
    if (pageCounters.size == totalBooks) {
        val totalReadPages = pageCounters.sumOf { it.first }
        val totalPages = pageCounters.sumOf { it.second }.coerceAtLeast(1)
        val percentHundredths = ((totalReadPages.toFloat() / totalPages.toFloat()) * 10000f)
            .roundToInt()
            .coerceIn(0, 10000)
        return SeriesProgress(percentHundredths, true)
    }

    val fallbackPercentHundredths = (seriesBooks.sumOf { ((it.readFraction ?: 0f) * 10000).roundToInt() }.toFloat() / totalBooks.toFloat())
        .roundToInt()
        .coerceIn(0, 10000)
    return SeriesProgress(fallbackPercentHundredths, false)
}

/**
 * Gets all unique series names from a list of books
 */
fun getAllSeriesNames(books: List<BookInfo>): Set<String> {
    return books
        .map { normalizeSeriesName(it.series) }
        .filter { it.isNotEmpty() }
        .toSet()
}

private fun parsePageCounter(posText: String?): Pair<Int, Int>? {
    val text = posText?.trim().orEmpty()
    if (text.isEmpty()) {
        return null
    }
    val match = Regex("(\\d+)\\s*/\\s*(\\d+)").find(text) ?: return null
    val current = match.groupValues[1].toIntOrNull() ?: return null
    val total = match.groupValues[2].toIntOrNull() ?: return null
    if (total <= 0) {
        return null
    }
    return Pair(current.coerceIn(1, total), total)
}
