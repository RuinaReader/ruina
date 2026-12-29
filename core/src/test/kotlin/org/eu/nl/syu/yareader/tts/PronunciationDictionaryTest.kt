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

package org.eu.nl.syu.yareader.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class PronunciationDictionaryTest {
    private fun read(text: String) = PronunciationDictionary.read(text.reader().buffered())

    @Test
    fun linesHaveAWordAndItsReplacement() {
        val words = read("\uFEFFMr Mister\n\"St. John\" \"Sin jin\"\n^\"No. \" \"Number \"\nMr Master\nbroken\n\nafter the end")
        assertEquals(mapOf("Mr" to "Mister", "St. John" to "Sin jin", "^No. " to "Number "), words)
    }

    @Test
    fun allPlacesAreReplacedButNotWhatWasReplaced() {
        val words = mapOf("a" to "b", "b" to "a")
        assertEquals("ba ba c", PronunciationDictionary.replace("ab ab c", words))
        assertEquals("nothing", PronunciationDictionary.replace("nothing", mapOf("x" to "y")))
        assertEquals("", PronunciationDictionary.replace("", words))
    }

    @Test
    fun someWordsAreOnlyMeantAtTheBeginning() {
        assertEquals("Number 5 and No. 6", PronunciationDictionary.replace("No. 5 and No. 6", mapOf("^No." to "Number")))
    }
}
