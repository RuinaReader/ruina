/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookInfoSeriesTest {

    private fun book(series: String?, number: Int?, fingerprint: String?, path: String = "/books/a.epub") = BookInfo().apply {
        this.series = series
        seriesNumber = number
        fileInfo.fingerprint = fingerprint
        fileInfo.pathName = path
    }

    @Test
    fun aRenamedSeriesIsNotUndoneByTheFile() {
        val read = book("From the file", 1, "abc")
        read.keepEditsOf(book("Renamed", 2, "abc"))
        assertEquals("Renamed", read.series)
        assertEquals(2, read.seriesNumber)
    }

    @Test
    fun aDisbandedSeriesDoesNotComeBack() {
        val read = book("From the file", 1, "abc")
        read.keepEditsOf(book(null, null, "abc"))
        assertNull(read.series)
        assertNull(read.seriesNumber)
    }

    /** The file was replaced by another, or nobody knows. */
    @Test
    fun anotherFileOnlyAddsWhatIsNotKnown() {
        for (fingerprint in listOf("def", "", null)) {
            val before = if (fingerprint == "def") "abc" else fingerprint
            val read = book("From the file", 1, fingerprint)
            read.keepEditsOf(book("Renamed", 2, before))
            assertEquals("Renamed", read.series)
            assertEquals(2, read.seriesNumber)
            val other = book("From the file", 1, fingerprint)
            other.keepEditsOf(book(null, null, before))
            assertEquals("From the file", other.series)
            assertEquals(1, other.seriesNumber)
        }
    }

    @Test
    fun allDetailsAreKept() {
        val read = book("From the file", 1, "abc").apply {
            title = "From the file"
            keywords = setOf("file")
            genresIds = setOf(1)
            language = "en"
            description = "From the file"
        }
        read.keepEditsOf(book(null, null, "abc").apply {
            title = "My title"
            keywords = setOf("mine")
            genresIds = setOf(2)
            language = "de"
        })
        assertEquals("My title", read.title)
        assertNull(read.series)
        assertEquals(setOf("mine"), read.keywords)
        assertEquals(setOf(2), read.genresIds)
        assertEquals("de", read.language)
        assertNull("what was emptied stays empty", read.description)
    }

    @Test
    fun aBackupWithoutSeriesSaysNothingAboutThem() {
        val read = book("From the file", 1, "abc")
        read.keepEditsOf(book(null, null, "abc", "restored://abc"))
        assertEquals("From the file", read.series)
    }

    @Test
    fun anEditedTitleIsKeptToo() {
        val read = book(null, null, "abc", "/books/moved.epub").apply {
            title = "a_file_name"
            authors = setOf("Unknown")
        }
        read.keepEditsOf(book(null, null, "abc").apply {
            title = "My title"
            authors = setOf("Ann")
        })
        assertEquals("My title", read.title)
        assertEquals(setOf("Ann"), read.authors)
        // A record without them says nothing about them
        read.keepEditsOf(book(null, null, "abc"))
        assertEquals("My title", read.title)
        assertEquals(setOf("Ann"), read.authors)
    }
}
