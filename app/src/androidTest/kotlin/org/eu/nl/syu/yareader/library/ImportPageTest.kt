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

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.DBOpenHelper
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder.ErrorStatus
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder.ItemStatus
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.testfolder.TestFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The import page: single files, folders and fonts that the user chooses once. */
@RunWith(AndroidJUnit4::class)
class ImportPageTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val chosen = TestFolder(context)
    private val service = LibraryProcessingAccessor(context)
    private val linked = File(context.filesDir, "linked")
    private val fonts = File(context.filesDir, "fonts")
    private lateinit var database: DBServiceAccessor

    @Before
    fun prepare() {
        TestEngine.engine
        chosen.make()
        chosen.forget() // It is only a folder with books, not the one of the library
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        database = DBServiceAccessor(context as? ContextWrapper ?: ContextWrapper(context))
        cleanFiles()
    }

    @After
    fun cleanUp() {
        cleanFiles()
        service.unbind()
        database.unbind()
        instrumentation.waitForIdleSync()
        chosen.make()
        chosen.forget()
    }

    private fun cleanFiles() {
        await { database.awaitRemoveMultipleBookInfo(books()) }
        linked.deleteRecursively()
        File(fonts, FONT).delete()
        ownCopies().forEach { it.delete() }
    }

    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun books(): List<BookInfo> = await { database.awaitBookList(BooksSorting(), BookFilters()) }.toList()
    private fun ownCopies() = context.getDir("books", Context.MODE_PRIVATE).listFiles().orEmpty().filter { it.isFile }

    /** What the page shows in the end. */
    private fun run(action: (LibraryProcessingBinder) -> Unit): LibraryProcessingBinder.ProcessStatus {
        val done = CountDownLatch(1)
        lateinit var binder: LibraryProcessingBinder
        instrumentation.runOnMainSync {
            service.runWithService(object : LibraryProcessingAccessor.Callback {
                override fun run(it: LibraryProcessingBinder) {
                    binder = it
                    it.registerProgressCallback(object : LibraryProcessingBinder.ProcessingProgressCallback {
                        override fun onStarted() = Unit
                        override fun onItemProcessing(item: String) = Unit
                        override fun onItemProcessed(item: String, status: ItemStatus) = Unit
                        override fun onProgress(percent: Int, addedCount: Int, skippedCount: Int, totalFiles: Int) = Unit
                        override fun onDone() = done.countDown()
                        override fun onError(errorStatus: ErrorStatus) = Unit
                    }, TaskQueues.main)
                    action(it)
                }
            })
        }
        assertTrue("it doesn't end", done.await(60, TimeUnit.SECONDS))
        // Only a moment after the page is told
        repeat(100) { if (binder.isBusy()) Thread.sleep(20) }
        return binder.getProcessStatus()
    }

    @Test
    fun copiesAllBooksOfAFolder() {
        chosen.write("test.epub", TestEngine.asset("books/test.epub"))
        chosen.write("novels/test.fb2", TestEngine.asset("books/test.fb2"))
        chosen.write("novels/again.fb2", TestEngine.asset("books/test.fb2"))
        chosen.write("novels/notes.jpg", ByteArray(10))
        val before = chosen.files()

        val status = run { it.copyFolder(chosen.tree) }
        assertEquals(ErrorStatus.None, status.lastError)
        assertEquals(listOf(4, 2, 2), listOf(status.totalFiles, status.addedCount, status.skippedCount))
        val byName = status.processedItems.mapKeys { it.key.substringAfterLast('/') }
        assertEquals(setOf("test.epub", "test.fb2", "again.fb2", "notes.jpg"), byName.keys)
        assertEquals(listOf(ItemStatus.Ok, ItemStatus.UnsupportedType), listOf(byName["test.epub"], byName["notes.jpg"]))
        assertEquals(setOf(ItemStatus.Ok, ItemStatus.SkippedCopy), setOf(byName["test.fb2"], byName["again.fb2"]))
        assertEquals(2, books().size)
        assertEquals(ownCopies().map { it.path }.toSet(), books().map { (it.fileInfo.address!!.place as BookAddress.Place.OnDevice).path }.toSet())
        assertEquals("the originals stay", before, chosen.files())
    }

    @Test
    fun copiesOneFile() {
        chosen.write("test.epub", TestEngine.asset("books/test.epub"))
        val status = run { it.copyFile(Uri.parse(chosen.address("test.epub"))) }
        assertEquals(mapOf("test.epub" to ItemStatus.Ok), status.processedItems)
        assertEquals(TestEngine.asset("books/test.epub").size.toLong(), ownCopies().single().length())
        // Once more, it is already there
        assertEquals(0, run { it.copyFile(Uri.parse(chosen.address("test.epub"))) }.addedCount)
        assertEquals(1, ownCopies().size)
    }

    @Test
    fun aFolderThatCannotBeReadIsReported() {
        chosen.write("test.epub", TestEngine.asset("books/test.epub"))
        chosen.forbid()
        val status = run { it.copyFolder(chosen.tree) }
        assertEquals(ErrorStatus.NoPermissions, status.lastError)
        assertEquals(0, status.totalFiles)
    }

    @Test
    fun linksAFolderWithoutCopies() {
        val book = File(linked, "novels/test.epub").apply { parentFile!!.mkdirs(); writeBytes(TestEngine.asset("books/test.epub")) }
        val status = run { it.indexFolder(linked.path) }
        assertEquals(ErrorStatus.None, status.lastError)
        assertEquals(listOf(book.path), books().map { (it.fileInfo.address!!.place as BookAddress.Place.OnDevice).path })
        assertTrue(ownCopies().isEmpty())
        assertEquals(ErrorStatus.NoPermissions, run { it.indexFolder(File(linked, "gone").path) }.lastError)
    }

    @Test
    fun copiesFonts() {
        val font = context.assets.list("fonts").orEmpty().first { it.endsWith(".ttf") }
        val bytes = context.assets.open("fonts/$font").use { it.readBytes() }
        chosen.write("deep/$FONT", bytes)
        chosen.write("readme.txt", ByteArray(3))
        val status = run { it.importFonts(chosen.tree) }
        assertEquals(listOf(1, 1), listOf(status.addedCount, status.skippedCount))
        assertEquals(bytes.size.toLong(), File(fonts, FONT).length())
        assertEquals(ItemStatus.SkippedCopy, run { it.importFonts(chosen.tree) }.processedItems.entries.single { FONT in it.key }.value)
    }

    private companion object {
        const val FONT = "import-test.ttf"
    }
}
