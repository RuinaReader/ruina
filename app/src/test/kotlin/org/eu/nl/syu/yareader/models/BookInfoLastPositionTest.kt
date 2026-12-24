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
import org.junit.Test

class BookInfoLastPositionTest {
    private fun position(page: String, percent: Int, time: Long) = Bookmark().apply {
        type = Bookmark.TYPE_LAST_POSITION
        startPos = "/body/p[7]/text().0"
        posText = page
        this.percent = percent
        timeStamp = time
    }

    @Test
    fun samePlaceWithAnotherPageNumberIsStored() {
        val book = BookInfo().apply { setLastPosition(position("42/300", 1400, 1).apply { id = 9 }) }
        book.setLastPosition(position("61/440", 1386, 2))
        assertEquals("61/440", book.lastPosition?.posText)
        assertEquals("the record in the database stays the same", 9L, book.lastPosition?.id)
    }

    @Test
    fun samePositionIsNotStoredAgain() {
        val book = BookInfo().apply { setLastPosition(position("42/300", 1400, 1)) }
        book.setLastPosition(position("42/300", 1400, 2))
        assertEquals(1L, book.lastPosition?.timeStamp)
    }
}
