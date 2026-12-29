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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Reads the files themselves: Compose's own reader needs Skia, which isn't there on every computer that builds. */
class TextFormatsTest {

    private val place = Regex("%\\d+\\$[sd]")

    /** By name; a plural has one for each quantity. */
    private fun texts(folder: String): Map<String, String> {
        val all = HashMap<String, String>()
        for (file in File("src/commonMain/composeResources/$folder").listFiles { it.extension == "xml" }!!) {
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
            fun elements(tag: String, parent: Element = root) = parent.getElementsByTagName(tag).let { list -> List(list.length) { list.item(it) as Element } }
            for (text in elements("string")) assertEquals(null, all.put(text.getAttribute("name"), text.textContent))
            for (plural in elements("plurals")) for (item in elements("item", plural)) all["${plural.getAttribute("name")} ${item.getAttribute("quantity")}"] = item.textContent
        }
        return all
    }

    private val english = texts("values")
    private val russian = texts("values-ru")

    /** "%s", "%2d" or "%1$.2f" would be shown as they are. */
    @Test
    fun valuesHaveNumberedPlaces() {
        assertTrue(english.size > 500)
        val other = Regex("%(\\d+\\$)?[-,.\\d]*[a-zA-Z]")
        for ((name, text) in english.toList() + russian.toList())
            assertEquals("$name: “$text”", "", other.findAll(text.replace(place, "")).joinToString { it.value })
    }

    @Test
    fun aTranslationHasTheSamePlaces() {
        fun places(text: String) = place.findAll(text).map { it.value }.toSet()
        for ((name, text) in russian) {
            // Russian has more quantities. The singular may be without its number
            val original = english[name] ?: english["${name.substringBefore(' ')} other"] ?: throw AssertionError("$name is only in Russian")
            if (!name.endsWith(" one")) assertEquals(name, places(original), places(text))
        }
    }
}
