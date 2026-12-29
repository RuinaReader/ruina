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

import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What happens if the file at a known place has other contents, or nobody knows it. */
class OpenedBookTest {

    private fun book(fingerprint: String?, percent: Int? = null, position: String = "p$percent") = BookInfo().apply {
        fileInfo.fingerprint = fingerprint
        percent?.let {
            setLastPosition(Bookmark().apply {
                type = Bookmark.TYPE_LAST_POSITION
                startPos = position
                this.percent = it
            })
        }
    }

    private fun isToBeFound(address: String, stored: String?, now: String?) =
        OpenedBook.isToBeFound(BookAddress.parse(address), book(stored), book(now))

    @Test
    fun onlyAChangedFileOfTheLibraryIsLookedFor() {
        assertFalse(isToBeFound("stream:/files/a.epub", "1", "1"))
        assertTrue(isToBeFound("stream:/files/a.epub", "1", "2"))
        assertTrue(isToBeFound("stream:/files/a.zip@/a.fb2", "1", "2"))
        // A linked book, or a copy of the app, stays the book that it is
        assertFalse(isToBeFound("/Books/a.epub", "1", "2"))
        assertFalse(isToBeFound("/Books/a.zip@/a.fb2", "1", "2"))
    }

    @Test
    fun withoutAFingerprintNothingIsKnownToHaveChanged() {
        assertFalse(isToBeFound("stream:/files/a.epub", null, "2"))
        assertFalse(isToBeFound("stream:/files/a.epub", "", "2"))
        assertFalse(isToBeFound("stream:/files/a.epub", "1", null))
    }

    @Test
    fun whatTheLibraryDoesNotKnowIsLookedFor() {
        assertTrue(isToBeFound("content://other/1", "1", "1"))
        assertTrue(OpenedBook.isToBeFound(BookAddress.parse("content://other/1"), null, book("1")))
        assertTrue(OpenedBook.isToBeFound(BookAddress.parse("stream:/files/a.epub"), null, book("1")))
        // It gets an entry with its own path
        assertFalse(OpenedBook.isToBeFound(BookAddress.parse("/Books/a.epub"), null, book("1")))
        // Unless somebody only wants to read it
        assertTrue(OpenedBook.isToBeFound(BookAddress.parse("/Books/a.epub"), null, book("1"), isFromOutside = true))
        assertFalse(OpenedBook.isToBeFound(BookAddress.parse("/Books/a.epub"), book("1"), book("2"), isFromOutside = true))
    }

    @Test
    fun theFirstBookWithAFileIsTakenAtTheFurthestPlace() {
        val lost = book("1", percent = 9000)
        val first = book("1", percent = 1000).apply { title = "First" }
        val second = book("1", percent = 2000)
        val chosen = OpenedBook.choose(listOf(lost, first, second)) { it !== lost }!!
        assertEquals("First", chosen.title)
        assertEquals("p9000", chosen.lastPosition?.startPos)
        // What the library has isn't touched
        assertEquals("p1000", first.lastPosition?.startPos)
    }

    @Test
    fun aPlaceStaysIfNoOtherBookWasRead() {
        val read = book("1", percent = 0, position = "start")
        assertEquals("start", OpenedBook.choose(listOf(read, book("1"))) { true }?.lastPosition?.startPos)
        assertNull(OpenedBook.choose(listOf(read)) { false })
        assertNull(OpenedBook.choose(emptyList()) { true })
    }

    @Test
    fun onlyEmptyDetailsAreFilledIn() {
        val file = BookInfo().apply { authors = hashSetOf("File"); keywords = hashSetOf("sea") }
        val book = BookInfo().apply { authors = hashSetOf("Library") }
        OpenedBook.fillIn(book, file)
        assertEquals(setOf("Library"), book.authors)
        assertEquals(setOf("sea"), book.keywords)
    }
}
