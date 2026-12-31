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

package org.eu.nl.syu.yareader.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.GZIPOutputStream
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.reader.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFileTest {

    private fun read(text: String) = BackupFile.read(ByteArrayInputStream(text.toByteArray()))

    private fun write(contents: BackupContents, options: ReadingInfoExportOptions = ReadingInfoExportOptions()) =
        ByteArrayOutputStream().also { BackupFile.write(it, contents, options) }.toByteArray()

    private val book = BookInfo().apply {
        fileInfo.fingerprint = "abc"
        fileInfo.fileName = "book.epub"
        title = "Title with \"quotes\", ж and 🙂"
        authors = linkedSetOf("One", "Two | Three")
        series = "Series"
        seriesNumber = 0
        language = "ru"
        description = "Two\nlines"
        readingStatus = BookInfo.ReadingStatus.IN_READING
        rating = 4
        setBookmarks(listOf(
            Bookmark().apply {
                type = Bookmark.TYPE_LAST_POSITION
                startPos = "/a.1"
                percent = 4242
                timeStamp = 1_700_000_000_123
                readingTime = 5_000_000_000
                titleText = "Chapter"
                posText = "3/9"
            },
            Bookmark().apply {
                type = Bookmark.TYPE_COMMENT
                startPos = "/a.1"
                endPos = "/a.9"
                snippetText = "text"
                setCommentText("note")
            },
        ))
    }
    private val contents = BackupContents(
        listOf(book), listOf(ReadingHistoryEntry("abc", 1_700_000_000_000, 60_000, 200, 50_000), ReadingHistoryEntry("gone", 1, 1)),
        BackupSettings(mapOf("app.night.mode" to "1", "app.library.filters" to setOf("a", "b")), mapOf("crengine.font.size" to 18.5f)),
        listOf(SeriesIconEntry("Series", 7, listOf("abc"), cover = "abc"), SeriesIconEntry("Other", 8, picture = "AAEC"), SeriesIconEntry("Default", 9)),
    )

    private fun assertSame(expected: BookInfo, actual: BookInfo) {
        assertEquals(expected.fileInfo.fingerprint, actual.fileInfo.fingerprint)
        assertEquals(expected.fileInfo.fileName, actual.fileInfo.fileName)
        assertEquals(listOf(expected.title, expected.authors, expected.series, expected.seriesNumber, expected.language, expected.description),
            listOf(actual.title, actual.authors, actual.series, actual.seriesNumber, actual.language, actual.description))
        assertEquals(expected.readingStatus, actual.readingStatus)
        assertEquals(expected.rating, actual.rating)
        fun marks(book: BookInfo) = book.allBookmarks.map {
            listOf(it.type, it.startPos, it.endPos, it.percent, it.timeStamp, it.readingTime, it.titleText, it.posText, it.snippetText, it.commentText)
        }
        assertEquals(marks(expected), marks(actual))
    }

    @Test
    fun everythingComesBack() {
        for (isCompressed in listOf(true, false)) {
            val back = BackupFile.read(ByteArrayInputStream(write(contents, ReadingInfoExportOptions(compressionEnabled = isCompressed))))
            assertEquals(4, back.version)
            assertSame(book, back.books.single())
            assertEquals(DocumentFormat.EPUB, back.books.single().format)
            assertEquals("only of books in the backup", listOf(contents.sessions[0]), back.sessions)
            assertEquals("1", back.settings!!.values["app.night.mode"])
            assertEquals(setOf("a", "b"), back.settings!!.values["app.library.filters"])
            assertEquals(mapOf("crengine.font.size" to 18.5f), back.settings!!.sizes)
            assertEquals(contents.seriesIcons, back.seriesIcons)
        }
    }

    @Test
    fun onlyWhatWasChosenIsWritten() {
        val history = BackupFile.read(ByteArrayInputStream(write(contents, ReadingInfoExportOptions(bookInformation = false, appSettings = false))))
        assertNull(history.settings)
        assertNull(history.books.single().title)
        assertEquals(4, history.books.single().rating)
        assertTrue(history.seriesIcons.isEmpty())
        val information = BackupFile.read(ByteArrayInputStream(write(contents, ReadingInfoExportOptions(readingHistory = false))))
        assertEquals(0, information.books.single().rating)
        assertTrue(information.sessions.isEmpty())
        assertEquals(3, information.seriesIcons.size)
    }

    // Versions of the past

    private val oldBook = """{"fingerprint":"abc","title":"T","authors":"One| Two","fileName":"b.fb2","status":2,"rating":3,
        "bookmarks":[{"type":0,"percent":100,"startPos":"/x","timeStamp":5,"readingTime":9}]}"""

    @Test
    fun aListOfBooksIsVersion0() {
        val old = read(" [$oldBook]\n")
        assertEquals(0, old.version)
        assertNull(old.settings)
        val book = old.books.single()
        assertEquals(setOf("One", "Two"), book.authors)
        assertEquals("/x", book.lastPosition?.startPos)
        assertNull("not an empty text", book.lastPosition?.endPos)
        assertNull(book.seriesNumber)
    }

    @Test
    fun versions1To3() {
        assertEquals(1, read("""{"books":[$oldBook]}""").version)
        assertEquals(2, read("""{"version":2,"books":[$oldBook],"settings":{"pref_theme":"DARK"}}""").version)
        val json = """{"version":3,"books":[{"fingerprint":"abc","title":"T","authors":["One"],"seriesNumber":2,"unknown":{"a":[1]}}],
            "sessions":[{"fingerprint":"abc","startTime":1,"duration":2},{"startTime":1}],"settings":{"app.night.mode":true,"app.sync.dir":"content://x"}}"""
        val packed = ByteArrayOutputStream().also { out ->
            out.write(ByteBuffer.allocate(12).put("YRBK".toByteArray()).putInt(3).putInt(1).array())
            GZIPOutputStream(out).use { it.write(json.toByteArray()) }
        }.toByteArray()
        val old = BackupFile.read(ByteArrayInputStream(packed))
        assertEquals(3, old.version)
        assertEquals(2, old.books.single().seriesNumber)
        assertEquals(1, old.sessions.size)
        assertEquals("true", old.settings!!.values["app.night.mode"])
        assertTrue(old.seriesIcons.isEmpty())
    }

    @Test
    fun whatIsNoBackupIsSaidToBeNone() {
        for (text in listOf("", "<html>", "{\"books\":", "\"text\"", "YRBK", "[1, 2"))
            assertThrows(text, IOException::class.java) { read(text) }
        assertThrows(IOException::class.java) { BackupFile.read(ByteArrayInputStream(ByteArray(2000)), maxBytes = 1000) }
        // A small file can become a very large one
        val bomb = write(BackupContents(listOf(BookInfo().apply { title = " a".repeat(500_000) })))
        assertTrue(bomb.size < 100_000)
        assertThrows(IOException::class.java) { BackupFile.read(ByteArrayInputStream(bomb), maxBytes = 200_000) }
    }

    @Test
    fun oneDamagedIconDoesNotSpoilTheRest() {
        val file = read("""{"version":4,"books":[],"seriesIcons":[{"name":"A"},{"name":"B","changed":3,"new":1}]}""")
        assertEquals(listOf("B"), file.seriesIcons.map { it.name })
    }
}
