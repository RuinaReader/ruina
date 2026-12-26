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

package org.eu.nl.syu.yareader.ui.screens.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterProgressTest {
    private val book = listOf(entry(1), entry(11), entry(11, level = 2), entry(21), entry(22))

    private fun entry(page: Int, level: Int = 1) = ReaderTocItemUi(page, "Chapter", level)

    @Test
    fun theLastPageOfAChapterIsAllOfIt() {
        assertEquals(.1f, chapterProgress(book, 0, 1, 30)!!, .001f)
        assertEquals(1f, chapterProgress(book, 0, 10, 30)!!, .001f)
        assertEquals("a chapter of one page", 1f, chapterProgress(book, 3, 21, 30)!!, .001f)
    }

    @Test
    fun chaptersThatBeginOnTheSamePageEndWithTheNextOne() {
        assertEquals(.5f, chapterProgress(book, 1, 15, 30)!!, .001f)
        assertEquals(.5f, chapterProgress(book, 2, 15, 30)!!, .001f)
    }

    @Test
    fun theLastChapterEndsWithTheBook() {
        assertEquals(1f, chapterProgress(book, 4, 30, 30)!!, .001f)
        assertNull("not known yet how long the book is", chapterProgress(book, 4, 25, -1))
    }

    @Test
    fun beforeTheFirstChapterThereIsNothing() {
        assertNull(chapterProgress(book, -1, 1, 30))
        assertNull(chapterProgress(emptyList(), -1, 1, 30))
    }
}
