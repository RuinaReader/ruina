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

package org.eu.nl.syu.yareader.ui.screens.library

import android.content.Context
import androidx.core.content.edit
import org.eu.nl.syu.yareader.models.BookInfo

/**
 * Pages that were typed in on the details page of a book.
 *
 * The reader opens a book at a place in the text, and that place is not known for a page number
 * before the book is open. Until then the number is kept here, and used once.
 */
internal object EditedPositions {
    class Position(val page: Int, val pages: Int)

    private const val FILE = "edited_positions"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun remember(context: Context, before: BookInfo?, after: BookInfo) {
        val id = after.id ?: return
        val position = after.lastPosition?.posText
        if (position != null && position != before?.lastPosition?.posText) prefs(context).edit { putString("$id", position) }
    }

    /** The page for this book, if one was typed in since it was last opened. */
    fun take(context: Context, bookId: Long): Position? {
        val text = prefs(context).getString("$bookId", null) ?: return null
        prefs(context).edit { remove("$bookId") }
        val numbers = text.split('/').mapNotNull { it.trim().toIntOrNull() }
        return if (numbers.size == 2) Position(numbers[0], numbers[1]) else null
    }
}
