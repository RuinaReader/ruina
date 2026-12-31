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

import org.eu.nl.syu.yareader.backup.ReadingHistoryEntry
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudioSeries
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.image.CoverSize
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The library's database, with the SQLite of the platform. */
class LibraryTest {

    private lateinit var db: SqlDatabase
    private lateinit var books: DBWrapper

    @Before
    fun openEmptyDatabase() {
        TestLibrary.delete()
        open()
    }

    private fun open() {
        db = TestLibrary.open()
        books = DBWrapper(db, TestLibrary.platform)
    }

    @After
    fun close() {
        books.close()
        TestLibrary.delete()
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

    private fun search(text: String, sort: BookSortType = BookSortType.SortByTitle) =
        titles(books.searchBooks(text, BooksSorting(sort)))

    private fun filter(field: BookFilterType, value: String) =
        titles(books.loadBookList(BooksSorting(), BookFilters().apply { add(BookFilter(field, value)) }))

    private fun count(sql: String): Long = db.query("SELECT COUNT(*) FROM $sql").use { it.next(); it.long(0) }

    /** Everything in the database, as text. */
    private fun dump(): List<String> {
        val tables = db.query("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").use { rows ->
            buildList { while (rows.next()) add(rows.text(0).orEmpty()) }
        }
        return tables.flatMap { table ->
            val columns = db.query("PRAGMA table_info($table)").use { rows -> buildList { while (rows.next()) add("quote(${rows.text(1)})") } }
            db.query("SELECT ${columns.joinToString()} FROM $table").use { rows ->
                buildList { while (rows.next()) add("$table: " + columns.indices.joinToString("|") { rows.text(it).orEmpty() }) }.sorted()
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
        db.execute("CREATE TEMP TRIGGER broken BEFORE INSERT ON book_keyword WHEN $condition BEGIN SELECT RAISE(ABORT, 'test'); END")

    private fun repair() = db.execute("DROP TRIGGER broken")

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
        assertEquals(listOf("Title 2", "Title 1"), titles(books.searchBooks("title", BooksSorting(BookSortType.SortByTitle, true))))
    }

    /** They stand for any text in SQL. */
    @Test
    fun percentAndUnderscoreAreOrdinaryCharacters() {
        save(book(1) { title = "100% wool"; keywords = setOf("a_b") }, book(2) { title = "100 days"; keywords = setOf("acb") })
        save(book(3) { title = "[1984]*?\\"; keywords = null })
        assertEquals(listOf("100% wool"), search("%"))
        assertEquals(listOf("100% wool"), search("0% w"))
        assertEquals(emptyList<String>(), search("_"))
        for (text in listOf("[1984]", "*", "?", "\\")) assertEquals(text, listOf("[1984]*?\\"), search(text))
        assertEquals(listOf("100% wool"), filter(BookFilterType.FilterKeyword, "a_b"))
        assertEquals(emptyList<String>(), filter(BookFilterType.FilterAuthor, "%"))
        assertEquals(3, search("").size)
    }

    @Test
    fun filtersOfOneKindAddUpAndOthersNarrow() {
        save(book(1) { rating = 1 }, book(2) { language = "de" }, book(3) { rating = 5 })
        val filters = BookFilters().apply {
            add(BookFilter(BookFilterType.FilterRating, "1"))
            add(BookFilter(BookFilterType.FilterRating, "3"))
            add(BookFilter(BookFilterType.FilterAuthor, "brien"))
            add(BookFilter(BookFilterType.FilterLanguage, "en"))
        }
        assertEquals(listOf("Title 1"), titles(books.loadBookList(BooksSorting(), filters)))
        val author = books.getHandbook(HandbookType.HandbookAuthor).getByName("Author 2")!!.id
        assertEquals(listOf("Title 2"), filter(BookFilterType.FilterAuthorId, "$author"))
        assertEquals(3, filter(BookFilterType.FilterGenreId, "1001").size)
        assertEquals(emptyList<String>(), filter(BookFilterType.FilterRating, "x"))
    }

    @Test
    fun filtersTakeAnyText() {
        save(book(1) { language = "x'y" }, book(2) { authors = setOf("Other"); series = null; keywords = null; language = null })
        assertEquals(listOf("Title 1"), filter(BookFilterType.FilterAuthor, "O'B"))
        assertEquals(listOf("Title 1"), filter(BookFilterType.FilterSeries, "O'B"))
        assertEquals(listOf("Title 1"), filter(BookFilterType.FilterKeyword, "o'n"))
        assertEquals(listOf("Title 1"), filter(BookFilterType.FilterLanguage, "x'y"))
    }

    @Test
    fun languagesWithoutTheBooksThatHaveNone() {
        save(book(1), book(2) { language = null })
        assertEquals(listOf("en"), books.getHandbook(HandbookType.HandbookLanguage).map { it.name })
    }

    @Test
    fun aSearchWithAnApostropheIsKeptOnce() {
        for (time in 1L..2L) {
            assertTrue(books.saveTextSearchHistoryItem(SearchHistoryItem(time, "it's")))
            assertTrue(books.saveDefinitionHistoryItem(SearchHistoryItem(time, "it's")))
        }
        assertEquals(listOf(2L), books.loadTextSearchHistory(10)?.map { it.timeStamp })
        assertEquals(listOf(2L), books.loadDefinitionHistory(10)?.map { it.timeStamp })
    }

    // What the platform does

    @Test
    fun descriptionsAreText() {
        val texts = mapOf(
            "<p>One &amp; <b>two</b></p>\n<p>It&#8217;s   <i>three</i></p>" to "One & two\n\nIt\u2019s three",
            "Line<br>next<br/>last" to "Line\nnext\nlast",
            "<div>A</div><div>B</div>" to "A\n\nB",
            "Caf&eacute; &ldquo;x&rdquo;&hellip;" to "Caf\u00e9 \u201cx\u201d\u2026",
            "1 < 2, no HTML" to "1 < 2, no HTML",
        )
        for ((n, html) in texts.keys.withIndex()) {
            save(book(n) { description = html })
            assertEquals(texts[html], find(n)?.description)
        }
    }

    /** Android can't read a row of more than 2 MB. */
    @Test
    fun aBigCoverIsMadeSmaller() {
        save(book(1))
        val book = find(1)!!
        val big = TestLibrary.picture(1600, 2400)
        assertTrue("${big.size}", big.size > 2_000_000)
        assertTrue(books.saveBookCoverData(book, big))
        val stored = books.getBookCoverData(book)!!
        assertTrue("${stored.size}", stored.size < CoverSize.MAX_STORED_SIZE)
        assertEquals("a JPEG", listOf(0xFF, 0xD8), stored.take(2).map { it.toInt() and 0xFF })
        val small = byteArrayOf(1, 2, 3)
        assertTrue(books.saveBookCoverData(book, small))
        assertEquals(small.toList(), books.getBookCoverData(book)?.toList())
        assertFalse("not a picture", books.saveBookCoverData(book, ByteArray(CoverSize.MAX_STORED_SIZE + 1)))
        assertNull(books.getBookCoverData(book))
        assertEquals(0, count("book_cover"))
    }

    /** As when the database of a phone is opened on a computer. */
    @Test
    fun booksOfAnotherDeviceAreMissingUntilTheyAreFound() {
        for ((n, path) in ADDRESSES.withIndex()) save(book(n, path))
        assertEquals(2, books.markBooksOfOtherDevices { it.startsWith("/storage/") })
        assertEquals(0, books.markBooksOfOtherDevices { it.startsWith("/storage/") })
        assertEquals(setOf("Title 3", "Title 4"), titles(books.loadMissingBooks()).toSet())
        assertEquals("/body/p[3]", find(3)?.lastPosition?.startPos)
        assertTrue(books.updateBookPathByFingerprint("fingerprint3", "stream:/files/a.epub", "stream:/files", "a.epub"))
        assertEquals(listOf("Title 4"), titles(books.loadMissingBooks()))
    }

    // Reading and listening

    @Test
    fun readingTimeIsKeptByBook() {
        save(book(1), book(2))
        val (first, second) = listOf(find(1)!!.id!!, find(2)!!.id!!)
        for ((book, start) in listOf(first to 10L, second to 20L, first to 30L))
            assertTrue(books.saveReadingSession(ReadingSession(bookId = book, startTime = start, duration = 5)))
        assertEquals(listOf(30L, 20L, 10L), books.loadGlobalReadingHistory().map { it.startTime })
        assertEquals(listOf(30L, 10L), books.loadBookReadingHistory(first).map { it.startTime })
        assertTrue(books.deleteReadingSessionsByBookAndDay(first, 25, 35))
        assertEquals(listOf(10L), books.loadBookReadingHistory(first).map { it.startTime })
        assertTrue(books.portBookInfo(first, second))
        assertEquals(listOf(20L, 10L), books.loadBookReadingHistory(second).map { it.startTime })
        assertNull(find(1))
    }

    @Test
    fun aSessionGrowsAndKeepsWhatWasReadInIt() {
        save(book(1), book(2))
        val (first, second) = listOf(find(1)!!.id!!, find(2)!!.id!!)
        assertTrue(books.saveReadingSession(ReadingSession(bookId = first, startTime = 10, duration = 30_000)))
        assertTrue(books.saveReadingSession(ReadingSession(bookId = first, startTime = 10, duration = 90_000, words = 250, wordsTime = 60_000)))
        fun ReadingSession.values() = listOf(startTime, duration, words.toLong(), wordsTime)
        assertEquals(listOf(listOf(10L, 90_000L, 250L, 60_000L)), books.loadBookReadingHistory(first).map { it.values() })
        // From another device: one that knows more, and one that knows less
        val entry = ReadingHistoryEntry("fingerprint1", 10, 120_000, 500, 100_000)
        books.restoreReadingInfo(emptyList(), sessions = listOf(entry, entry.copy(duration = 50_000, words = 0, wordsTime = 0)))
        assertEquals(listOf(listOf(10L, 120_000L, 500L, 100_000L)), books.loadBookReadingHistory(first).map { it.values() })
        assertTrue(books.portBookInfo(first, second))
        assertEquals(listOf(500), books.loadBookReadingHistory(second).map { it.words })
        assertTrue(books.deleteReadingSessionsByBookAndDay(second, 0, 20))
        assertTrue(books.saveReadingSession(ReadingSession(bookId = second, startTime = 10, duration = 1)))
        assertEquals("nothing is left of a deleted one", listOf(0), books.loadBookReadingHistory(second).map { it.words })
    }

    @Test
    fun audiobooksComeBackWithChaptersAndProgress() {
        val chapters = listOf(
            AudioChapter(title = "B", fileName = "2.mp3", uri = "uri2", sortOrder = 2, trackNumber = null, durationMs = 20),
            AudioChapter(title = "A", fileName = "1.mp3", uri = "uri1", sortOrder = 1, trackNumber = 1, durationMs = 10),
        )
        val audiobook = AudiobookInfo(
            folderPath = "/a", folderName = "a", title = "It's", chapters = chapters,
            series = AudioSeries(rootPath = "/", name = "s", displayName = "S")
        )
        assertTrue(books.saveAudiobooks(listOf(audiobook)))
        val id = books.loadAudiobooks().single().id!!
        assertTrue(books.saveAudiobookProgress(AudiobookProgress(id, 1, 1234, TIME)))
        books.close()
        open()
        val found = books.loadAudiobookById(id)!!
        assertEquals("It's" to "S", found.title to found.series?.displayName)
        assertEquals(listOf("A" to 1, "B" to null), found.chapters.map { it.title to it.trackNumber })
        assertEquals(1 to 1234L, found.progress?.let { it.chapterIndex to it.positionMs })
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
        val statements = db.query("SELECT sql FROM sqlite_master WHERE sql IS NOT NULL").use { rows ->
            buildList { while (rows.next()) add(rows.text(0).orEmpty()) }
        }
        assertTrue(statements.isNotEmpty())
        val tooNew = Regex("""\bSTRICT\b|\bGENERATED\b|\bAS\s*\(|\biif\s*\(|\bDO\s+UPDATE\b|\bOVER\s*\(|CREATE (UNIQUE )?INDEX [^(]*\([^)]*\(""", RegexOption.IGNORE_CASE)
        assertEquals(emptyList<String>(), statements.filter { tooNew.containsMatchIn(it) })
        assertEquals(19, db.query("PRAGMA user_version").use { it.next(); it.int(0) })
    }

    private fun columns(database: SqlDatabase): Map<String, Set<String>> {
        fun texts(sql: String, column: String) =
            database.query(sql).use { rows -> buildList { while (rows.next()) add(rows.text(rows.column(column)).orEmpty()) } }
        return texts("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'", "name")
            .associateWith { texts("PRAGMA table_info($it)", "name").toSet() }
    }

    @Test
    fun theFirstVersionGetsAllTablesAndColumnsOfToday() {
        val today = columns(db)
        books.close()
        TestLibrary.delete()
        TestLibrary.open(FirstSchema).use { it.execute("INSERT INTO book (filepath, filename, title, format, filesize) VALUES ('/a.epub', 'a.epub', 'Old', 1, 5)") }
        open()
        assertEquals(today, columns(db))
        assertEquals(listOf("Old"), titles(books.loadBookList(BooksSorting(), BookFilters())))
        assertEquals(LibrarySchema.version, db.query("PRAGMA user_version").use { it.next(); it.int(0) })
    }

    /** What is new since the first version is left out. */
    private object FirstSchema : SqlSchema {
        override val version = 1

        private val newColumns = Regex(", (status|rating|packsize|extra|file_missing|encryption|snippet_text) (INTEGER|BLOB|VARCHAR)( DEFAULT 0)?")

        override fun create(database: SqlDatabase) {
            val tables = listOf(
                DBContract.AuthorTable.SQL_CREATE, DBContract.DirectoryTable.SQL_CREATE, DBContract.SeriesTable.SQL_CREATE,
                DBContract.BookTable.SQL_CREATE.dropLast(1).toTypedArray(), DBContract.BookAuthorTable.SQL_CREATE,
                DBContract.BookGenreTable.SQL_CREATE, DBContract.BookmarkTable.SQL_CREATE, DBContract.BookCoverTable.SQL_CREATE,
            )
            for (sql in tables.flatMap { it.toList() }) database.execute(sql.replace(newColumns, ""))
        }

        override fun upgrade(database: SqlDatabase, oldVersion: Int) = Unit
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
