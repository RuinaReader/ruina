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
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.eu.nl.syu.yareader.db.DBOpenHelper
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBWrapper
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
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

/** What exists, can be read and is deleted, for all the ways in which the database says where a book is. */
@RunWith(AndroidJUnit4::class)
class BookFilesTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = TestFolder(context)
    private val outside = File(context.cacheDir, "outside")
    private val own = context.getDir("books", Context.MODE_PRIVATE)
    private lateinit var db: SQLiteDatabase
    private lateinit var books: DBWrapper

    @Before
    fun prepare() {
        folder.make()
        outside.deleteRecursively()
        outside.mkdirs()
        own.listFiles()?.forEach { it.delete() }
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        db = DBOpenHelper(context).writableDatabase
        books = DBWrapper(db)
    }

    @After
    fun cleanUp() {
        books.close()
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        folder.make()
        folder.forget()
        outside.deleteRecursively()
        own.listFiles()?.forEach { it.delete() }
    }

    private fun zip(vararg names: String): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            for (name in names) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(BYTES)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    /** Puts a book with this [address] into the database, and takes it out again as the library does. */
    private fun fromLibrary(address: String, folder: String?, name: String): BookInfo {
        val file = FileInfo("").apply {
            this.address = BookAddress.parse(address)
            dirPath = folder
            fileName = name
            fingerprint = "fingerprint"
            size = 5
        }
        assertTrue(books.saveBookInfo(BookInfo(file).apply { title = "Title" }))
        return books.findBooks(BookInfo().apply { fileInfo.fingerprint = "fingerprint" })!!.single()
    }

    private fun row(): List<String?> = db.rawQuery(
        "SELECT b.filepath, d.name, b.filename FROM book b LEFT JOIN directory d ON d._id = b.directory", null,
    ).use {
        assertTrue(it.moveToFirst())
        listOf(it.getString(0), it.getString(1), it.getString(2))
    }

    private fun state(book: BookInfo) = context.bookStorage.find(book.fileInfo.address!!)

    // --- The text of an address

    @Test
    fun whatIsInTheDatabaseStaysTheSame() {
        for ((address, folder, name) in listOf(
            Triple("stream:/files/book.epub", "stream:/files", "book.epub"),
            Triple("stream:/files/novels/book.epub", "stream:/files/novels", "book.epub"),
            Triple("/stream:/files/book.epub", "stream:/files", "book.epub"),
            Triple("stream:/files/pack.zip@/novels/one.fb2", "", "novels/one.fb2"),
            Triple("/storage/emulated/0/Books/book.epub", "/storage/emulated/0/Books", "book.epub"),
            Triple("/storage/emulated/0/Books/pack.zip@/one.fb2", "one.fb2", "one.fb2"),
            Triple("content://com.example.files/document/12", "content:/com.example.files/document", "12"),
            Triple("restored://0123456789abcdef", null, "book.epub"),
        )) {
            db.execSQL("DELETE FROM book")
            val book = fromLibrary(address, folder, name)
            assertEquals(address, book.fileInfo.pathNameWA)
            val before = row()
            assertEquals(address, before[0])
            book.title = "Another title"
            assertTrue(books.saveBookInfo(book))
            assertEquals(before, row())
            assertEquals(address, books.findBooksByPathName(address)?.single()?.fileInfo?.pathNameWA)
        }
    }

    @Test
    fun filesFromAnAddress() {
        fun of(text: String) = FileInfo(text).run { listOf(pathNameWA, dirPath, fileName) }
        assertEquals(listOf("/Books/book.epub", "/Books", "book.epub"), of("/Books/book.epub"))
        assertEquals(listOf("/Books/pack.zip@/a/one.fb2", "a/one.fb2", "one.fb2"), of("/Books/pack.zip@/a/one.fb2"))
        assertEquals(listOf("stream:/files/book.epub", "stream:/files", "book.epub"), of("stream:/files/book.epub"))
        assertEquals(listOf("stream:/files/pack.zip@/one.fb2", "one.fb2", "one.fb2"), of("stream:/files/pack.zip@/one.fb2"))
        assertEquals(listOf("restored://0123", "restored:/", "0123"), of("restored://0123"))
        assertEquals(listOf("/", null, ""), of(""))
    }

    // --- Books of the library folder

    @Test
    fun aBookOfTheLibraryFolder() {
        folder.write("files/novels/book.epub", BYTES)
        val book = fromLibrary("stream:/files/novels/book.epub", "stream:/files/novels", "book.epub")
        assertEquals(FileState.FOUND, state(book))
        val uri = book.fileInfo.getReadableUri(context)!!
        assertArrayEquals(BYTES, context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })

        assertEquals(BookDeleteResult.SUCCESS, book.deleteBookFile(context))
        assertEquals(listOf("removed/book.epub"), folder.files())
        assertArrayEquals(BYTES, folder.read("removed/book.epub"))
        assertEquals(FileState.NOT_THERE, state(book))
        assertNull(book.fileInfo.getReadableUri(context))
        // It is gone already, that is what was wanted
        assertEquals(BookDeleteResult.SUCCESS, book.deleteBookFile(context))
    }

    /** Older versions wrote a slash in front. */
    @Test
    fun aBookWithTheOldAddress() {
        folder.write("files/book.epub", BYTES)
        val book = fromLibrary("/stream:/files/book.epub", "stream:/files", "book.epub")
        assertEquals(FileState.FOUND, state(book))
        assertTrue(book.fileInfo.getReadableUri(context) != null)
        assertEquals(BookDeleteResult.SUCCESS, book.deleteBookFile(context))
        assertEquals(listOf("removed/book.epub"), folder.files())
    }

    /** Listed under "files", although it lies directly in the chosen folder. */
    @Test
    fun aBookBesideTheFolderFiles() {
        folder.write("book.epub", BYTES)
        val book = fromLibrary("stream:/files/book.epub", "stream:/files", "book.epub")
        assertEquals(FileState.FOUND, state(book))
        assertEquals(BookDeleteResult.SUCCESS, book.deleteBookFile(context))
        assertEquals(listOf("removed/book.epub"), folder.files())
    }

    @Test
    fun aBookInAnArchiveOfTheLibraryFolder() {
        folder.write("files/pack.zip", zip("one.fb2", "two.fb2"))
        val book = fromLibrary("stream:/files/pack.zip@/two.fb2", "", "two.fb2")
        assertEquals(FileState.FOUND, state(book))
        assertTrue(book.fileInfo.getReadableUri(context) != null)
        assertEquals(BookDeleteResult.SUCCESS, book.deleteBookFile(context))
        assertEquals(listOf("removed/pack.zip"), folder.files())
    }

    @Test
    fun twoDeletedBooksOfTheSameName() {
        folder.write("files/a/book.epub", BYTES)
        folder.write("files/b/book.epub", OTHER_BYTES)
        for (name in listOf("a", "b")) {
            db.execSQL("DELETE FROM book")
            val book = fromLibrary("stream:/files/$name/book.epub", "stream:/files/$name", "book.epub")
            assertEquals(BookDeleteResult.SUCCESS, book.deleteBookFile(context))
        }
        val removed = folder.files()
        assertEquals(2, removed.size)
        assertEquals(setOf(BYTES.toList(), OTHER_BYTES.toList()), removed.mapTo(HashSet()) { folder.read(it).toList() })
    }

    @Test
    fun nothingIsDeletedWithoutAccessToTheFolder() {
        folder.write("files/book.epub", BYTES)
        val book = fromLibrary("stream:/files/book.epub", "stream:/files", "book.epub")
        folder.forbid()
        assertEquals(FileState.NO_ACCESS, state(book))
        assertNull(book.fileInfo.getReadableUri(context))
        assertEquals(BookDeleteResult.MOVE_FAILED, book.deleteBookFile(context))
        folder.allow()
        assertEquals(FileState.FOUND, state(book))

        folder.forget()
        assertEquals(FileState.NO_ACCESS, state(book))
        assertEquals(BookDeleteResult.MOVE_FAILED, book.deleteBookFile(context))
        folder.allow()
        assertEquals(listOf("files/book.epub"), folder.files())
    }

    // --- Books in other places

    @Test
    fun aBookSomewhereElse() {
        val file = File(outside, "book.epub").apply { writeBytes(BYTES) }
        val book = fromLibrary(file.path, outside.path, "book.epub")
        assertEquals(FileState.FOUND, state(book))
        assertEquals("file:${file.path}", book.fileInfo.getReadableUri(context).toString())
        assertEquals(BookDeleteResult.NOT_SYNC_FILE_SKIPPED, book.deleteBookFile(context))
        assertTrue(file.exists())
        file.delete()
        assertEquals(FileState.NOT_THERE, state(book))
    }

    @Test
    fun aBookInAnArchiveSomewhereElse() {
        val pack = File(outside, "pack.zip").apply { writeBytes(zip("one.fb2", "two.fb2")) }
        val book = fromLibrary("${pack.path}@/two.fb2", "two.fb2", "two.fb2")
        assertEquals(FileState.FOUND, state(book))
        assertEquals(BookDeleteResult.NOT_SYNC_FILE_SKIPPED, book.deleteBookFile(context))
        assertTrue(pack.exists())
        // Only the archive is looked at, not what is in it
        db.execSQL("DELETE FROM book")
        assertEquals(FileState.FOUND, state(fromLibrary("${pack.path}@/three.fb2", "three.fb2", "three.fb2")))
    }

    @Test
    fun theOwnCopyIsReallyDeleted() {
        val file = File(own, "book.epub").apply { writeBytes(BYTES) }
        val book = fromLibrary(file.path, own.path, "book.epub")
        assertEquals(FileState.FOUND, state(book))
        assertEquals(BookDeleteResult.SUCCESS, book.deleteBookFile(context))
        assertFalse(file.exists())
        assertEquals(emptyList<String>(), folder.files())
        assertEquals(BookDeleteResult.SUCCESS, book.deleteBookFile(context))
    }

    @Test
    fun aBookFromABackupHasNoFile() {
        val book = fromLibrary("restored://0123456789abcdef", null, "book.epub")
        assertEquals(FileState.NOT_THERE, state(book))
        assertNull(book.fileInfo.getReadableUri(context))
        assertEquals(BookDeleteResult.NOT_SYNC_FILE_SKIPPED, book.deleteBookFile(context))
    }

    // --- Which books are missing

    @Test
    fun missingBooks() {
        fun isMissing() = books.findBooks(BookInfo().apply { fileInfo.fingerprint = "fingerprint" })!!.single().isFileMissing
        fun update(vararg found: String): Int {
            val all = books.loadBookList(DBService.BooksSorting(), DBService.BookFilters())!!
            return books.recordMissingBooks(findMissingChanges(context.bookStorage, all, found.mapTo(HashSet(), BookAddress::inLibrary)))
        }
        val file = File(outside, "book.epub").apply { writeBytes(BYTES) }

        fromLibrary("stream:/files/book.epub", "stream:/files", "book.epub")
        // The place of a drive that isn't there: nothing is known about the book
        assertEquals(0, update("files/other.epub"))
        folder.write("files/other.epub", BYTES)
        folder.forbid()
        assertEquals(0, update("files/other.epub"))
        folder.allow()
        assertEquals(1, update("files/other.epub"))
        assertTrue(isMissing())
        assertEquals(0, update("files/other.epub"))
        assertEquals(1, update("files/book.epub"))
        assertFalse(isMissing())

        db.execSQL("DELETE FROM book")
        fromLibrary("/stream:/files/book.epub", "stream:/files", "book.epub")
        assertEquals(1, update())
        assertEquals(1, update("files/book.epub"))
        assertFalse(isMissing())

        db.execSQL("DELETE FROM book")
        fromLibrary("stream:/files/pack.zip@/one.fb2", "", "one.fb2")
        assertEquals(0, update("files/pack.zip"))
        assertFalse(isMissing())

        db.execSQL("DELETE FROM book")
        fromLibrary(file.path, outside.path, "book.epub")
        assertEquals(0, update())
        file.delete()
        assertEquals(1, update())
        assertTrue(isMissing())
        file.writeBytes(BYTES)
        assertEquals(1, update())
        assertFalse(isMissing())
        // Its folder is gone too, as with an ejected card: nothing is known about the book
        outside.deleteRecursively()
        assertEquals(0, update())
        assertFalse(isMissing())
    }

    @Test
    fun aBookThatWasMovedMeanwhileIsNotMissing() {
        folder.write("files/other.epub", BYTES)
        val book = fromLibrary("stream:/files/book.epub", "stream:/files", "book.epub")
        val changes = findMissingChanges(context.bookStorage, listOf(book), setOf(BookAddress.inLibrary("files/other.epub")))
        assertEquals(listOf(true), changes.map { it.isMissing })
        assertTrue(books.updateBookPathByFingerprint("fingerprint", "stream:/files/moved.epub", "stream:/files", "moved.epub"))
        assertEquals(0, books.recordMissingBooks(changes))
    }

    private companion object {
        val BYTES = "a book".toByteArray()
        val OTHER_BYTES = "another book".toByteArray()
    }
}
