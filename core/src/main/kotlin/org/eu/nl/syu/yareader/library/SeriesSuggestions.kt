/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.KeyValueStore

/**
 * Remembers about which books the user doesn't have to be asked any more: those that were in a series before, because
 * someone has taken them out of it, and those for which a suggestion was declined.
 */
class SeriesSuggestions(private val store: KeyValueStore) {

    /** @param books the whole library. */
    @Synchronized
    fun find(books: List<BookInfo>): List<SeriesSuggestion> {
        val known = read(BOOKS)
        val inSeries = books.filter { !it.series.isNullOrBlank() }.mapNotNull(::keyOf)
        if (!known.containsAll(inSeries)) store.change(BOOKS to known + inSeries)
        val names = read(NAMES)
        return SeriesDetector.find(books, isOpen = { keyOf(it).let { key -> key != null && key !in known } }, isNameOpen = { it !in names })
    }

    @Synchronized
    fun decline(suggestion: SeriesSuggestion) {
        val changes = hashMapOf<String, Any?>(BOOKS to read(BOOKS) + suggestion.books.mapNotNull { keyOf(it.book) })
        // Neither for the volumes that are added later
        if (suggestion.isNew) changes[NAMES] = read(NAMES) + SeriesDetector.keyOf(suggestion.name)
        store.change(changes)
    }

    /** For books that were deleted: if they are imported again some day, they are new. */
    @Synchronized
    fun forget(books: Collection<BookInfo>) {
        val known = read(BOOKS)
        val left = known - books.mapNotNull(::keyOf).toSet()
        if (left.size != known.size) store.change(BOOKS to left)
    }

    private fun keyOf(book: BookInfo) = book.fileInfo.fingerprint?.ifEmpty { null } ?: book.fileInfo.pathNameWA?.ifEmpty { null }

    private fun read(name: String): Set<String> = (store.all[name] as? Set<*>)?.filterIsInstanceTo(LinkedHashSet<String>()).orEmpty()

    companion object {
        /** The store, on Android a file of its own. */
        const val STORE = "series_suggestions"
        private const val BOOKS = "books"
        private const val NAMES = "names"
    }
}
