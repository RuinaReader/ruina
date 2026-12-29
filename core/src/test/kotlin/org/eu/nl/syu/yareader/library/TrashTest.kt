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

package org.eu.nl.syu.yareader.library

import java.io.File
import java.nio.file.Files
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.settings.MemoryStore
import org.eu.nl.syu.yareader.settings.PropNames
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashTest {
    private val home = Files.createTempDirectory("ruina-trash-test").toFile()
    private val folder = File(home, "library")
    private val book = File(folder, "files/Series/One.epub")
    private val settings = MemoryStore()
    private val list = File(home, "trash.json")
    private var isThere = true
    private val trash = Trash(list, settings)
    private val storage = BookStorage(File(home, "own"), library = { PlainFolder(folder).takeIf { isThere } }, trash = trash)

    init {
        book.parentFile!!.mkdirs()
        book.writeText("one")
    }

    @After
    fun cleanUp() {
        home.deleteRecursively()
    }

    private fun delete() = assertEquals(DeleteResult.DONE, storage.delete(BookAddress.inLibrary("files/Series/One.epub"), "One"))

    @Test
    fun aDeletedBookComesBackToItsPlace() {
        delete()
        assertFalse(book.exists())
        val entry = Trash(list, settings).load().single()
        assertEquals(listOf("One", "Series/One.epub", 3L), listOf(entry.title, entry.path, entry.size))

        assertTrue(trash.restore(entry, storage))
        assertEquals("one", book.readText())
        assertEquals(0, Trash(list, settings).load().size)
    }

    @Test
    fun aBookThatIsThereByNowStays() {
        delete()
        book.writeText("another")
        assertTrue(trash.restore(trash.load().single(), storage))
        assertEquals("another", book.readText())
        assertEquals(setOf("one", "another"), book.parentFile!!.listFiles()!!.map { it.readText() }.toSet())
    }

    @Test
    fun onlyOldBooksAreGoneForGood() {
        delete()
        trash.clean(storage)
        assertEquals(1, trash.load().size)

        list.writeText(list.readText().replace(Regex("\"at\":\\d+"), "\"at\":1"))
        val later = Trash(list, settings)
        settings.change(PropNames.App.TRASH_DAYS to "0")
        later.clean(storage)
        assertEquals(1, later.load().size)

        settings.change(PropNames.App.TRASH_DAYS to "30")
        // As long as nobody can look, it may still be there
        isThere = false
        later.clean(storage)
        assertEquals(1, later.load().size)
        isThere = true
        later.clean(storage)
        assertEquals(0, later.load().size)
        assertFalse(File(folder, "removed/One.epub").exists())
    }
}
