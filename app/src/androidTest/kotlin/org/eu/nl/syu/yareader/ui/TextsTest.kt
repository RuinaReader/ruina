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
package org.eu.nl.syu.yareader.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.resources.genre_names_language
import org.eu.nl.syu.yareader.ui.resources.library_series_books
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class TextsTest {

    private fun <T> inLanguage(language: String, block: () -> T): T {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag(language))
        return try {
            block()
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun theLanguageOfTheAppIsUsed() {
        assertEquals("ru", inLanguage("ru") { textOf(Res.string.genre_names_language) })
        assertEquals("en", inLanguage("en") { textOf(Res.string.genre_names_language) })
        // Others are in English
        assertEquals("en", inLanguage("de") { textOf(Res.string.genre_names_language) })
    }

    @Test
    fun aNumberHasItsForm() {
        assertEquals(listOf("1 книга", "3 книги", "5 книг"), inLanguage("ru") { listOf(1, 3, 5).map { textOf(Res.plurals.library_series_books, it, it) } })
        assertEquals(listOf("1 book", "3 books"), inLanguage("en") { listOf(1, 3).map { textOf(Res.plurals.library_series_books, it, it) } })
    }
}
