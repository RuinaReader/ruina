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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepFurtherTest {

    private fun book(fingerprint: String?, percent: Int? = null, time: Long = 0, status: BookInfo.ReadingStatus = BookInfo.ReadingStatus.NONE, stars: Int = 0) =
        BookInfo().apply {
            fileInfo.fingerprint = fingerprint
            readingStatus = status
            rating = stars
            val note = Bookmark().apply { type = Bookmark.TYPE_COMMENT; startPos = "/n"; endPos = "/m" }
            val place = percent?.let { Bookmark().apply { type = Bookmark.TYPE_LAST_POSITION; startPos = "/$it"; this.percent = it; readingTime = time } }
            setBookmarks(listOfNotNull(place, note))
        }

    @Test
    fun whoeverHasReadOnStaysThere() {
        val result = keepFurther(listOf(book("a", 1000, 50, stars = 3)), listOf(book("a", 5000, 20, BookInfo.ReadingStatus.IN_READING, stars = 1)))
        val book = result.books.single()
        assertEquals("the place itself too, not only its number", "/5000", book.lastPosition?.startPos)
        assertEquals(50L, book.lastPosition?.readingTime)
        assertEquals(BookInfo.ReadingStatus.IN_READING, book.readingStatus)
        assertEquals(3, book.rating)
        assertEquals(2, book.allBookmarks.size)
        assertEquals(setOf(ReadingInfoImportField.PercentRead, ReadingInfoImportField.ReadingStatus), result.kept.single().second)
    }

    @Test
    fun theBackupIsFurther() {
        val result = keepFurther(listOf(book("a", 5000, 50)), listOf(book("a", 1000, 60), book("a", 200, 10)))
        assertEquals("/5000", result.books.single().lastPosition?.startPos)
        assertEquals(60L, result.books.single().lastPosition?.readingTime)
        assertEquals(setOf(ReadingInfoImportField.ReadingTime), result.kept.single().second)
    }

    @Test
    fun booksOnOneSideOnly() {
        val result = keepFurther(listOf(book("a", 10), book(null, 10), book("b")), listOf(book("c", 20), book("b", 30)))
        assertEquals(listOf("a", "b"), result.books.map { it.fileInfo.fingerprint })
        assertEquals("/30", result.books[1].lastPosition?.startPos)
        assertEquals(1, result.unknown.size)
        assertTrue(result.kept.none { it.first.fileInfo.fingerprint == "a" })
    }
}
