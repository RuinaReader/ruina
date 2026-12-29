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

package org.eu.nl.syu.yareader.sync

import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sync must leave a book alone that is in use, also while it isn't known yet which one that is. */
class HoldTest {

    private fun book(address: String, fingerprint: String, id: Long? = null) = BookInfo().apply {
        this.id = id
        fileInfo.address = BookAddress.parse(address)
        fileInfo.fingerprint = fingerprint
    }

    private val library = book("stream:/files/book.epub", "a")
    private val old = book("/stream:/files/book.epub", "a")
    private val other = book("/Books/pack.zip@/one.fb2", "b")

    private fun hold(address: String) = DeviceSync.Hold(BookAddress.parse(address), isReader = true)

    @Test
    fun onlyTheBookThatIsUsed() {
        val hold = hold("stream:/files/book.epub")
        assertTrue(hold.isOf(library))
        assertTrue(hold.isOf(old))
        assertFalse(hold.isOf(other))
        // Which one of an archive is only known after it has been opened
        assertTrue(hold("/Books/pack.zip@/two.fb2").isOf(other))
    }

    @Test
    fun anyBookUntilItIsKnown() {
        for (hold in listOf(DeviceSync.Hold(null, isReader = true), hold("content://com.example/document/1"))) {
            assertTrue(hold.isOf(library))
            assertTrue(hold.isOf(other))
            hold.becomes(other)
            assertFalse(hold.isOf(library))
            assertTrue(hold.isOf(other))
        }
    }

    @Test
    fun theWholeLibrary() {
        val hold = DeviceSync.Hold(null, isReader = false, isWholeLibrary = true)
        assertTrue(hold.isOf(library))
        assertTrue(hold.isOf(other))
    }

    @Test
    fun aBookThatWasMovedOrChanged() {
        val hold = DeviceSync.Hold(BookAddress.parse("/app/0820651.epub"), isReader = true, bookId = 7)
        // It is in the library folder by now
        assertTrue(hold.isOf(book("stream:/files/book.epub", "a", id = 7)))
        assertFalse(hold.isOf(book("stream:/files/book.epub", "a", id = 8)))
        // The library doesn't know yet that its contents are others
        hold.becomes(book("/app/0820651.epub", "new", id = 7))
        assertTrue(hold.isOf(book("/app/0820651.epub", "a", id = 7)))
        assertFalse(hold.isOf(other))
    }

    @Test
    fun aFileThatIsAnotherBook() {
        val hold = hold("stream:/files/book.epub")
        hold.becomesUnknown()
        assertTrue(hold.isOf(library))
        assertTrue(hold.isOf(other))
        hold.becomes(other)
        assertFalse(hold.isOf(library))
        assertTrue(hold.isOf(other))
    }
}
