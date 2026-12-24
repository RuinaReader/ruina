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

package org.eu.nl.syu.yareader.ui.screens.startup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageQuoteTest {
    @Test
    fun startsWithTheNextSentenceInTheMiddleOfOne() {
        val page = "fabulous value when they were made, for they are centuries old. I saw something like them in Hampton Court, " +
            "but there they were worn and frayed and moth-eaten."
        assertEquals("I saw something like them in Hampton Court, but there they were worn and frayed and moth-eaten.", quoteFrom(page))
    }

    @Test
    fun leavesOutTheHeading() {
        assertEquals("I hastened to obey, but he was gone.", quoteFrom("Chapter 5\nI hastened to obey, but he was gone."))
    }

    @Test
    fun keepsAShortFirstParagraph() {
        assertEquals("Who was he? He stepped aside.", quoteFrom("Who was he?\nHe stepped aside."))
    }

    @Test
    fun keepsAPageThatIsOnlyAHeading() {
        assertEquals("Part Two", quoteFrom("Part Two\n"))
    }

    @Test
    fun endsWithASentence() {
        val sentence = "It was a bright cold day in April, and the clocks were striking. "
        assertEquals((sentence + sentence).trim(), quoteFrom(sentence.repeat(9)))
    }

    @Test
    fun cutsAnEndlessSentenceBetweenWords() {
        val quote = quoteFrom("Word " + "and another word ".repeat(40))
        assertTrue(quote.endsWith("…"))
        assertTrue(quote.length <= 191)
    }

    @Test
    fun hasNothingToSayAboutAnEmptyPage() {
        assertEquals("", quoteFrom(" \n "))
    }
}
