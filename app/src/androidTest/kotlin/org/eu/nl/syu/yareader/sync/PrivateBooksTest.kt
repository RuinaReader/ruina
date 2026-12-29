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
package org.eu.nl.syu.yareader.sync

import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.DBOpenHelper
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitSetCurrentBook
import org.eu.nl.syu.yareader.library.DecryptedSources
import org.eu.nl.syu.yareader.library.bookStorage
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.testfolder.TestFolder
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The app's own copies on their way to the library folder. No step may lose a book. */
@RunWith(AndroidJUnit4::class)
class PrivateBooksTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val folder = TestFolder(context)
    private val own = context.getDir("books", Context.MODE_PRIVATE)
    private val copy = File(own, "0820651.epub")
    private lateinit var database: DBServiceAccessor

    @Before
    fun prepare() {
        folder.make()
        folder.write("files/Dune.epub", "another one".toByteArray())
        own.listFiles()?.forEach { it.delete() }
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        database = DBServiceAccessor(context as? ContextWrapper ?: ContextWrapper(context))
        removeAll()
        copy.writeBytes(BYTES)
    }

    @After
    fun cleanUp() {
        removeAll()
        database.unbind()
        instrumentation.waitForIdleSync()
        folder.make()
        folder.forget()
        own.listFiles()?.forEach { it.delete() }
    }

    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private fun books(): List<BookInfo> = await { database.awaitBookList(BooksSorting(), BookFilters()) }.toList()

    private fun removeAll() = await { database.awaitRemoveMultipleBookInfo(books()) }

    private fun add(address: String, fingerprint: String) = assertTrue(await {
        database.awaitSaveBookInfo(BookInfo(address).apply {
            title = "Dune"
            fileInfo.fingerprint = fingerprint
        })
    })

    private fun move(isOpen: (BookInfo) -> Boolean = { false }) = await {
        PrivateBooks.move(context.bookStorage, database, isOpen) { from, to -> DecryptedSources.moved(context, from, to) }
    }

    private fun assertNothingHasMoved() {
        assertEquals(copy.path, books().single().fileInfo.pathNameWA)
        assertArrayEquals(BYTES, copy.readBytes())
        assertEquals(listOf("files/Dune.epub"), folder.files())
    }

    @Test
    fun aBookIsMoved() {
        add(copy.path, "1")
        await { database.awaitSetCurrentBook(copy.path) }
        DecryptedSources.record(context, "stream:/files/locked.epub", copy.path)
        move()
        val book = books().single()
        assertEquals("stream:/files/Dune (2).epub", book.fileInfo.pathNameWA)
        assertEquals("Dune (2).epub", book.fileInfo.fileName)
        assertArrayEquals(BYTES, folder.read("files/Dune (2).epub"))
        assertEquals("another one", String(folder.read("files/Dune.epub")))
        assertFalse(copy.exists())
        assertEquals("stream:/files/Dune (2).epub", await { database.awaitCurrentBook() })
        // Its source isn't a new book now
        assertEquals(setOf("stream:/files/locked.epub"), DecryptedSources.stillInLibrary(context, setOf(book.fileInfo.pathNameWA!!)))
    }

    @Test
    fun aBookInUseStays() {
        add(copy.path, "1")
        move { true }
        assertNothingHasMoved()
        // It was opened while it was copied
        var questions = 0
        var isAskedOnMainThread = false
        move {
            questions++
            isAskedOnMainThread = Looper.getMainLooper().isCurrentThread
            questions > 1
        }
        assertEquals(2, questions)
        assertTrue(isAskedOnMainThread)
        assertNothingHasMoved()
    }

    @Test
    fun withoutTheFolderForBooksItStays() {
        add(copy.path, "1")
        folder.empty()
        move()
        assertEquals(copy.path, books().single().fileInfo.pathNameWA)
        assertTrue(copy.exists())
        assertEquals(emptyList<String>(), folder.files())
        folder.forbid()
        move()
        assertTrue(copy.exists())
        folder.allow()
    }

    @Test
    fun twoBooksOfOneArchiveStay() {
        val pack = File(own, "pack.zip").apply { writeBytes(BYTES) }
        add("${pack.path}@/one.fb2", "1")
        add("${pack.path}@/two.fb2", "2")
        move()
        assertEquals(2, books().count { it.fileInfo.pathNameWA!!.startsWith(pack.path) })
        assertTrue(pack.exists())
    }

    private companion object {
        val BYTES = "a book".toByteArray()
    }
}
