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

package org.eu.nl.syu.yareader.models

import org.eu.nl.syu.yareader.reader.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookInfoDetailsTest {
    @Test
    fun whatTheUserHasEditedReplacesWhatIsInTheFile() {
        val edited = BookInfo("/books/a.epub").apply {
            title = "Forward"
            authors = setOf("Ann", "Bob")
            series = "Forward"
            seriesNumber = 1
        }
        val fromFile = BookInfo("/books/a.epub").apply {
            title = "Forward (Forward 1)"
            authors = setOf("Ann")
            description = "Removed by the user"
            rating = 4
            fileInfo.size = 1000
            setLastPosition(Bookmark().apply { startPos = "/body/p[7]/text().0" })
        }
        fromFile.copyDetailsFrom(edited)
        assertEquals("Forward", fromFile.title)
        assertEquals(setOf("Ann", "Bob"), fromFile.authors)
        assertEquals("Forward", fromFile.series)
        assertEquals(1, fromFile.seriesNumber)
        assertNull("what was cleared stays empty", fromFile.description)
        // Nothing else changes
        assertEquals(1000L, fromFile.fileInfo.size)
        assertEquals(4, fromFile.rating)
        assertEquals("/body/p[7]/text().0", fromFile.lastPosition?.startPos)
    }
}
