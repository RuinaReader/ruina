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
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechLanguageTest {
    private val available = listOf("en-GB", "en-US", "en", "ru", "pt-BR", "pt", "es-419", "cmn", "yue", "nb", "de")

    private fun best(wanted: String) = bestSpeechLanguage(wanted, available)

    @Test
    fun findsWhatBooksWrite() {
        assertEquals("en-US", best("en_us"))
        assertEquals("en", best("en"))
        assertEquals("en", best("en-AU"))
        assertEquals("ru", best("rus"))
        assertEquals("de", best(" DE-at "))
        assertEquals("nb", best("no"))
    }

    @Test
    fun chineseHasOtherNames() {
        assertEquals("cmn", best("zh"))
        assertEquals("cmn", best("zh-CN"))
        assertEquals("cmn", best("zho"))
        assertEquals("yue", best("zh-HK"))
    }

    @Test
    fun anotherCountryIsBetterThanNothing() {
        assertEquals("es-419", best("es-ES"))
        assertNull(best("fi"))
        assertNull(best(""))
        assertNull(best("-"))
    }
}
