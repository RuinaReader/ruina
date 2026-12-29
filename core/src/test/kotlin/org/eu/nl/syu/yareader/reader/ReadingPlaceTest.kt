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

import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.PositionProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingPlaceTest {
    private val book = BookInfo("/books/one.epub").apply { title = "The book" }
    private val contents = DocumentTOCItem().apply {
        listOf("One" to 0, " Two " to 10).forEach { (title, begin) ->
            addEmptyChild().apply {
                name = title
                page = begin
            }
        }
    }

    private fun describe(place: Bookmark, page: Int, count: Int) = place.also {
        val position = PositionProperties().apply {
            pageNo = page - 1
            pageCount = count
        }
        ReadingPlace.describe(it, position, contents, book, readingTime = 1234, now = 99)
    }

    @Test
    fun findsTheChapter() {
        assertEquals("One", ReadingPlace.chapterAt(5, contents, book))
        assertEquals("Two", ReadingPlace.chapterAt(12, contents, book))
        assertEquals("The book", ReadingPlace.chapterAt(null, contents, book))
        assertEquals("The book", ReadingPlace.chapterAt(5, null, book))
        assertNull(ReadingPlace.chapterAt(5, null, null))
    }

    @Test
    fun contentsIsNotAChapter() {
        assertEquals("Prologue", ReadingPlace.chapterOf(" Prologue ", 5, contents, book))
        for (name in listOf(null, " ", "Contents", "Table of Contents")) assertEquals("One", ReadingPlace.chapterOf(name, 5, contents, book))
    }

    @Test
    fun aPlaceSaysWhereItIs() {
        val place = describe(Bookmark().apply { posText = "It was  a\ndark night"; percent = 4000 }, page = 12, count = 30)
        assertEquals(listOf("12/30", "It was a dark night", "Two"), listOf(place.posText, place.snippetText, place.titleText))
        assertEquals(4000, place.percent)
        assertEquals(listOf(1234L, 99L), listOf(place.readingTime, place.timeStamp))
        assertEquals(Bookmark.TYPE_LAST_POSITION, place.type)
    }

    @Test
    fun aPageNumberIsNoText() = assertEquals("", describe(Bookmark().apply { posText = "3/30" }, page = 3, count = 30).snippetText.orEmpty())

    /** The top of the last page is before the end of the book. */
    @Test
    fun theLastPageIsTheEnd() = assertEquals(10000, describe(Bookmark().apply { percent = 9700 }, page = 30, count = 30).percent)

    @Test
    fun aSnippetIsShort() = assertEquals(240, ReadingPlace.snippet("word ".repeat(100)).length)
}
