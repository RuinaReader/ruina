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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteTest {
    @Test
    fun paragraphsKeepTheirLook() {
        val found = Quote.parse("\n Well, \u00031in\u00ADdeed\u00030, he said.\u00034 1\n\u0002* * *\n \nOne\u0001two ")
        assertEquals(listOf("Well, indeed, he said. 1", "* * *", "One\ntwo"), found.map { it.text })
        assertEquals(listOf(false, true, false), found.map { it.isCentered })
        assertEquals(Quote.Part("indeed", isItalic = true), found[0].parts[1])
        assertTrue(found[0].parts.last().isRaised)
        assertTrue(Quote.parse("").isEmpty())
    }

    @Test
    fun firstLinesAreIndentedAsInTheBook() {
        fun indented(text: String) = Quote(Quote.parse(text), null, null, null, null).run { paragraphs.indices.map(::isIndented) }
        assertEquals("from the middle of a paragraph", listOf(false, true), indented("\none\n\u0004two"))
        assertEquals("from its beginning", listOf(true, true), indented("\n\u0004one\n\u0004two"))
        assertEquals("the book indents nothing", listOf(false, true, false, false), indented("\none\ntwo\n\u0002* * *\nthree"))
        assertEquals("after a break", listOf(true, false, false, true), indented("\n\u0004one\n\u0002* * *\ntwo\n\u0004three"))
        assertEquals("alone", listOf(false), indented("\n\u0004one"))
        assertEquals("two", Quote.parse("\n\u0004two").single().text)
    }

    @Test
    fun selectedTextCanBeRead() {
        // Paper, text and accent of bright, sepia, gray, dark and black pages
        for ((paper, ink) in listOf(0xFFFFFF to 0, 0xF4ECD8 to 0x5B4636, 0xC0C0C0 to 0x202020, 0x202020 to 0xB0B0B0, 0 to 0x808080, 0x121212 to 0xFFFFFF))
            for (accent in listOf(0xF0C16C, 0x3355AA, 0xB3261E, 0xFFFFFF, 0)) {
                val tint = SelectionTint.of(paper, ink, accent)
                assertEquals(tint.isLight, paper < ink)
                val before = SelectionTint.contrast(paper, ink)
                val after = SelectionTint.contrast(tint.on(paper), tint.on(ink))
                assertTrue("%06x on %06x with %06x: $before to $after".format(ink, paper, accent), after >= minOf(before * .55f, 6.5f))
                val marked = SelectionTint.plain(paper, ink)
                assertTrue(SelectionTint.contrast(marked, ink) >= before * .4f)
                assertFalse(marked and 0xFFFFFF == paper)
            }
    }
}
