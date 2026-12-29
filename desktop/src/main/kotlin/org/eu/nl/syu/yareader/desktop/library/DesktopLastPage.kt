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

package org.eu.nl.syu.yareader.desktop.library

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.eu.nl.syu.yareader.LastPage
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.theme.BookTint

/** Keeps the colours of the book that is read now, so that the program has them from its start. */
class DesktopLastPage(private val memory: KeyValueStore) : LastPage {
    private val _tint = MutableStateFlow(memory.getString(COLORS)?.split(' ')?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 2 }?.let { BookTint(it[0], it[1]) })
    val tint: StateFlow<BookTint?> = _tint.asStateFlow()

    override val version = MutableStateFlow(0)
    override fun readQuote(book: BookInfo) = memory.getString(QUOTE)?.takeIf { memory.getString(QUOTED) == nameOf(book) }.orEmpty()

    /** @param quote from the page on which the book was left */
    fun remember(book: BookInfo, quote: String) {
        memory.changeSoon(QUOTED to nameOf(book), QUOTE to quote)
        version.update { it + 1 }
    }

    override fun dress(book: BookInfo, look: BookLook) {
        val tint = BookTint(look.colors.ground, look.colors.accent)
        if (_tint.value == tint) return
        _tint.value = tint
        memory.changeSoon(BOOK to nameOf(book), COLORS to "${tint.ground} ${tint.accent}")
    }

    /** For books that were deleted. */
    fun forget(books: Collection<BookInfo>) {
        if (books.any { nameOf(it) == memory.getString(QUOTED) }) memory.change(QUOTED to null, QUOTE to null)
        val last = memory.getString(BOOK) ?: return
        if (books.none { nameOf(it) == last }) return
        _tint.value = null
        memory.change(BOOK to null, COLORS to null)
    }

    private fun nameOf(book: BookInfo) = book.fileInfo.address?.toNormalText().orEmpty()

    private companion object {
        const val BOOK = "book"
        const val COLORS = "colors"
        const val QUOTED = "quoted"
        const val QUOTE = "quote"
    }
}
