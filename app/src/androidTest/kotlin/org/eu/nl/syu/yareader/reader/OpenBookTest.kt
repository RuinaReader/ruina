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

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.DBOpenHelper
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.library.FileState
import org.eu.nl.syu.yareader.library.loadDocument
import org.eu.nl.syu.yareader.library.updateBookInfo
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.testfolder.TestFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Which book of the library it is that the reader opens, also if its file has other contents by now. */
@RunWith(AndroidJUnit4::class)
class OpenBookTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val folder = TestFolder(context)
    private val linked = File(context.filesDir, "linked")
    private val own = context.getDir("books", Context.MODE_PRIVATE)
    private lateinit var database: DBServiceAccessor
    private lateinit var reader: ReaderView
    private var isAnotherBook = false

    @Before
    fun prepare() {
        TestEngine.engine
        folder.make()
        linked.deleteRecursively()
        linked.mkdirs()
        own.listFiles()?.forEach { it.delete() }
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        database = DBServiceAccessor(context as? ContextWrapper ?: ContextWrapper(context))
        removeAll()
        instrumentation.runOnMainSync { reader = ReaderView(context, NoHost.make(context), database) }
    }

    @After
    fun cleanUp() {
        instrumentation.runOnMainSync {
            reader.close()
            reader.recycle()
        }
        await { BackgroundThread.await { } }
        removeAll()
        database.unbind()
        instrumentation.waitForIdleSync()
        folder.make()
        folder.forget()
        linked.deleteRecursively()
        own.listFiles()?.forEach { it.delete() }
    }

    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { withTimeout(30_000) { block() } }

    private fun removeAll() = await { database.awaitRemoveMultipleBookInfo(books()) }

    private fun books(): List<BookInfo> = await { database.awaitBookList(BooksSorting(), BookFilters()) }.toList()

    private fun book(id: Long?) = await { database.awaitFindBooks(BookInfo().apply { this.id = id }) }.single()

    private fun fb2(title: String) = """<?xml version="1.0" encoding="utf-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><author><first-name>Nora</first-name>
        <last-name>Example</last-name></author><book-title>$title</book-title><lang>en</lang></title-info></description>
        <body><section>${"<p>$title and more words</p>".repeat(200)}</section></body></FictionBook>""".toByteArray()

    /** Puts a book into the library that was read up to [percent] and renamed. @param content that the library knows */
    private fun add(address: String, content: ByteArray, title: String, percent: Int = 0): Long {
        val info = BookInfo(address)
        TestEngine.run {
            val document = ReaderEngines.active.createDocument().apply { createDocView() }
            assertTrue(document.loadDocument(content, address, true))
            document.updateBookInfo(info, address)
            document.recycle()
        }
        info.title = title
        if (percent > 0) info.setLastPosition(Bookmark().apply {
            type = Bookmark.TYPE_LAST_POSITION
            startPos = "/FictionBook/body/section/p[${percent / 100}]/text().0"
            this.percent = percent
        })
        assertTrue(await { database.awaitSaveBookInfo(info) })
        return books().single { it.fileInfo.pathNameWA == address }.id!!
    }

    /** @return the book as the reader has it, after everything about it is saved */
    private fun open(address: String, id: Long? = null): BookInfo {
        isAnotherBook = false
        await {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { waiting ->
                    reader.loadBook(
                        BookAddress.parse(address), id, onAnotherBook = { isAnotherBook = true },
                        onDone = { waiting.resume(Unit) }, onFailed = { waiting.resumeWithException(it) },
                    )
                }
            }
            repeat(2) {
                BackgroundThread.await { }
                database.awaitCurrentBook()
            }
        }
        return BookInfo(reader.getBookInfo()!!)
    }

    /** Otherwise the reader would save it once more. */
    private fun closeBook() {
        instrumentation.runOnMainSync { reader.close() }
        await {
            repeat(2) {
                BackgroundThread.await { }
                database.awaitCurrentBook()
            }
        }
    }

    private fun currentBook() = await { database.awaitCurrentBook() }

    @Test
    fun aBookOfTheLibraryFolder() {
        folder.write("files/one.fb2", fb2("One"))
        val id = add("stream:/files/one.fb2", fb2("One"), "My title", percent = 5000)
        val book = open("stream:/files/one.fb2", id)
        assertFalse(isAnotherBook)
        assertEquals(id, book.id)
        assertEquals("My title", book.title)
        assertEquals("stream:/files/one.fb2", book.fileInfo.pathNameWA)
        assertEquals(listOf("stream:/files", "one.fb2"), book(id).fileInfo.run { listOf(dirPath, fileName) })
        assertTrue(book(id).lastPosition!!.startPos!!.contains("p[50]"))
        assertEquals("stream:/files/one.fb2", currentBook())
        assertEquals(1, books().size)
        assertEquals(0, own.list()!!.size)
    }

    /** Sync has put it into the library folder after the page with the book was drawn. */
    @Test
    fun aBookThatWasMovedMeanwhile() {
        folder.write("files/one.fb2", fb2("One"))
        val id = add("stream:/files/one.fb2", fb2("One"), "One")
        assertEquals(id, open(File(own, "0820651.fb2").path, id).id)
        assertEquals("stream:/files/one.fb2", currentBook())
    }

    @Test
    fun aLinkedBookThatHasChangedStaysTheSame() {
        for (place in listOf(linked, own)) {
            val file = File(place, "one.fb2").apply { writeBytes(fb2("Second edition")) }
            val id = add(file.path, fb2("First edition"), "My title", percent = 5000)
            val before = book(id).fileInfo.fingerprint
            assertEquals(id, open(file.path, id).id)
            assertFalse(isAnotherBook)
            book(id).run {
                assertEquals("My title", title)
                assertTrue(lastPosition!!.startPos!!.contains("p[50]"))
                assertNotEquals(before, fileInfo.fingerprint)
                assertEquals(file.length(), fileInfo.size)
            }
            assertEquals(1, books().size)
            closeBook()
            removeAll()
        }
    }

    @Test
    fun aChangedFileOfTheLibraryFolderIsTheBookWithItsContents() {
        folder.write("files/one.fb2", fb2("Two"))
        folder.write("files/two.fb2", fb2("Two"))
        val one = add("stream:/files/one.fb2", fb2("One"), "My one", percent = 3000)
        val two = add("stream:/files/two.fb2", fb2("Two"), "My two", percent = 5000)
        val before = book(one)
        val book = open("stream:/files/one.fb2", one)
        assertTrue(isAnotherBook)
        assertEquals(two, book.id)
        assertEquals("My two", book.title)
        assertEquals("stream:/files/two.fb2", currentBook())
        book(one).run {
            assertEquals("My one", title)
            assertEquals(before.fileInfo.fingerprint, fileInfo.fingerprint)
            assertEquals(before.lastPosition?.startPos, lastPosition?.startPos)
        }
        assertEquals(2, books().size)
        assertEquals(0, own.list()!!.size)
    }

    @Test
    fun aChangedFileOfTheLibraryFolderThatNobodyKnowsIsANewBook() {
        folder.write("files/one.fb2", fb2("Unknown"))
        val one = add("stream:/files/one.fb2", fb2("One"), "My one", percent = 3000)
        val before = book(one)
        val book = open("stream:/files/one.fb2", one)
        assertTrue(isAnotherBook)
        assertEquals("Unknown", book.title)
        val copy = books().single { it.id != one }
        assertEquals(File(own, own.list()!!.single()).path, copy.fileInfo.pathNameWA)
        assertEquals(copy.fileInfo.pathNameWA, currentBook())
        assertEquals(before.fileInfo.fingerprint, book(one).fileInfo.fingerprint)
        assertEquals(before.lastPosition?.startPos, book(one).lastPosition?.startPos)
        // The file of the user stays as it is
        assertEquals(listOf("files/one.fb2"), folder.files())
    }

    @Test
    fun aFileFromAnotherApp() {
        folder.write("files/one.fb2", fb2("One"))
        val address = folder.address("files/one.fb2")
        val id = add("stream:/files/one.fb2", fb2("One"), "My title", percent = 5000)
        assertEquals(id, open(address).id)
        assertEquals("stream:/files/one.fb2", currentBook())
        closeBook()
        removeAll()
        // Now nobody knows it
        assertEquals("One", open(address).title)
        assertEquals(File(own, own.list()!!.single()).path, books().single().fileInfo.pathNameWA)
    }

    @Test
    fun aFileThatIsNotInTheLibraryYet() {
        val file = File(linked, "one.fb2").apply { writeBytes(fb2("One")) }
        open(file.path)
        assertEquals(file.path, books().single().fileInfo.pathNameWA)
        assertEquals(0, own.list()!!.size)
    }

    @Test
    fun withoutAFileNothingChanges() {
        folder.write("files/two.fb2", fb2("Two"))
        val id = add("stream:/files/one.fb2", fb2("One"), "My title", percent = 5000)
        val before = book(id).lastPosition?.startPos
        for (state in listOf(FileState.NOT_THERE, FileState.NO_ACCESS)) {
            if (state == FileState.NO_ACCESS) folder.forbid()
            try {
                open("stream:/files/one.fb2", id)
                fail("there is no file")
            } catch (e: NoFileException) {
                assertEquals(state, e.state)
            }
        }
        folder.allow()
        assertNull(reader.getBookInfo())
        assertEquals(before, book(id).lastPosition?.startPos)
    }

    /**
     * As when the window is closed: the book is still being saved when the view lets everything go.
     *
     * A function of its own, because Android keeps whatever a running function has had in its variables.
     */
    private fun openAndClose(address: String): WeakReference<ReaderView> {
        open(address)
        val closed = WeakReference(reader)
        instrumentation.runOnMainSync {
            reader.close()
            reader.recycle()
            reader = ReaderView(context, NoHost.make(context), database)
        }
        await {
            BackgroundThread.await { }
            database.awaitCurrentBook()
        }
        return closed
    }

    /** Of its own as well: who asks in a loop holds the first one that is still there. */
    private fun areForgotten(references: List<WeakReference<*>>) = references.all { it.get() == null }

    /** What still holds a view after its book is closed, also holds the window with it, for as long as the app runs. */
    @Test
    fun aClosedReaderIsForgotten() {
        val file = File(linked, "one.fb2").apply { writeBytes(fb2("One")) }
        val closed = List(3) { openAndClose(file.path) }
        instrumentation.waitForIdleSync()
        for (i in 1..40) {
            if (areForgotten(closed)) return
            // Each thread still knows what it has done last
            instrumentation.runOnMainSync { }
            await { BackgroundThread.await { } }
            Runtime.getRuntime().gc()
            Runtime.getRuntime().runFinalization()
            Thread.sleep(50)
        }
        fail("${closed.map { it.get() != null }} closed readers are still in memory")
    }

    @Test
    fun aDamagedFile() {
        folder.write("files/one.epub", ByteArray(500) { it.toByte() })
        val id = add("stream:/files/one.epub", fb2("One"), "My title", percent = 5000)
        try {
            open("stream:/files/one.epub", id)
            fail("it isn't a book")
        } catch (_: IOException) {
        }
        assertEquals("My title", book(id).title)
        assertEquals(1, books().size)
    }
}
