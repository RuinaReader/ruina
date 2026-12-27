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
package org.eu.nl.syu.yareader.library

import android.content.Context
import androidx.core.content.edit
import org.eu.nl.syu.yareader.models.BookInfo

/**
 * Remembers about which books the user doesn't have to be asked any more: those that were in a series before, because
 * someone has taken them out of it, and those for which a suggestion was declined.
 */
object SeriesSuggestions {
    private const val BOOKS = "books"
    private const val NAMES = "names"

    /** @param books the whole library. */
    @Synchronized
    fun find(context: Context, books: List<BookInfo>): List<SeriesSuggestion> {
        val known = read(context, BOOKS)
        val inSeries = books.filter { !it.series.isNullOrBlank() }.mapNotNull(::keyOf)
        if (!known.containsAll(inSeries)) prefs(context).edit { putStringSet(BOOKS, known + inSeries) }
        val names = read(context, NAMES)
        return SeriesDetector.find(books, isOpen = { keyOf(it).let { key -> key != null && key !in known } }, isNameOpen = { it !in names })
    }

    @Synchronized
    fun decline(context: Context, suggestion: SeriesSuggestion) = prefs(context).edit {
        putStringSet(BOOKS, read(context, BOOKS) + suggestion.books.mapNotNull { keyOf(it.book) })
        // Neither for the volumes that are added later
        if (suggestion.isNew) putStringSet(NAMES, read(context, NAMES) + SeriesDetector.keyOf(suggestion.name))
    }

    /** For books that were deleted: if they are imported again some day, they are new. */
    @Synchronized
    fun forget(context: Context, books: Collection<BookInfo>) {
        val known = read(context, BOOKS)
        val left = known - books.mapNotNull(::keyOf).toSet()
        if (left.size != known.size) prefs(context).edit { putStringSet(BOOKS, left) }
    }

    private fun keyOf(book: BookInfo) = book.fileInfo.fingerprint?.ifEmpty { null } ?: book.fileInfo.pathNameWA?.ifEmpty { null }

    private fun read(context: Context, name: String): Set<String> = prefs(context).getStringSet(name, null)?.toSet().orEmpty()

    private fun prefs(context: Context) = context.getSharedPreferences("series_suggestions", Context.MODE_PRIVATE)
}
