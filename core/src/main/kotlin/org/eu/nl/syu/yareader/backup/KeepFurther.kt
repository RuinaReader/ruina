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

package org.eu.nl.syu.yareader.backup

import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark

/**
 * What of a backup is restored when nobody is asked.
 *
 * @property books those of the backup, with what is kept of this device
 * @property kept what this device knew better, for the books where it did
 * @property unknown books of the backup that can't be recognized, because nothing is known about the contents of their file
 */
class RestorableBooks(val books: List<BookInfo>, val kept: List<Pair<BookInfo, Set<ReadingInfoImportField>>>, val unknown: List<BookInfo>)

/** Whoever has read on since the backup was made doesn't lose that. */
fun keepFurther(imported: List<BookInfo>, local: Collection<BookInfo>): RestorableBooks {
    val here = local.filter { !it.fileInfo.fingerprint.isNullOrEmpty() }.groupBy { it.fileInfo.fingerprint }
    val kept = ArrayList<Pair<BookInfo, Set<ReadingInfoImportField>>>()
    val (books, unknown) = imported.partition { !it.fileInfo.fingerprint.isNullOrEmpty() }
    val result = books.map { book ->
        val copy = BookInfo(book)
        val mine = here[book.fileInfo.fingerprint]?.let(::furthest) ?: return@map copy
        val fields = LinkedHashSet<ReadingInfoImportField>()
        val myPlace = mine.lastPosition
        val place = copy.lastPosition
        if (myPlace != null) {
            val time = maxOf(myPlace.readingTime, place?.readingTime ?: 0L)
            if (time > (place?.readingTime ?: 0L)) fields += ReadingInfoImportField.ReadingTime
            if (place == null || place.percent < myPlace.percent) fields += ReadingInfoImportField.PercentRead
            if (fields.isNotEmpty()) {
                val furthest = Bookmark(if (ReadingInfoImportField.PercentRead in fields) myPlace else place!!).apply { readingTime = time }
                copy.setBookmarks(copy.allBookmarks.filter { it.type != Bookmark.TYPE_LAST_POSITION } + furthest)
            }
        }
        if (copy.rating < mine.rating) {
            copy.rating = mine.rating
            fields += ReadingInfoImportField.Rating
        }
        if (rank(copy.readingStatus) < rank(mine.readingStatus)) {
            copy.readingStatus = mine.readingStatus
            fields += ReadingInfoImportField.ReadingStatus
        }
        if (fields.isNotEmpty()) kept += copy to fields
        copy
    }
    return RestorableBooks(result, kept, unknown)
}

/** Of several copies of a book, the one that was read most. */
fun furthest(copies: List<BookInfo>): BookInfo? =
    copies.maxWithOrNull(compareBy({ it.lastPosition?.readingTime ?: 0L }, { it.lastPosition?.percent ?: 0 }))

private fun rank(status: BookInfo.ReadingStatus) = when (status) {
    BookInfo.ReadingStatus.NONE -> 0
    BookInfo.ReadingStatus.PLANNED -> 1
    BookInfo.ReadingStatus.IN_READING -> 2
    BookInfo.ReadingStatus.DONE -> 3
}
