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

import android.content.Context
import java.io.File
import org.eu.nl.syu.yareader.db.MissingChange
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo

/**
 * Which [books] have lost their file since the last time, and which ones have it again.
 *
 * @param found all books that are in the library folder now
 */
internal fun findMissingChanges(context: Context, books: Collection<BookInfo>, found: Set<BookAddress>): List<MissingChange> =
    books.mapNotNull { book ->
        val address = book.fileInfo.address ?: return@mapNotNull null
        val isListed = address.file in found
        // Outside of that folder a file may only be out of reach: there it counts as lost if its own
        // folder can be read. Looking again is slow, so it is only done for a book that would get lost now.
        if (!isListed && address.isInLibrary && book.isFileMissing) return@mapNotNull null
        if (!isListed && !address.isInLibrary && !book.isFileMissing && !isGoneFromItsFolder(address)) return@mapNotNull null
        val isMissing = !isListed && !book.isBookFileExists(context)
        val id = book.id
        if (id == null || isMissing == book.isFileMissing) null else MissingChange(id, address.toText(), isMissing)
    }

private fun isGoneFromItsFolder(address: BookAddress): Boolean {
    val place = address.place as? BookAddress.Place.OnDevice ?: return false
    val file = File(place.path)
    return !file.exists() && file.parentFile?.canRead() == true
}
