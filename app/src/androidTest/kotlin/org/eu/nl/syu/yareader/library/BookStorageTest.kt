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

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.eu.nl.syu.yareader.engine.EngineInput
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.testfolder.TestFolder
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The same questions to a library folder with a path and to one of Android's document files. */
@RunWith(AndroidJUnit4::class)
class BookStorageTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val documents = TestFolder(context)
    private val files = File(context.cacheDir, "library")
    private val outside = File(context.cacheDir, "outside")
    private val own = context.getDir("books", 0)

    @Before
    fun prepare() {
        documents.make()
        for (folder in listOf(files, outside)) {
            folder.deleteRecursively()
            folder.mkdirs()
        }
    }

    @After
    fun cleanUp() {
        documents.make()
        documents.forget()
        files.deleteRecursively()
        outside.deleteRecursively()
        own.listFiles()?.forEach { it.delete() }
    }

    private fun write(path: String, bytes: ByteArray) {
        documents.write(path, bytes)
        File(files, path).run { parentFile!!.mkdirs(); writeBytes(bytes) }
    }

    private fun onBothFolders(test: (BookStorage) -> Unit) {
        test(BookStorage(own, { PlainFolder(files) }))
        test(context.bookStorage)
    }

    private fun library(path: String) = BookAddress.inLibrary(path)
    private fun device(file: File) = BookAddress(BookAddress.Place.OnDevice(file.path))

    @Test
    fun booksOfTheLibraryFolder() {
        write("files/novels/book.epub", BYTES)
        write("files/deep/er/Книга 1.fb2", BYTES)
        write("beside.epub", BYTES)
        onBothFolders { storage ->
            for (path in listOf("files/novels/book.epub", "files/deep/er/Книга 1.fb2", "beside.epub", "files/beside.epub")) {
                assertEquals(path, FileState.FOUND, storage.find(library(path)))
                val book = (storage.open(library(path)) as OpenResult.Opened).book
                book.use {
                    assertEquals(path.substringAfterLast('/'), it.name)
                    assertArrayEquals(BYTES, it.stream().use { stream -> stream.readBytes() })
                    // Any order, and more than once
                    assertArrayEquals("book".toByteArray(), it.parts().read(2, 4))
                    assertArrayEquals(BYTES, it.parts().read(0, BYTES.size))
                    assertNull(it.parts().read(3, BYTES.size))
                    assertFalse("nothing is copied", it.forEngine() is EngineInput.InMemory)
                }
            }
            for (path in listOf("files/other.epub", "files/novels/other.epub", "files/gone/book.epub", "files/novels", "files")) {
                assertEquals(path, FileState.NOT_THERE, storage.find(library(path)))
                assertEquals(path, OpenResult.NotThere, storage.open(library(path)))
            }
            // Of a book in an archive, the archive is looked for
            assertEquals(FileState.FOUND, storage.find(library("files/novels/book.epub").withEntry("one.fb2")))
        }
    }

    /** As the place of a drive that isn't mounted. */
    @Test
    fun anEmptyFolderSaysNothingAboutItsBooks() = onBothFolders { storage ->
        assertEquals(FileState.NO_ACCESS, storage.find(library("files/book.epub")))
        assertEquals(OpenResult.NoAccess, storage.open(library("files/book.epub")))
    }

    @Test
    fun aFolderThatCannotBeRead() {
        write("files/book.epub", BYTES)
        documents.forbid()
        files.deleteRecursively()
        onBothFolders { storage ->
            assertEquals(FileState.NO_ACCESS, storage.find(library("files/book.epub")))
            assertEquals(OpenResult.NoAccess, storage.open(library("files/book.epub")))
        }
        documents.allow()
        assertEquals(FileState.FOUND, context.bookStorage.find(library("files/book.epub")))
        documents.forget()
        assertEquals(FileState.NO_ACCESS, context.bookStorage.find(library("files/book.epub")))
    }

    @Test
    fun booksInOtherPlaces() {
        val file = File(outside, "book.epub").apply { writeBytes(BYTES) }
        val storage = context.bookStorage
        assertEquals(FileState.FOUND, storage.find(device(file)))
        assertArrayEquals(BYTES, storage.read(device(file)) { it.stream().use { stream -> stream.readBytes() } })
        file.delete()
        assertEquals(FileState.NOT_THERE, storage.find(device(file)))
        assertEquals(OpenResult.NotThere, storage.open(device(file)))
        // The card may have been taken out
        outside.deleteRecursively()
        assertEquals(FileState.NO_ACCESS, storage.find(device(file)))

        // Nobody can take the app's own folder away
        assertEquals(FileState.NOT_THERE, storage.find(device(File(own, "gone/book.epub"))))
        assertEquals(FileState.NOT_THERE, storage.find(BookAddress.parse("restored://0123")))
        assertEquals(FileState.NO_ACCESS, storage.find(BookAddress.parse("content://com.example.nobody/12")))
    }

    @Test
    fun withoutPermissionNothingIsKnown() {
        val file = File(outside, "book.epub")
        val storage = BookStorage(own, { null }, mayLookAt = { false })
        assertEquals(FileState.NO_ACCESS, storage.find(device(file)))
        file.writeBytes(BYTES)
        assertEquals(FileState.FOUND, storage.find(device(file)))
    }

    @Test
    fun aFileFromAnotherApp() {
        documents.write("files/book.epub", BYTES)
        val address = BookAddress.parse(documents.address("files/book.epub"))
        assertTrue(address.place is BookAddress.Place.FromOutside)
        assertEquals(FileState.FOUND, context.bookStorage.find(address))
        assertArrayEquals(BYTES, context.bookStorage.read(address) { it.parts().read(0, BYTES.size) })
        documents.forbid()
        assertEquals(OpenResult.NoAccess, context.bookStorage.open(address))
    }

    private companion object {
        val BYTES = "a book".toByteArray()
    }
}
