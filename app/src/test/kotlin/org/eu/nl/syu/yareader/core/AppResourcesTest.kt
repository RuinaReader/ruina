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

package org.eu.nl.syu.yareader.core

import java.io.File
import org.eu.nl.syu.yareader.dictionary.HyphenationDict
import org.eu.nl.syu.yareader.dictionary.LanguagesRegistry
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The compiler doesn't notice a wrong name of a file. */
class AppResourcesTest {
    private val folder = File("src/main/assets")
    private val resources = AppResources { File(folder, it).inputStream() }

    private fun check(name: String) = assertTrue(name, resources.read(name)?.isNotEmpty() == true)

    @Test
    fun everyFormatHasItsStyles() = DocumentFormat.entries.forEach { check("css/${it.cssName}") }

    @Test
    fun everyDictionaryHasItsFileAndEveryFileIsUsed() {
        val used = LanguagesRegistry.dictionaries().filter { it.type == HyphenationDict.HYPH_DICT }.map { it.resource!! }
        used.forEach(::check)
        assertEquals(File(folder, "hyph").list()!!.map { "hyph/$it" }.toSet(), used.toSet())
    }

    @Test
    fun everyBackgroundHasItsPicture() = SettingsManager.INTERNAL_BACKGROUNDS.forEach { check(it.resource!!) }

    @Test
    fun aMissingFileIsNull() = assertNull(resources.read("css/none.css"))
}
