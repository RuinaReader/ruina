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

package org.eu.nl.syu.yareader.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.eu.nl.syu.yareader.image.BitmapAllocator
import org.eu.nl.syu.yareader.library.getBookCoverData
import org.eu.nl.syu.yareader.library.loadDocument
import org.eu.nl.syu.yareader.library.updateBookInfo
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Books from files, from memory and from archives, and what is said about their files. */
@RunWith(AndroidJUnit4::class)
class LoadingTest {

    private fun fb2(title: String) = """<?xml version="1.0" encoding="utf-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><book-title>$title</book-title>
        <lang>en</lang></title-info></description><body><section><p>Text of $title</p></section></body></FictionBook>""".toByteArray()

    private fun zip(vararg entries: Pair<String, ByteArray>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun <T> withDocument(block: (EngineDocument) -> T): T = TestEngine.run {
        val document = ReaderEngines.active.createDocument()
        document.createDocView()
        document.setDocViewCallback(TestEngine.Callback())
        document.resize(1080, 1920)
        try {
            block(document)
        } finally {
            document.recycle()
        }
    }

    private fun EngineDocument.info(address: String) = BookInfo().also { updateBookInfo(it, address) }

    @Test
    fun aFileAndTheSameInMemoryAreOneBook() = withDocument { document ->
        val file = TestEngine.book("test.epub")
        assertTrue(document.loadDocument(file.path))
        val fromFile = document.info(file.path)
        assertTrue(document.loadDocument(file.readBytes(), "stream:/files/test.epub"))
        val fromMemory = document.info("stream:/files/test.epub")
        assertEquals(fromFile.fileInfo.fingerprint, fromMemory.fileInfo.fingerprint)
        assertEquals(fromFile.title, fromMemory.title)
        assertEquals(file.length(), fromFile.fileInfo.size)
        assertEquals(DocumentFormat.EPUB, fromFile.format)
        fromFile.fileInfo.run {
            assertEquals(listOf(file.path, file.parent, "test.epub", null), listOf(pathName, dirPath, fileName, archiveName))
            assertFalse(isArchive)
        }
        fromMemory.fileInfo.run {
            assertEquals(listOf("stream:/files/test.epub", "stream:/files", "test.epub"), listOf(pathNameWA, dirPath, fileName))
        }
    }

    @Test
    fun theWantedBookOfAnArchiveIsOpened() = withDocument { document ->
        val epub = TestEngine.asset("books/test.epub")
        val file = TestEngine.file("pack.zip", zip("notes.nfo" to ByteArray(9), "one.fb2" to fb2("One"), "in/two.fb2" to fb2("Two"), "in/three.epub" to epub))
        fun open(entry: String): BookInfo? {
            val address = "${file.path}@/$entry"
            return if (document.loadDocument(address, true)) document.info(address) else null
        }
        for ((entry, title) in listOf("one.fb2" to "One", "in/two.fb2" to "Two")) {
            val info = open(entry)!!
            assertEquals(title, info.title)
            info.fileInfo.run {
                assertTrue(isArchive)
                assertEquals("${file.path}@/$entry", pathNameWA)
                assertEquals(listOf(entry, "", file.path), listOf(fileName, dirPath, archiveName))
                assertEquals(listOf(fb2(title).size.toLong(), file.length()), listOf(size, arcSize))
                assertTrue(packSize in 1 until size)
            }
        }
        // An archive in an archive; the checksum is that of the book
        assertTrue(document.loadDocument(epub, "x.epub", true))
        val fingerprint = document.info("x.epub").fileInfo.fingerprint
        assertEquals(fingerprint, open("in/three.epub")!!.fileInfo.fingerprint)
        assertNull(open("none.fb2"))
        assertNull(open("in"))
    }

    @Test
    fun withoutAWishTheFirstBookOfAnArchiveIsOpened() = withDocument { document ->
        val data = zip("a.nfo" to ByteArray(9), "one.fb2" to fb2("One"), "two.fb2" to fb2("Two"))
        assertTrue(document.loadDocument(data, "stream:/files/pack.zip", true))
        assertEquals("stream:/files/pack.zip@/one.fb2", document.info("stream:/files/pack.zip").fileInfo.pathNameWA)
        // As a library book in an archive is addressed
        assertTrue(document.loadDocument(data, "stream:/files/pack.zip@/one.fb2", true))
        assertEquals("stream:/files/pack.zip@/one.fb2", document.info("stream:/files/pack.zip@/one.fb2").fileInfo.pathNameWA)
    }

    @Test
    fun aPageOfTheWebKeepsThePictureBesideIt() = withDocument { document ->
        val png = TestEngine.asset("books/dot.png")
        TestEngine.file("dot.png", png)
        val page = TestEngine.file("page.html", "<html><head><title>Page</title></head><body><img src='dot.png'/></body></html>".toByteArray())
        assertTrue(document.loadDocument(page.path))
        document.requestRender()
        val picture = (0 until 1000 step 10).firstNotNullOfOrNull { document.getEmbeddedImage(540, it, BitmapAllocator()) }
        assertEquals(64, picture?.width)
        // The name is another one: then nothing beside it belongs to it
        assertTrue(document.loadDocument(EngineInput.OnDisk(page), "other.html"))
    }

    @Test
    fun whatIsNotABookIsNotOpened() = withDocument { document ->
        assertFalse(document.loadDocument("/nowhere/book.epub", true))
        assertFalse(document.loadDocument("/nowhere/pack.zip@/book.epub", true))
        assertFalse(document.loadDocument(zip("a.nfo" to ByteArray(9)), "pack.zip", true))
        assertFalse(document.loadDocument(ByteArray(0), "book.epub", true))
        // And it can still open one
        assertTrue(document.loadDocument(fb2("One"), "one.fb2", true))
    }

    @Test
    fun coversAreTheSameByAllWays() {
        val png = TestEngine.asset("books/dot.png")
        val book = """<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"
            xmlns:l="http://www.w3.org/1999/xlink"><description><title-info><book-title>C</book-title><coverpage><image l:href="#c.png"/></coverpage>
            </title-info></description><body><section><p>Text</p></section></body><binary id="c.png" content-type="image/png">${
            android.util.Base64.encodeToString(png, 0)}</binary></FictionBook>""".toByteArray()
        val plain = TestEngine.file("cover.fb2", book)
        val packed = TestEngine.file("covers.zip", zip("no.fb2" to fb2("No"), "cover.fb2" to book))
        TestEngine.run {
            assertArrayEquals(png, TestEngine.engine.getBookCoverData(plain.path))
            assertArrayEquals(png, TestEngine.engine.getBookCoverData("${packed.path}@/cover.fb2"))
            assertArrayEquals(png, TestEngine.engine.getBookCoverData(EngineInput.InMemory(book), "cover.fb2", null))
            assertNull(TestEngine.engine.getBookCoverData("${packed.path}@/no.fb2"))
            assertNull(TestEngine.engine.getBookCoverData(File("/nowhere.fb2").path))
        }
    }
}
