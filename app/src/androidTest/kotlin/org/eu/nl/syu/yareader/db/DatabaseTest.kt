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

package org.eu.nl.syu.yareader.db

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The database as the app uses it, with the SQLite of the device. */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: SQLiteDatabase
    private lateinit var books: DBWrapper

    @Before
    fun openEmptyDatabase() {
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
        open()
    }

    private fun open() {
        db = DBOpenHelper(context).writableDatabase
        books = DBWrapper(db, context)
    }

    @After
    fun close() {
        books.close()
        context.deleteDatabase(DBOpenHelper.DATABASE_NAME)
    }

    private fun book(n: Int, path: String = "stream:/files/book$n.epub", change: BookInfo.() -> Unit = {}): BookInfo {
        val file = FileInfo(path).apply {
            // As the app does for these. The constructor takes them for files and makes one slash of two
            if ("://" in path) pathName = path
            fingerprint = "fingerprint$n"
            size = 1000L + n
            modificationTime = TIME
            lastAccessTime = TIME + n
        }
        return BookInfo(file).apply {
            title = "Title $n"
            authors = setOf("Flann O'Brien", "Author $n")
            series = "O'Brien's series"
            seriesNumber = n
            keywords = setOf("o'neil", "Классика")
            genresIds = setOf(1001, 2002)
            unsupportedGenres = setOf("own genre")
            language = "en"
            description = "It's 100% a_b 😀"
            format = DocumentFormat.EPUB
            domVersion = 20200824
            blockRenderingFlags = 0x7FFFFFFF
            rating = 3
            encryption = BookEncryption.entries.first()
            setLastPosition(Bookmark().apply {
                type = Bookmark.TYPE_LAST_POSITION; startPos = "/body/p[$n]"; percent = 1234; timeStamp = TIME; readingTime = 60_000
            })
            addBookmark(Bookmark().apply {
                type = Bookmark.TYPE_COMMENT; startPos = "/body/p[1]"; endPos = "/body/p[2]"; percent = 10; timeStamp = TIME + 1
            })
            change()
        }
    }

    private fun save(vararg list: BookInfo) = list.forEach { assertTrue(books.saveBookInfo(it)) }

    private fun find(n: Int): BookInfo? = books.findBooksByFingerprint("fingerprint$n")?.single()

    private fun titles(list: Collection<BookInfo>?) = list.orEmpty().map { it.title }

    private fun search(text: String, sort: DBService.BookSortType = DBService.BookSortType.SortByTitle) =
        titles(books.searchBooks(text, DBService.BooksSorting(sort)))

    private fun filter(field: DBService.BookFilterType, value: String) =
        titles(books.loadBookList(DBService.BooksSorting(), DBService.BookFilters().apply { add(DBService.BookFilter(field, value)) }))

    private fun count(sql: String): Long = db.rawQuery("SELECT COUNT(*) FROM $sql", null).use { it.moveToFirst(); it.getLong(0) }

    /** Everything in the database, as text. */
    private fun dump(): List<String> {
        val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name", null).use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(0)) }
        }
        return tables.flatMap { table ->
            val columns = db.rawQuery("PRAGMA table_info($table)", null).use { rows -> buildList { while (rows.moveToNext()) add("quote(${rows.getString(1)})") } }
            db.rawQuery("SELECT ${columns.joinToString()} FROM $table", null).use { rows ->
                buildList { while (rows.moveToNext()) add("$table: " + columns.indices.joinToString("|") { rows.getString(it) }) }.sorted()
            }
        }
    }

    // What is kept

    @Test
    fun everyKindOfAddressComesBackAsItWasSaved() {
        for ((n, path) in ADDRESSES.withIndex()) save(book(n, path))
        books.close()
        open()
        for ((n, path) in ADDRESSES.withIndex()) {
            val found = books.findBooksByPathName(book(n, path).fileInfo.pathNameWA!!)?.single()
            assertEquals("Title $n", found?.title)
            // Where java.io.File was involved there is a slash in front, which the app puts up with
            assertEquals(path, found?.fileInfo?.pathNameWA?.let { if (path.startsWith("/")) it else it.removePrefix("/") })
        }
    }

    @Test
    fun savingAnUnchangedBookChangesNoRow() {
        for ((n, path) in ADDRESSES.withIndex()) save(book(n, path))
        val before = dump()
        assertTrue(before.size > ADDRESSES.size)
        for (n in ADDRESSES.indices) save(find(n)!!)
        assertEquals(before, dump())
    }

    @Test
    fun allPartsOfABookAreKept() {
        save(book(1))
        val found = find(1)!!
        val expected = book(1)
        assertEquals(expected.authors, found.authors)
        assertEquals(expected.series, found.series)
        assertEquals(expected.keywords, found.keywords)
        assertEquals(expected.genresIds, found.genresIds)
        assertEquals(expected.unsupportedGenres, found.unsupportedGenres)
        assertEquals(expected.description, found.description)
        assertEquals("/body/p[1]", found.lastPosition?.startPos)
        assertEquals(1, found.bookmarkCount)
    }

    @Test
    fun savingAgainWithoutTheIdKeepsWhatWasRead() {
        save(book(1))
        save(book(1) { rating = 0; setBookmarks(ArrayList()) })
        val found = find(1)!!
        assertEquals(3, found.rating)
        assertEquals("/body/p[1]", found.lastPosition?.startPos)
        assertEquals(1, found.bookmarkCount)
        assertEquals(1, count("book"))
    }

    /** As when a file is added whose book has lost its own. */
    @Test
    fun aBookFoundElsewhereStaysTheSameBook() {
        save(book(1) { title = "My title"; description = null; isFileMissing = true })
        val id = find(1)!!.id
        save(BookInfo(book(1, "/data/books/abc.epub").fileInfo).apply { title = "From the file"; description = "From the file" })
        val found = find(1)!!
        assertEquals(id, found.id)
        assertEquals("/data/books/abc.epub", found.fileInfo.pathNameWA)
        assertFalse(found.isFileMissing)
        assertEquals("My title", found.title)
        assertNull("what was emptied stays empty", found.description)
        assertEquals(setOf(1001, 2002), found.genresIds?.toSet())
        assertEquals(3, found.rating)
        assertEquals(1, found.bookmarkCount)
        assertEquals("/body/p[1]", found.lastPosition?.startPos)
    }

    @Test
    fun readingTheSameFileAgainUndoesNoEdits() {
        save(book(1) { title = "My title"; authors = setOf("Me"); series = "Mine"; genresIds = setOf(1001) })
        for (contents in listOf(1, 2)) {
            val file = book(contents, "stream:/files/book1.epub").fileInfo
            save(BookInfo(file).apply { title = "From the file"; authors = setOf("File"); series = "File"; genresIds = setOf(2002) })
            val found = find(contents)!!
            assertEquals("My title", found.title)
            assertEquals(setOf("Me"), found.authors?.toSet())
            assertEquals("Mine" to 1, found.series to found.seriesNumber)
            assertEquals(setOf(1001), found.genresIds?.toSet())
            assertEquals(1, count("book"))
        }
    }

    // All or nothing

    /** Makes the save of a keyword fail, late in the middle of saving a book. */
    private fun breakKeywords(condition: String = "1") =
        db.execSQL("CREATE TEMP TRIGGER broken BEFORE INSERT ON book_keyword WHEN $condition BEGIN SELECT RAISE(ABORT, 'test'); END")

    private fun repair() = db.execSQL("DROP TRIGGER broken")

    @Test
    fun aBookThatCannotBeSavedLeavesNothingBehind() {
        save(book(1))
        val before = dump().filterNot { it.startsWith("sqlite_sequence") }
        breakKeywords()
        val failing = book(2) { keywords = setOf("new") }
        assertFalse(books.saveBookInfo(failing))
        repair()
        assertEquals(before, dump().filterNot { it.startsWith("sqlite_sequence") })
        assertNull(failing.id)
        assertTrue(failing.allBookmarks.all { it.id == null })
    }

    @Test
    fun namesOfAFailedSaveAreNotRemembered() {
        breakKeywords()
        assertFalse(books.saveBookInfo(book(1)))
        repair()
        // Same author, keywords and series
        save(book(2))
        assertEquals(book(2).authors, find(2)?.authors)
        assertEquals(book(2).keywords, find(2)?.keywords)
        assertEquals(book(2).series, find(2)?.series)
        assertEquals(0, count("pragma_foreign_key_check"))
    }

    @Test
    fun oneBadBookOfAGroupDoesNotStopTheOthers() {
        breakKeywords("(SELECT fingerprint FROM book WHERE _id=NEW.book)='fingerprint2'")
        val group = (1..3).map { book(it) }
        assertEquals(listOf(true, false, true), books.saveBookInfos(group).let { result -> group.map { result[it] } })
        repair()
        assertNotNull(find(1))
        assertNull(find(2))
        assertEquals(book(3).authors, find(3)?.authors)
    }

    @Test
    fun oneBadBookOfABackupDoesNotUndoTheOthers() {
        breakKeywords("(SELECT fingerprint FROM book WHERE _id=NEW.book)='fingerprint2'")
        assertTrue(books.restoreReadingInfo((1..3).map { book(it) }))
        repair()
        assertEquals(book(1).authors, find(1)?.authors)
        assertEquals(book(3).authors, find(3)?.authors)
    }

    // Search and filters

    @Test
    fun searchIgnoresTheCaseOfAllLetters() {
        save(book(1) { title = "Лев Толстой: Война и мир" }, book(2) { title = "Äpfel" }, book(3) { title = "Σοφία" })
        assertEquals(listOf("Лев Толстой: Война и мир"), search("ТОЛСТОЙ"))
        assertEquals(listOf("Лев Толстой: Война и мир"), search("война МИР"))
        assertEquals(listOf("Äpfel"), search("äPFEL"))
        assertEquals(listOf("Σοφία"), search("ΣΟΦΊΑ"))
        assertEquals(emptyList<String>(), search("мир война"))
    }

    @Test
    fun searchFindsTitleAuthorAndSeries() {
        save(book(1), book(2) { authors = null; series = null })
        assertEquals(listOf("Title 1"), search("o'brien"))
        assertEquals(listOf("Title 1"), search("BRIEN'S SER"))
        assertEquals(listOf("Title 1", "Title 2"), search("title"))
        assertEquals(listOf("Title 2", "Title 1"), titles(books.searchBooks("title", DBService.BooksSorting(DBService.BookSortType.SortByTitle, true))))
    }

    @Test
    fun filtersTakeAnyText() {
        save(book(1) { language = "x'y" }, book(2) { authors = setOf("Other"); series = null; keywords = null; language = null })
        assertEquals(listOf("Title 1"), filter(DBService.BookFilterType.FilterAuthor, "O'B"))
        assertEquals(listOf("Title 1"), filter(DBService.BookFilterType.FilterSeries, "O'B"))
        assertEquals(listOf("Title 1"), filter(DBService.BookFilterType.FilterKeyword, "o'n"))
        assertEquals(listOf("Title 1"), filter(DBService.BookFilterType.FilterLanguage, "x'y"))
    }

    @Test
    fun languagesWithoutTheBooksThatHaveNone() {
        save(book(1), book(2) { language = null })
        assertEquals(listOf("en"), books.getHandbook(DBService.HandbookType.HandbookLanguage).map { it.name })
    }

    @Test
    fun aSearchWithAnApostropheIsKeptOnce() {
        for (time in 1L..2L) {
            assertTrue(books.saveTextSearchHistoryItem(DBService.SearchHistoryItem(time, "it's")))
            assertTrue(books.saveDefinitionHistoryItem(DBService.SearchHistoryItem(time, "it's")))
        }
        assertEquals(listOf(2L), books.loadTextSearchHistory(10)?.map { it.timeStamp })
        assertEquals(listOf(2L), books.loadDefinitionHistory(10)?.map { it.timeStamp })
    }

    // Series

    @Test
    fun aSeriesRenamedToAnotherJoinsItAndTakesItsIcon() {
        save(book(1) { series = "One" }, book(2) { series = "Two" })
        assertTrue(books.saveSeriesIcon("One", null, byteArrayOf(1), TIME))
        assertTrue(books.saveSeriesIcon("Two", null, byteArrayOf(2), TIME))
        assertTrue(books.renameSeries("One", "Two"))
        assertEquals(listOf("Two", "Two"), listOf(find(1)?.series, find(2)?.series))
        assertEquals(setOf("Two"), books.loadSeriesIcons()?.keys)
        assertEquals(listOf<Byte>(2), books.loadSeriesPicture("Two")?.toList())
    }

    @Test
    fun aDisbandedSeriesLeavesTheBooks() {
        save(book(1), book(2))
        assertTrue(books.saveSeriesIcon("O'Brien's series", null, byteArrayOf(1), TIME))
        assertTrue(books.disbandSeries("O'Brien's series"))
        assertNull(find(1)?.series)
        assertNull(find(2)?.seriesNumber)
        assertEquals(2, count("book"))
    }

    // The schema

    /** Android deletes a database whose schema its SQLite can't read, and Android 6 has version 3.8.10. */
    @Test
    fun theSchemaUsesNothingThatAndroid6CannotRead() {
        val statements = db.rawQuery("SELECT sql FROM sqlite_master WHERE sql IS NOT NULL", null).use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(0)) }
        }
        assertTrue(statements.isNotEmpty())
        val tooNew = Regex("""\bSTRICT\b|\bGENERATED\b|\bAS\s*\(|\biif\s*\(|\bDO\s+UPDATE\b|\bOVER\s*\(|CREATE (UNIQUE )?INDEX [^(]*\([^)]*\(""", RegexOption.IGNORE_CASE)
        assertEquals(emptyList<String>(), statements.filter { tooNew.containsMatchIn(it) })
        assertEquals(19, db.version)
    }

    private companion object {
        const val TIME = 1_700_000_000_000L

        val ADDRESSES = listOf(
            "stream:/files/book.epub",
            "stream:/files/folder/It's a book.fb2",
            "stream:/files/pack.zip@/inner/book.fb2",
            "/storage/emulated/0/Books/Книга.epub",
            "/storage/emulated/0/Books/pack.zip@/book.fb2",
            "content://com.example/document/primary%3Abook.epub",
            "restored://fingerprint",
        )
    }
}
