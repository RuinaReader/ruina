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

package org.eu.nl.syu.yareader.library

import org.eu.nl.syu.yareader.db.KnownFile
import org.eu.nl.syu.yareader.db.MissingChange
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo

/**
 * Which [books] of the library have lost their file since the last time, and which ones have it again.
 *
 * @param found all books that are in the library folder now
 */
fun findMissingChanges(storage: BookStorage, books: Collection<KnownFile>, found: Set<BookAddress>): List<MissingChange> =
    books.mapNotNull { book ->
        val address = BookAddress.parse(book.path)
        val state = when {
            address.file in found -> FileState.FOUND
            // It has never had a file on this device, or that is in another folder now
            address.place is BookAddress.Place.Nowhere || address.place is BookAddress.Place.Left -> return@mapNotNull null
            // Looking again is slow, so it is only done for a book that would get lost now
            address.isInLibrary && book.isMissing -> return@mapNotNull null
            else -> storage.find(address)
        }
        // What is only out of reach stays as it was
        if (state == FileState.NO_ACCESS) return@mapNotNull null
        val isMissing = state == FileState.NOT_THERE
        if (isMissing == book.isMissing) null else MissingChange(book.bookId, address.toText(), isMissing)
    }

/**
 * Whether the library still has the file of this [book]. A copy that is added then would be a second one.
 *
 * A book of the library folder that is only out of reach counts as there: it comes back together with the folder.
 */
fun BookStorage.hasFileOf(book: BookInfo): Boolean {
    val address = book.fileInfo.address ?: return false
    return when (find(address)) {
        FileState.FOUND -> true
        FileState.NOT_THERE -> false
        FileState.NO_ACCESS -> address.isInLibrary && !book.isFileMissing
    }
}
