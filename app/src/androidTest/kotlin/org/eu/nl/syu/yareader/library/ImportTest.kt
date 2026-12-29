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

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.DBOpenHelper
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitSetCurrentBook
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder.ItemStatus
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.testfolder.TestFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What an import of the library folder does to the library. */
@RunWith(AndroidJUnit4::class)
class ImportTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = TestFolder(context)
    private lateinit var database: DBServiceAccessor

    /** What the last import has said about each file. */
    private val results = sortedMapOf<String, ItemStatus>()

    @Before
    fun prepare() {
        TestEngine.engine
        folder.make()
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        database = DBServiceAccessor(context as? ContextWrapper ?: ContextWrapper(context))
        removeAll()
    }

    @After
    fun cleanUp() {
        removeAll()
        database.unbind()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        folder.make()
        folder.forget()
    }

    private fun removeAll() = await { database.awaitRemoveMultipleBookInfo(books()) }

    /** Not on a thread with a looper, see [SyncFolderImporter]. */
    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }

    private fun books(): List<BookInfo> = await { database.awaitBookList(BooksSorting(), BookFilters()) }.toList()

    private fun paths() = books().map { it.fileInfo.pathNameWA }.sortedBy { it }

    private fun book() = await { database.awaitFindBooks(BookInfo().apply { id = books().single().id }) }.single()

    private fun import(isForced: Boolean = false, stopAfter: Int = Int.MAX_VALUE): SyncFolderImporter.Result {
        results.clear()
        val listener = object : SyncFolderImporter.Listener {
            override fun isStopRequested() = results.size >= stopAfter
            override fun onBooksFound(count: Int) = Unit
            override fun onBookStarted(path: String) = Unit
            override fun onEncryptedBook(path: String, encryption: BookEncryption) = Unit
            override fun onBookFinished(path: String, status: ItemStatus) {
                results[path] = status
            }
        }
        return await { SyncFolderImporter(context, database, isPdfSupported = false).import(folder.tree, isForced, listener) }
    }

    private fun fb2(title: String, text: String = "Text") = """<?xml version="1.0" encoding="utf-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><author><first-name>Nora</first-name>
        <last-name>Example</last-name></author><book-title>$title</book-title><lang>en</lang></title-info></description>
        <body><section><p>$text</p></section></body></FictionBook>""".toByteArray()

    private fun zip(vararg entries: Pair<String, ByteArray>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    /** The book was read, and all its details edited. */
    private fun readAndEdit() {
        val book = book()
        book.title = "My title"
        book.authors = setOf("My author")
        book.series = "My series"
        book.seriesNumber = 3
        book.keywords = setOf("mine")
        book.genresIds = setOf(1001)
        book.language = "de"
        book.description = "My words"
        book.setLastPosition(Bookmark().apply { type = Bookmark.TYPE_LAST_POSITION; startPos = "/body/p[7]"; percent = 4200 })
        assertTrue(await { database.awaitSaveBookInfo(book) })
        await { database.awaitSetCurrentBook(book.fileInfo.pathNameWA!!) }
    }

    private fun assertStillReadAndEdited(path: String) {
        val book = book()
        assertEquals(path, book.fileInfo.pathNameWA)
        assertEquals("My title", book.title)
        assertEquals(setOf("My author"), book.authors?.toSet())
        assertEquals("My series" to 3, book.series to book.seriesNumber)
        assertEquals(setOf("mine"), book.keywords?.toSet())
        assertEquals(setOf(1001), book.genresIds?.toSet())
        assertEquals("de", book.language)
        assertEquals("My words", book.description)
        assertEquals("/body/p[7]", book.lastPosition?.startPos)
        assertFalse(book.isFileMissing)
    }

    @Test
    fun newBooks() {
        folder.write("files/test.epub", TestEngine.asset("books/test.epub"))
        folder.write("files/novels/one.fb2", fb2("One"))
        folder.write("files/two.fb2.zip", zip("inner.fb2" to fb2("Two")))
        folder.write("files/damaged.epub", ByteArray(500) { it.toByte() })
        folder.write("beside.fb2", fb2("Beside the folder files"))
        // None of these is a book of the library
        for (name in listOf("files/pack.zip", "files/picture.jpg", "files/readme.txt", "files/.hidden.fb2", "files/.trash/x.fb2", "removed/gone.fb2", "backup/b.fb2"))
            folder.write(name, fb2("Not a book"))

        val result = import()
        assertTrue(result.isComplete)
        assertEquals(
            mapOf(
                "stream:/beside.fb2" to ItemStatus.Ok, "stream:/files/damaged.epub" to ItemStatus.Failed,
                "stream:/files/novels/one.fb2" to ItemStatus.Ok, "stream:/files/test.epub" to ItemStatus.Ok,
                "stream:/files/two.fb2.zip" to ItemStatus.Ok,
            ),
            results.toMap(),
        )
        val found = books().associateBy { it.fileInfo.pathNameWA }
        assertEquals(
            setOf("stream:/beside.fb2", "stream:/files/novels/one.fb2", "stream:/files/test.epub", "stream:/files/two.fb2.zip@/inner.fb2"),
            found.keys,
        )
        found.getValue("stream:/files/novels/one.fb2").run {
            assertEquals("One", title)
            assertEquals(setOf("Nora Example"), authors?.toSet())
            assertEquals(listOf("stream:/files/novels", "one.fb2"), listOf(fileInfo.dirPath, fileInfo.fileName))
            assertEquals(fb2("One").size.toLong(), fileInfo.size)
            assertFalse(isFileMissing)
        }
    }

    @Test
    fun knownFilesAreNotReadAgain() {
        folder.write("files/one.fb2", fb2("One"))
        import()
        readAndEdit()
        // Not even if they have changed
        folder.write("files/one.fb2", fb2("Changed"), replace = true)
        import()
        assertEquals(mapOf("stream:/files/one.fb2" to ItemStatus.SkippedCopy), results.toMap())
        assertStillReadAndEdited("stream:/files/one.fb2")
    }

    /** The user asks for it, or chooses the folder once more. */
    @Test
    fun readingAllBooksAgainUndoesNoEdits() {
        folder.write("files/one.fb2", fb2("One"))
        import()
        readAndEdit()
        import(isForced = true)
        assertEquals(mapOf("stream:/files/one.fb2" to ItemStatus.Updated), results.toMap())
        assertStillReadAndEdited("stream:/files/one.fb2")

        // Nor if the file has other contents by now
        folder.write("files/one.fb2", fb2("Second edition"), replace = true)
        import(isForced = true)
        assertStillReadAndEdited("stream:/files/one.fb2")
        assertEquals(fb2("Second edition").size.toLong(), book().fileInfo.size)
    }

    @Test
    fun aFileThatWasMovedIsTheSameBook() {
        folder.write("files/one.fb2", fb2("One"))
        import()
        readAndEdit()
        folder.delete("files/one.fb2")
        folder.write("files/read/better name.fb2", fb2("One"))
        import()
        assertEquals(mapOf("stream:/files/read/better name.fb2" to ItemStatus.Updated), results.toMap())
        assertStillReadAndEdited("stream:/files/read/better name.fb2")
        assertEquals("stream:/files/read/better name.fb2", await { database.awaitCurrentBook() })
    }

    @Test
    fun aSecondCopyIsNoSecondBook() {
        folder.write("files/one.fb2", fb2("One"))
        import()
        folder.write("files/copy.fb2", fb2("One"))
        import()
        assertEquals(mapOf("stream:/files/copy.fb2" to ItemStatus.SkippedCopy, "stream:/files/one.fb2" to ItemStatus.SkippedCopy), results.toMap())
        assertEquals(listOf("stream:/files/one.fb2"), paths())
    }

    /** Only the one that the engine opens by itself. */
    @Test
    fun anArchiveWithTwoBooksIsOneBook() {
        folder.write("files/pack.fb2.zip", zip("one.fb2" to fb2("One"), "two.fb2" to fb2("Two")))
        repeat(2) {
            import()
            assertEquals(listOf("stream:/files/pack.fb2.zip@/one.fb2"), paths())
        }
        assertEquals(setOf(ItemStatus.SkippedCopy), results.values.toSet())
    }

    @Test
    fun aBookWhoseFileIsGoneIsMissingUntilItIsBack() {
        folder.write("files/one.fb2", fb2("One"))
        folder.write("files/two.fb2", fb2("Two"))
        import()
        folder.delete("files/one.fb2")
        assertEquals(1, import().missingChanged)
        fun missing() = books().filter { it.isFileMissing }.map { it.title }
        assertEquals(listOf("One"), missing())
        folder.write("files/one.fb2", fb2("One"))
        assertEquals(1, import().missingChanged)
        assertEquals(emptyList<String>(), missing())
        assertEquals(2, books().size)
    }

    /** A folder that can't be read, or in which nothing is, says nothing about the books. */
    @Test
    fun withoutTheFolderNoBookIsMissing() {
        folder.write("files/one.fb2", fb2("One"))
        import()
        folder.forbid()
        assertFalse(import().isComplete)
        assertFalse(book().isFileMissing)
        folder.allow()
        folder.empty()
        assertTrue(import().isComplete)
        assertFalse(book().isFileMissing)
    }

    /** What it hasn't got to can't be told from what is gone. */
    @Test
    fun anImportThatIsStoppedMarksNoBookAsMissing() {
        for (n in 1..3) folder.write("files/book$n.fb2", fb2("Book $n"))
        import()
        folder.delete("files/book3.fb2")
        assertEquals(0, import(stopAfter = 0).missingChanged)
        assertEquals(emptyList<String>(), books().filter { it.isFileMissing }.map { it.title })
        import()
        assertEquals(listOf("Book 3"), books().filter { it.isFileMissing }.map { it.title })
    }

    /** The second one has the contents of the first by now, and is still the second one. */
    @Test
    fun readingAgainMakesNoTwoBooksOfTheSameContents() {
        folder.write("files/one.fb2", fb2("One"))
        folder.write("files/two.fb2", fb2("Two"))
        import()
        val before = books().associate { it.id to (it.title to it.fileInfo.fingerprint) }
        folder.write("files/two.fb2", fb2("One"), replace = true)
        import(isForced = true)
        assertEquals(before, books().associate { it.id to (it.title to it.fileInfo.fingerprint) })
    }

    @Test
    fun anImportThatIsStoppedKeepsWhatItHas() {
        for (n in 1..4) folder.write("files/book$n.fb2", fb2("Book $n"))
        val result = import(stopAfter = 2)
        assertTrue(result.isCanceled)
        assertEquals(2, books().size)
        import()
        assertEquals(4, books().size)
        assertEquals(2, results.values.count { it == ItemStatus.Ok })
    }
}
