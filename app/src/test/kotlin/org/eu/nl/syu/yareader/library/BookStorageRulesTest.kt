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
import java.io.IOException
import org.eu.nl.syu.yareader.library.BookStorage.Target
import org.eu.nl.syu.yareader.models.BookAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The rules for the files of books, with a library folder that has a path. */
class BookStorageRulesTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var library: File
    private lateinit var own: File
    private lateinit var outside: File
    private lateinit var storage: BookStorage

    @Before
    fun prepare() {
        library = temporary.newFolder("library")
        own = temporary.newFolder("own")
        outside = temporary.newFolder("outside")
        storage = BookStorage(own, { PlainFolder(library) })
    }

    private fun write(path: String, text: String = "a book") = File(library, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun device(file: File) = BookAddress(BookAddress.Place.OnDevice(file.path))
    private fun files(folder: File = library) =
        folder.walk().filter { it.isFile }.associate { it.relativeTo(folder).path to it.readText() }.toSortedMap().toMap()

    // --- Adding

    @Test
    fun aBookIsAdded() {
        write("files/Dune.epub", "old")
        val source = File(outside, "source").apply { writeText("new") }
        assertEquals("stream:/files/dune (2).epub", storage.add(source, "dune.epub", Target.Library()).toText())
        assertEquals("stream:/files/a/b/dune.epub", storage.add(source, "dune.epub", Target.Library("a/b")).toText())
        val copies = List(2) { storage.add(source, "0123.epub", Target.Own) }
        assertEquals(listOf("0123.epub", "0123 (2).epub").map { File(own, it).path }, copies.map { it.toText() })
        assertTrue(copies.all(storage::isOwn))
        assertEquals("the source stays", "new", source.readText())
        assertEquals("old", File(library, "files/Dune.epub").readText())
    }

    /** Nobody but the user makes the folder for books: without it, a drive may not be there. */
    @Test
    fun nothingIsAddedWithoutTheFolderForBooks() {
        val source = File(outside, "source").apply { writeText("new") }
        assertThrows(IOException::class.java) { storage.add(source, "book.epub", Target.Library()) }
        assertThrows(IOException::class.java) { BookStorage(own, { null }).add(source, "book.epub", Target.Library()) }
        assertEquals(emptyList<String>(), library.list()!!.toList())
    }

    @Test
    fun whatWasAddedCanBeTakenBack() {
        write("files/book.epub", "old")
        val source = File(outside, "source").apply { writeText("new") }
        storage.undoAdd(storage.add(source, "book.epub", Target.Library()))
        storage.undoAdd(storage.add(source, "book.epub", Target.Own))
        storage.undoAdd(device(source))
        storage.undoAdd(BookAddress.parse("content://com.example/1"))
        assertEquals("and nothing goes to \"removed\"", mapOf("files/book.epub" to "old"), files())
        assertEquals(emptyMap<String, String>(), files(own))
        assertTrue(source.exists())
    }

    // --- Deleting

    @Test
    fun aBookOfTheLibraryGoesToRemoved() {
        write("files/a/book.epub", "one")
        write("files/b/Book.epub", "two")
        write("removed/BOOK.epub", "zero")
        write("beside.epub", "three")
        for (path in listOf("files/a/book.epub", "files/b/Book.epub", "files/beside.epub"))
            assertEquals(path, DeleteResult.DONE, storage.delete(BookAddress.inLibrary(path)))
        val expected = mapOf(
            "removed/BOOK.epub" to "zero", "removed/Book (3).epub" to "two", "removed/beside.epub" to "three", "removed/book (2).epub" to "one",
        )
        assertEquals(expected, files())
        // It is gone already, that is what was wanted
        assertEquals(DeleteResult.DONE, storage.delete(BookAddress.inLibrary("files/a/book.epub")))
        assertEquals(expected, files())
    }

    @Test
    fun withoutAccessNothingIsDeleted() {
        val book = BookAddress.inLibrary("files/book.epub")
        assertEquals("a drive that isn't there", DeleteResult.FAILED, storage.delete(book))
        assertEquals(DeleteResult.FAILED, BookStorage(own, { null }).delete(book))
        assertEquals(DeleteResult.FAILED, BookStorage(own, { PlainFolder(File(library, "gone")) }).delete(book))
        assertEquals(emptyList<String>(), library.list()!!.toList())
    }

    /** "removed" can't be made, because something else has that name. */
    @Test
    fun aBookThatCannotBeMovedStays() {
        write("files/book.epub")
        write("removed", "a file")
        assertEquals(DeleteResult.FAILED, storage.delete(BookAddress.inLibrary("files/book.epub")))
        assertEquals(mapOf("files/book.epub" to "a book", "removed" to "a file"), files())
    }

    @Test
    fun ownCopiesAreReallyDeleted() {
        val copy = File(own, "0123.zip").apply { writeText("a book") }
        repeat(2) { assertEquals(DeleteResult.DONE, storage.delete(device(copy).withEntry("one.fb2"))) }
        assertFalse(copy.exists())
        assertEquals(emptyMap<String, String>(), files())
    }

    @Test
    fun otherFilesAreLeftAlone() {
        val linked = File(outside, "book.epub").apply { writeText("a book") }
        // Similar names, but not the folders of the app
        val similar = File(temporary.newFolder("own2"), "book.epub").apply { writeText("a book") }
        val beside = write("files2/book.epub")
        val tricky = File(own, "../outside/book.epub")
        for (file in listOf(linked, similar, beside, tricky)) assertEquals(file.path, DeleteResult.LEFT_ALONE, storage.delete(device(file)))
        assertTrue(listOf(linked, similar, beside).all { it.exists() })
        assertEquals(DeleteResult.LEFT_ALONE, storage.delete(BookAddress.parse("restored://0123")))
        assertEquals(DeleteResult.LEFT_ALONE, storage.delete(BookAddress.parse("content://com.example/1")))
    }

    /** One file, reached by its path. */
    @Test
    fun aBookOfTheLibraryWithItsPath() {
        val file = write("files/book.epub")
        assertEquals(DeleteResult.DONE, storage.delete(device(file)))
        assertEquals(mapOf("removed/book.epub" to "a book"), files())
    }

    // --- Looking for books

    private fun scan(isStopRequested: () -> Boolean = { false }) = storage.scan(isStopRequested)!!

    @Test
    fun allBooksAreFound() {
        for (path in listOf("files/a/one.epub", "files/two.fb2.zip", "beside.fb2")) write(path)
        for (path in listOf("removed/x.epub", "files/.hidden/x.epub", "files/.x.epub", "files/cover.jpg", "backup/b.fb2", "files/readme.txt")) write(path)
        val scan = scan()
        assertEquals(setOf("files/a/one.epub", "files/two.fb2.zip", "beside.fb2"), scan.books.map { it.path }.toSet())
        assertTrue(scan.isConclusive)
        assertNull(BookStorage(own, { null }).scan())
    }

    /** Each of these must not make any book look missing. */
    @Test
    fun aScanThatSaysNothing() {
        assertFalse("nothing found", scan().isConclusive)
        assertTrue(scan().isComplete)
        assertFalse(BookStorage(own, { PlainFolder(File(library, "gone")) }).scan()!!.run { isConclusive || isComplete })

        write("one.epub")
        write("files/two.epub")
        var folders = 0
        val stopped = scan { folders++ == 1 }
        assertEquals(listOf("one.epub"), stopped.books.map { it.path })
        assertFalse("stopped", stopped.isConclusive)
        assertTrue(stopped.isStopped)

        val locked = write("files/locked/three.epub").parentFile!!
        assumeTrue(locked.setReadable(false) && locked.list() == null)
        val scan = scan()
        locked.setReadable(true)
        assertEquals(2, scan.books.size)
        assertFalse("a folder can't be read", scan.isConclusive || scan.isComplete)
    }

    @Test
    fun linksThatLeadBackAreFollowedOnce() {
        write("files/a/one.epub")
        write("files/b/two.epub")
        for ((link, target) in listOf("files/a/up" to "../..", "files/a/b" to "../b", "files/b/a" to "../a"))
            assumeTrue(ProcessBuilder("ln", "-s", target, File(library, link).path).start().waitFor() == 0)
        assertEquals(listOf("one.epub", "two.epub"), scan().books.map { it.name }.sorted())
    }

    // --- Paths from outside

    @Test
    fun theAddressOfAPath() {
        val file = write("files/a/book.epub")
        assertEquals("stream:/files/a/book.epub", storage.addressOf(file).toText())
        assertEquals("also one that isn't there", "stream:/files/new.epub", storage.addressOf(File(library, "files/new.epub")).toText())
        assertEquals(File(outside, "book.epub").path, storage.addressOf(File(outside, "book.epub")).toText())
        assertEquals("${library.path}2/book.epub", storage.addressOf(File("${library.path}2/book.epub")).toText())
        assertEquals(file.path, BookStorage(own, { null }).addressOf(file).toText())
        val link = File(temporary.root, "sdcard")
        assumeTrue(ProcessBuilder("ln", "-s", library.path, link.path).start().waitFor() == 0)
        assertEquals("stream:/files/a/book.epub", storage.addressOf(File(link, "files/a/book.epub")).toText())
        assertEquals("stream:/files/a/book.epub", BookStorage(own, { PlainFolder(link) }).addressOf(file).toText())
    }
}
