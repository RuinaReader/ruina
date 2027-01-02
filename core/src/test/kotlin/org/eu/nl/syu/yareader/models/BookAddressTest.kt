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

package org.eu.nl.syu.yareader.models

import org.eu.nl.syu.yareader.models.BookAddress.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookAddressTest {

    private fun check(text: String, place: Place, entry: String? = null, normal: String = text) {
        val address = BookAddress.parse(text)
        assertEquals(place, address.place)
        assertEquals(entry, address.entryInArchive)
        assertEquals(text, address.toText())
        assertEquals(normal, address.toNormalText())
        val made = BookAddress(place, entry)
        assertEquals(made, address)
        assertEquals(made.hashCode(), address.hashCode())
        assertEquals(normal, made.toText())
    }

    @Test
    fun everyFormOfTheDatabase() {
        check("stream:/files/novels/book.epub", Place.InLibrary("files/novels/book.epub"))
        check("stream:/files/pack.zip@/a/one.fb2", Place.InLibrary("files/pack.zip"), "a/one.fb2")
        check("/Books/book.epub", Place.OnDevice("/Books/book.epub"))
        check("/Books/pack.zip@/one.fb2", Place.OnDevice("/Books/pack.zip"), "one.fb2")
        check("content://com.example/document/primary%3Abook.epub", Place.FromOutside("content://com.example/document/primary%3Abook.epub"))
        check("restored://0123abcd", Place.Nowhere("0123abcd"))
        check("left:12:stream:/files/a/book.epub", Place.Left("12:stream:/files/a/book.epub"))
        check("left:12:stream:/files/pack.zip@/one.fb2", Place.Left("12:stream:/files/pack.zip"), "one.fb2")
        check("", Place.OnDevice(""))
    }

    /** They have to be found in the database by the same text, but are the same book for everybody else. */
    @Test
    fun whatOlderVersionsWroteStaysTheSame() {
        check("/stream:/files/book.epub", Place.InLibrary("files/book.epub"), normal = "stream:/files/book.epub")
        check("/stream:/files/pack.zip@/one.fb2", Place.InLibrary("files/pack.zip"), "one.fb2", "stream:/files/pack.zip@/one.fb2")
        assertEquals(BookAddress.parse("stream:/files/book.epub"), BookAddress.parse("/stream:/files/book.epub"))
        assertEquals("/stream:/files/pack.zip", BookAddress.parse("/stream:/files/pack.zip@/one.fb2").file.toText())
    }

    @Test
    fun namesThatOnlyLookSpecial() {
        check("/Books/me@home.epub", Place.OnDevice("/Books/me@home.epub"))
        check("/Books/stream:/book.epub", Place.OnDevice("/Books/stream:/book.epub"))
        check("/content/book.epub", Place.OnDevice("/content/book.epub"))
        // The first one counts, whatever is in the archive
        check("/Books/pack.zip@/a@/b.fb2", Place.OnDevice("/Books/pack.zip"), "a@/b.fb2")
        check("/Books/pack.zip@/", Place.OnDevice("/Books/pack.zip"), "")
    }

    @Test
    fun filesAndEntries() {
        val archive = BookAddress.inLibrary("files/pack.zip")
        assertTrue(archive.isInLibrary)
        assertEquals("stream:/files/pack.zip", archive.toText())
        val one = archive.withEntry("one.fb2")
        assertEquals("stream:/files/pack.zip@/one.fb2", one.toText())
        assertEquals("stream:/files/pack.zip@/two.fb2", one.withEntry("two.fb2").toText())
        assertEquals(archive, one.file)
        assertNotEquals(archive, one)
        assertNull(archive.entryInArchive)
        assertFalse(BookAddress.parse("/Books/pack.zip").isInLibrary)
        assertFalse("another file can have its path", BookAddress.parse("left:12:stream:/files/pack.zip").isInLibrary)
    }

    @Test
    fun namesOfFiles() {
        fun nameOf(text: String) = BookAddress.parse(text).fileName
        assertEquals("book.epub", nameOf("stream:/files/a/book.epub"))
        assertEquals("100%25.epub", nameOf("/Books/100%25.epub"))
        assertEquals("two.fb2", nameOf("/Books/pack.zip@/one/two.fb2"))
        assertEquals("A+B é.epub", nameOf("content://documents/primary%3ABooks%2FA+B%20%C3%A9.epub"))
        assertEquals("%zz", nameOf("content://documents/%zz"))
        assertEquals("", nameOf("restored://12:34"))
        assertEquals("book.epub", nameOf("left:12:stream:/files/a/book.epub"))
    }

    @Test
    fun theFilesOfTheModel() {
        val file = FileInfo("stream:/files/pack.zip@/a/one.fb2")
        assertEquals(listOf("stream:/files/pack.zip", "a/one.fb2", "one.fb2"), listOf(file.archiveName, file.pathName, file.fileName))
        assertTrue(file.isArchive)
        assertEquals("stream:/files/pack.zip@/a/one.fb2", file.pathNameWA)
        file.address = BookAddress.parse("/stream:/files/book.epub")
        assertEquals("/stream:/files/book.epub", file.pathNameWA)
        assertFalse(file.isArchive)
        assertNull(file.archiveName)
    }
}
