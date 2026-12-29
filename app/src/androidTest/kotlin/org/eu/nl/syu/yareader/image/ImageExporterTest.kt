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

package org.eu.nl.syu.yareader.image

import androidx.test.platform.app.InstrumentationRegistry
import org.eu.nl.syu.yareader.testfolder.TestFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pictures of books get into the folder that the user has chosen. */
class ImageExporterTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = TestFolder(context)

    @After
    fun forget() = folder.forget()

    @Test
    fun picturesOfABookAreInOneFolder() {
        folder.make()
        val exporter = ImageExporter(context)
        assertEquals(2, exporter.save(folder.tree, "Dune_7", listOf("map.png" to byteArrayOf(1), "cover.jpg" to byteArrayOf(2))))
        assertEquals(1, exporter.save(folder.tree, "Dune_7", listOf("other.gif" to byteArrayOf(3))))
        assertEquals(listOf("cover.jpg", "map.png", "other.gif").map { "images/Dune_7/$it" }, folder.files())
        folder.forbid()
        assertEquals(0, exporter.save(folder.tree, "Dune_7", listOf("late.png" to byteArrayOf(4))))
    }
}
