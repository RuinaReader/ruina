/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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
package org.eu.nl.syu.yareader.sync

import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.PlainFolder
import org.eu.nl.syu.yareader.library.SyncFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SyncStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun onlyStatusFilesAreListed() {
        val store = FileStore(temporary.root)
        assertTrue(store.list().isEmpty())
        store.write("0123456789abcdef.json", "{}".toByteArray())
        val folder = File(temporary.root, SyncFolder.STATUS)
        File(folder, "0123456789abcdef.sync-conflict-20261226-101010-ABCDEFG.json").writeText("{}")
        File(folder, ".syncthing.0123456789abcdef.json.tmp").writeText("{")
        assertEquals(listOf("0123456789abcdef.json"), store.list().map { it.name })
        assertEquals("{}", store.list().single().read())
        assertTrue("nothing half-written may stay behind", folder.list()!!.none { it == ".0123456789abcdef.json.tmp" })
    }

    @Test
    fun aReplacedFileIsComplete() {
        val store = FileStore(temporary.root)
        for (content in listOf("{\"name\":\"a long one\"}", "{}", "{\"name\":\"ж\"}", "")) {
            store.write("0123456789abcdef.json", content.toByteArray())
            assertEquals(content, store.list().single().read())
        }
    }

    @Test
    fun picturesAreListedButAreNoStatusFiles() {
        val store = FileStore(temporary.root)
        val content = byteArrayOf(1, 2, 3)
        val name = PictureName("0123456789abcdef", SeriesIconExchange.hashOf(content))
        store.write("0123456789abcdef.json", "{}".toByteArray())
        store.write(name.toString(), content)
        File(File(temporary.root, SyncFolder.STATUS), name.toString().replace(".jpg", ".sync-conflict-20261226-101010-ABCDEFG.jpg")).writeText("x")
        val picture = store.list().single { !it.isStatus }
        assertEquals(name, PictureName.parse(picture.name))
        assertEquals(content.toList(), picture.readBytes()?.toList())
        assertTrue(store.delete(picture.name))
        assertEquals(listOf("0123456789abcdef.json"), store.list().map { it.name })
    }

    @Test
    fun anExistingBookIsNotOverwritten() {
        val books = temporary.newFolder(SyncFolder.BOOKS)
        val source = temporary.newFile("source.bin").apply { writeText("new") }
        File(books, "Dune.epub").writeText("old")
        val storage = BookStorage(temporary.newFolder("own"), { PlainFolder(temporary.root) })
        assertEquals("stream:/files/Dune (2).epub", storage.add(source, "Dune.epub", BookStorage.Target.Library()).toText())
        assertEquals("old", File(books, "Dune.epub").readText())
        assertEquals("new", File(books, "Dune (2).epub").readText())
    }

    @Test
    fun namesOfMovedBooks() {
        assertEquals("Dune.epub", PrivateBooks.fileName("Dune.epub", "x", listOf("y"), "0820651.epub"))
        assertEquals("Dune - Frank Herbert.epub", PrivateBooks.fileName("1000043517", "Dune", listOf("Frank Herbert"), "0820651.epub"))
        assertEquals("A B.epub", PrivateBooks.fileName(null, "A: \"B\"?", emptyList(), "0820651.epub"))
        assertEquals("0820651.epub", PrivateBooks.fileName(null, null, emptyList(), "0820651.epub"))
        assertEquals("War.fb2.zip", PrivateBooks.fileName("War.fb2", "x", emptyList(), "0820651.fb2.zip"))
        assertTrue(PrivateBooks.fileName(null, "ж".repeat(300), emptyList(), "0820651.epub").toByteArray().size < 200)
    }

    @Test
    fun pathsOfChosenFolders() {
        val primary = File("/storage/emulated/0")
        assertEquals(File("/storage/emulated/0/YAReader"), SyncFolder.pathOfDocument("primary:YAReader", primary))
        assertEquals(primary, SyncFolder.pathOfDocument("primary:", primary))
        assertEquals(File("/storage/1A2B-3C4D/Books/New"), SyncFolder.pathOfDocument("1A2B-3C4D:Books/New", primary))
        assertNull(SyncFolder.pathOfDocument("primary:../x", primary))
        assertNull(SyncFolder.pathOfDocument("nonsense", primary))
    }
}
