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

package org.eu.nl.syu.yareader.desktop.db

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The results are those of LIKE on Android, except that `%` and `_` are ordinary characters. */
class SearchTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var database: DesktopDatabase

    @Before
    fun open() {
        database = openTestDatabase(File(folder.root, "base.db"))
    }

    @After
    fun close() = database.close()

    private fun find(titles: List<String?>, vararg words: String): List<String?> {
        database.delete("book", "1")
        titles.forEach { database.insert("book", mapOf("title" to it)) }
        val condition = database.contains("title", words.toList())
        return database.texts("SELECT title FROM book WHERE ${condition.sql} ORDER BY _id", *condition.args.toTypedArray())
    }

    @Test
    fun `case is ignored in Russian, German and Greek`() {
        val russian = listOf("Война и мир", "ВОЙНА И МИР", "война", "Ёжик")
        assertEquals(russian.take(3), find(russian, "вОйНа"))
        assertEquals(russian.take(2), find(russian, "Война", "МИР"))
        assertEquals(listOf("Ёжик"), find(russian, "ёЖ"))

        val german = listOf("Äpfel für Müller", "ÄPFEL FÜR MÜLLER", "Apfel", "Straße", "STRAẞE", "Strasse")
        assertEquals(german.take(2), find(german, "äpfel", "müLLer"))
        assertEquals(listOf("Straße", "STRAẞE"), find(german, "straße"))

        val greek = listOf("Οδυσσεύς", "ΟΔΥΣΣΕΎΣ", "οδυσσεύσ", "Ιλιάδα")
        assertEquals(greek.take(3), find(greek, "οδυσσεύς"))
        assertEquals(greek.take(3), find(greek, "ΟΔΥΣΣΕΎΣ"))
    }

    @Test
    fun `Turkish letters stand for themselves`() {
        val titles = listOf("istanbul", "ISTANBUL", "İstanbul", "ıstanbul")
        assertEquals(titles.take(2), find(titles, "istanbul"))
        assertEquals(listOf("İstanbul"), find(titles, "İSTANBUL"))
    }

    @Test
    fun `special characters are ordinary ones`() {
        val special = listOf("'", "\"", "%", "_", "*", "?", "[", "]", "^", "-", "\\", "[a-z]", "[^a]")
        for (text in special) {
            val titles = listOf("x${text}Y", "xaY", null)
            assertEquals(text, titles.take(1), find(titles, "X", text, "y"))
            assertEquals(text, titles.take(1), find(titles, "X${text}y"))
        }
    }

    @Test
    fun `words are found in their order only`() {
        val titles = listOf("one two", "two one", "one")
        assertEquals(listOf("one two"), find(titles, "one", "two"))
        assertEquals(titles, find(titles + null))
    }

    @Test
    fun `letters outside the basic plane and U+0000`() {
        assertEquals(listOf("𐐀 📚"), find(listOf("𐐀 📚", "x"), "𐐨", "📚"))
        assertEquals(listOf("ab"), find(listOf("ab", "x"), "a\u0000b"))
    }
}
