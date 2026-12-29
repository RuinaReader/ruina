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

import java.io.File
import org.eu.nl.syu.yareader.core.AppResources
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PageBackgroundsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val resources = AppResources { name -> name.byteInputStream() }

    @Test
    fun hasThoseOfTheAppAndOfTheUser() {
        val sand = folder.newFile("sand_tiled.PNG").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        folder.newFile("notes.txt")
        folder.newFolder("more.png")
        val backgrounds = PageBackgrounds(folder.root, resources)
        assertEquals(SettingsManager.INTERNAL_BACKGROUNDS.map { it.id } + sand.path, backgrounds.all().map { it.id })
        backgrounds.find(sand.path).let {
            assertEquals("sand_tiled", it.name)
            assertEquals(true, it.tiled)
            assertArrayEquals(byteArrayOf(1, 2, 3), backgrounds.read(it))
        }
        assertEquals("backgrounds/bg_paper2.jpg", backgrounds.read(backgrounds.find("bg_paper2"))?.decodeToString())
    }

    @Test
    fun withoutAPicture() {
        val backgrounds = PageBackgrounds(File(folder.root, "nothing"), resources)
        assertEquals(SettingsManager.INTERNAL_BACKGROUNDS.size, backgrounds.all().size)
        for (id in listOf("", "gone")) assertEquals(SettingsManager.BACKGROUND_NONE, backgrounds.find(id))
        assertNull(backgrounds.read(SettingsManager.BACKGROUND_NONE))
    }
}
