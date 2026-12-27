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
package org.eu.nl.syu.yareader.library

import org.eu.nl.syu.yareader.models.BookInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesDetectorTest {
    private var lastId = 0L

    private fun book(title: String?, author: String? = "Someone", file: String? = null, series: String? = null) = BookInfo().also {
        it.id = ++lastId
        it.title = title
        it.authors = author?.split(";")?.toSet()
        it.fileInfo.fileName = file
        it.series = series
    }

    private fun read(text: String) = SeriesDetector.read(text)?.let { "${it.names.first()}|${it.number}" }

    private fun SeriesSuggestion.numbers() = books.map { it.number }

    @Test
    fun titlesWithANumber() {
        assertEquals("The Apothecary Diaries|7.0", read("The Apothecary Diaries: Volume 7"))
        assertEquals("Dune|2.0", read("Dune Vol. 2"))
        assertEquals("Dune|2.0", read("Dune, Book Two: Something Else"))
        assertEquals("Dune|2.0", read("Dune #2"))
        assertEquals("Dune|4.0", read("Dune - Part IV"))
        assertEquals("Dune|3.0", read("Dune (Volume 3)"))
        assertEquals("Harry Potter|2.0", read("Harry Potter and the Chamber of Secrets (Harry Potter, #2)"))
        assertEquals("Re:ZERO -Starting Life in Another World-|1.0", read("Re:ZERO -Starting Life in Another World-, Vol. 1 (light novel)"))
        assertEquals("Sword Art Online|10.0", read("Sword Art Online 10 (light novel): Alicization Running"))
        assertEquals("Overlord|7.5", read("Overlord v7.5"))
        assertEquals("Ведьмак|3.0", read("Ведьмак. Книга 3"))
        assertEquals("S.T.A.L.K.E.R.|3.0", read("S.T.A.L.K.E.R. Book 3"))
        assertEquals("The Jungle Book|2.0", read("The Jungle Book: Part 2"))
        assertEquals(listOf("The Final Empire: Mistborn", "Mistborn"), SeriesDetector.read("The Final Empire: Mistborn Book One")?.names)
    }

    @Test
    fun titlesWithoutOne() {
        for (title in listOf("Dune", "1984", "The Book I Read", "Volume 3", "Book One", "Catch-22", "The Notebook", "A Part of Me", "2001: A Space Odyssey", "", "#1"))
            assertNull(title, read(title))
        assertNull("numbers of files mean little", SeriesDetector.read("holiday 2", isFile = true))
    }

    @Test
    fun aNumberNeedsANameBeforeIt() {
        assertEquals("Area 51 Files|2.0", read("Area 51 Files, 2"))
        assertEquals("7 Days|3.0", read("7 Days 3"))
        assertNull(read("12 30"))
    }

    /** A file can say anything about its title, and this must not keep the library from being shown. */
    @Test(timeout = 5000)
    fun aTitleWithoutEnd() {
        for (part in listOf("word ", " ", " -", "Vol. ", "1 "))
            assertNull(read("a" + part.repeat(20_000)))
    }

    @Test
    fun aRealSeries() {
        val books = (15 downTo 1).map {
            val authors = listOf("Natsu Hyuuga", "Touko Shino", "Kevin Steinbach")
            book("The Apothecary Diaries: Volume $it", (if (it in 3..5) authors.reversed() else authors).joinToString(";"), "The Apothecary Diaries Vol $it Premium.epub")
        }
        val found = SeriesDetector.find(books + book("Quick Start Guide", "John Schember")).single()
        assertEquals("The Apothecary Diaries", found.name)
        assertEquals((1..15).toList(), found.numbers())
        assertTrue(found.isNew)
    }

    @Test
    fun oneBookIsNoSeries() {
        assertTrue(SeriesDetector.find(listOf(book("Dune, Book 2"), book("Fahrenheit 451"))).isEmpty())
        assertTrue("the same volume twice", SeriesDetector.find(listOf(book("Dune, Book 2"), book("Dune Vol. 2"))).isEmpty())
    }

    @Test
    fun theSameNameByDifferentPeople() {
        assertTrue(SeriesDetector.find(listOf(book("Legends Vol. 1", "A"), book("Legends Vol. 2", "B"))).isEmpty())
        // The last one connects the other two
        assertEquals(1, SeriesDetector.find(listOf(book("Legends Vol. 1", "A"), book("Legends Vol. 2", "B"), book("Legends Vol. 3", "A;B"))).size)
        assertEquals(1, SeriesDetector.find(listOf(book("Dune Vol. 1", "Herbert, Frank"), book("Dune Vol. 2", "Frank Herbert"))).size)
        assertEquals(listOf(1, 2), SeriesDetector.find(listOf(book("Dune Vol. 1", null), book("Dune Vol. 2", "Frank Herbert"))).single().numbers())
    }

    @Test
    fun aSeriesThatIsThereAlready() {
        val old = book("Dune Messiah", "Frank Herbert", series = "DUNE")
        val new = book("Dune, Book 3", "Frank Herbert")
        val found = SeriesDetector.find(listOf(old, new)).single()
        assertEquals("DUNE", found.name)
        assertFalse(found.isNew)
        assertEquals(listOf(new), found.books.map { it.book })
        assertTrue(SeriesDetector.find(listOf(old, book("Dune, Book 3", "Someone Else"))).isEmpty())
    }

    @Test
    fun theNameAfterTheTitleOfEachBook() {
        val found = SeriesDetector.find(listOf(book("The Final Empire: Mistborn Book One"), book("The Well of Ascension: Mistborn Book Two"))).single()
        assertEquals("Mistborn", found.name)
        // But not if the whole title makes sense already
        val stories = listOf("Overlord: Side Story Vol. 1", "Overlord: Side Story Vol. 2").map { book(it) }
        assertEquals("Overlord: Side Story", SeriesDetector.find(stories).single().name)
    }

    @Test
    fun namesOfFilesHelpIfTheTitleDoesNot() {
        val found = SeriesDetector.find(
            listOf(
                book("3078 a5181425a6047e44", null, "Otaku Vampires Love Bite, Volume 1 (Julietta Suzuki) (z-library).epub"),
                book(null, null, "otaku_vampires_love_bite_vol_2.fb2.zip")
            )
        ).single()
        assertEquals("Otaku Vampires Love Bite", found.name)
        assertEquals(listOf(1, 2), found.numbers())
        val withAuthor = listOf("Natsu Hyuuga - Diaries Vol 1.epub", "Natsu Hyuuga - Diaries Vol 2.epub").map { book("x", "Hyuuga, Natsu", it) }
        assertEquals("Diaries", SeriesDetector.find(withAuthor).single().name)
    }

    @Test
    fun numbersThatAreNotWholeAreLeftOut() {
        val found = SeriesDetector.find(listOf(book("Overlord Vol. 8"), book("Overlord Vol. 7.5"), book("Overlord Vol. 7"))).single()
        assertEquals(listOf(7, null, 8), found.numbers())
    }

    @Test
    fun whatTheUserHasDecidedIsNotAskedAgain() {
        val books = listOf(book("Dune Vol. 1"), book("Dune Vol. 2"))
        assertTrue(SeriesDetector.find(books, isOpen = { it !== books[0] }).isEmpty())
        assertTrue(SeriesDetector.find(books, isNameOpen = { it != "dune" }).isEmpty())
    }

    private fun draft(vararg books: BookInfo) = SeriesDetector.draft(books.toList()).let { it.name to books.map { book -> it.numbers[book.id] } }

    @Test
    fun aSeriesOfChosenBooks() {
        assertEquals("Dune" to listOf(2, 1), draft(book("Dune, Book 2"), book("Dune, Book 1", author = "Someone Else")))
        assertEquals("Mistborn" to listOf(1, 2), draft(book("The Final Empire: Mistborn Book One"), book("The Well of Ascension: Mistborn Book Two")))
        assertEquals("nothing in common", null to listOf(null, null), draft(book("Fahrenheit 451"), book("Dune, Book 1")))
        assertEquals(null to listOf(null, null), draft(book("Emma"), book("Persuasion")))
    }

    @Test
    fun aSeriesOfOneBook() {
        assertEquals("Dune" to listOf(1), draft(book("Dune, Book 1")))
        assertEquals("Mistborn" to listOf(1), draft(book("The Final Empire: Mistborn Book One")))
        assertEquals(null to listOf(null), draft(book("Fahrenheit 451")))
        assertEquals(null to listOf(null), draft(book("Dune, Book 1", series = "Something")))
    }

    @Test
    fun aSeriesOfBooksFromOthers() {
        fun numbered(series: String, number: Int?) = book("Some title", series = series).also { it.seriesNumber = number }
        assertEquals("the numbers of most of them are kept", null to listOf(1, 2, null, null),
            draft(numbered("Dune", 1), numbered("Dune", 2), numbered("Foundation", 1), book("Emma")))
        assertEquals("Dune" to listOf(1, null, 3), draft(numbered("Dune", 1), numbered(" Dune ", null), book("Dune, Book 3")))
    }
}
