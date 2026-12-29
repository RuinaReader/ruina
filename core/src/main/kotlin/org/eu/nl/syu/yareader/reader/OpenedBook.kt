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

package org.eu.nl.syu.yareader.reader

import java.io.IOException
import org.eu.nl.syu.yareader.library.FileState
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo

/** There is no file to open. @property state why, never [FileState.FOUND] */
class NoFileException(val address: BookAddress, val state: FileState) : IOException("$address: $state")

/**
 * To which book of the library an opened file belongs. That is only known when it has been read: until then, nothing may
 * be saved for the book that was asked for.
 */
object OpenedBook {

    /**
     * Whether the [file] may be another book than the one that was asked for, so that the library has to be searched for its contents.
     *
     * @param stored what the library has at [address]
     * @param isFromOutside somebody only wants to read this file, which may be anywhere
     */
    fun isToBeFound(address: BookAddress, stored: BookInfo?, file: BookInfo, isFromOutside: Boolean = false): Boolean = when (address.place) {
        // Another app may give a file that the library knows from somewhere else
        is BookAddress.Place.FromOutside -> true
        is BookAddress.Place.InLibrary -> {
            val before = stored?.fileInfo?.fingerprint
            val now = file.fileInfo.fingerprint
            stored == null || (!before.isNullOrBlank() && !now.isNullOrBlank() && before != now)
        }
        // A linked book, or a copy of the app: its contents may change, it stays the same book
        else -> isFromOutside && stored == null
    }

    /**
     * @param found all books of the library that have these contents
     * @return the first one whose file is there, with the position and the bookmarks of the one that was read furthest; null if there is none
     */
    fun choose(found: Collection<BookInfo>, hasFile: (BookInfo) -> Boolean): BookInfo? {
        val book = BookInfo(found.firstOrNull(hasFile) ?: return null)
        found.filter { it.percentRead > 0 }.maxByOrNull { it.percentRead }?.let { book.setBookmarks(it.allBookmarks) }
        return book
    }

    /** The library may not know yet who has written the [book]. */
    fun fillIn(book: BookInfo, file: BookInfo) {
        if (book.authors.isNullOrEmpty()) book.authors = file.authors
        if (book.keywords.isNullOrEmpty()) book.keywords = file.keywords
    }

    /** Whether the engine would show both in the same way. */
    fun isShownAlike(a: BookInfo, b: BookInfo): Boolean =
        a.flags == b.flags && a.domVersion == b.domVersion && a.blockRenderingFlags == b.blockRenderingFlags

    private val BookInfo.percentRead: Int get() = lastPosition?.percent ?: 0
}
