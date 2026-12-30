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

package org.eu.nl.syu.yareader.image

import androidx.compose.ui.graphics.ImageBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.LibraryDatabase
import org.eu.nl.syu.yareader.db.awaitBookCoverData
import org.eu.nl.syu.yareader.db.awaitFindBooksByPathName
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.library.ImportPlace
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.components.book.ClothBinding
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BookCoversTest {
    private val place = ImportPlace()
    private val services =
        place.services(JsonFileStore.open(File(place.temporary.parentFile, "suggestions.json")))
    private val questions = AtomicInteger()
    private val covers = BookCovers(object : LibraryAccess {
        override fun withLibrary(action: (LibraryDatabase) -> Unit) {
            questions.incrementAndGet()
            place.database.withLibrary(action)
        }
    }, place.storage, TestEngine.engine, services.printedText)

    @Before
    fun start() {
        AppServices.current = services
        BookCovers.clearMemory()
        BookLooks.clear()
    }

    @After
    fun end() = place.close()

    /** A book of the library whose cover isn't stored yet. */
    private suspend fun book(name: String, cover: ByteArray?): BookInfo {
        place.folder.write("files/$name", epub(cover))
        val path = place.folder.address("files/$name")
        place.database.withLibrary { it.saveBookInfo(BookInfo(path).apply { title = "The Island" }) }
        return place.database.awaitFindBooksByPathName(path).single()
    }

    private fun epub(cover: ByteArray?) = ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip ->
            fun add(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
            }
            fun add(name: String, text: String) = add(name, text.toByteArray())
            add("mimetype", "application/epub+zip")
            add("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="b.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            add("b.opf", """<?xml version="1.0"?><package version="2.0" xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>The Island</dc:title><meta name="cover" content="c"/></metadata><manifest><item id="c" href="c.png" media-type="image/png"/><item id="t" href="t.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="t"/></spine></package>""")
            add("t.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><body><p>Text</p></body></html>""")
            if (cover != null) add("c.png", cover)
        }
    }.toByteArray()

    private fun ImageBitmap.colorAt(x: Int, y: Int) = IntArray(1).also { readPixels(it, x, y, 1, 1) }[0]

    @Test
    fun theCoverOfABookIsFoundAndKept() = runBlocking {
        val red = 0xFFD02010.toInt()
        val book = book("a.epub", imageOf(IntArray(60 * 90) { red }, 60, 90).encodePng())
        val pictures = List(5) { async { covers.load(book, 40, 60) } }.awaitAll()
        val picture = pictures.first()!!
        assertEquals(40 to 60, picture.width to picture.height)
        assertEquals(red, picture.colorAt(20, 30))
        pictures.forEach { assertSame("asked for several times, drawn once", picture, it) }
        assertNotNull(place.database.awaitBookCoverData(book))

        val before = questions.get()
        assertSame(picture, covers.load(book, 40, 60))
        assertEquals("from the memory", before, questions.get())
        val look = BookLooks.load(book, covers, 40)!!
        assertSame(picture, look.cover)
        assertEquals(red, look.colors.ground)
    }

    @Test
    fun aBookWithoutACoverIsBoundInCloth() = runBlocking {
        val book = book("b.epub", null)
        val color = bookCoverFallbackBackgroundArgb(book)
        assertTrue(ClothBinding.isPlaceholder(covers.load(book, 100, 150)!!, color))
        val look = BookLooks.load(book, covers, 100)!!
        assertEquals(100 to 150, look.cover.width to look.cover.height)
        assertFalse(ClothBinding.isPlaceholder(look.cover, color))
        val before = questions.get()
        val wider = BookLooks.load(book, covers, 120)!!
        assertEquals(120 to 180, wider.cover.width to wider.cover.height)
        assertEquals("known bound book does not re-query cover store", before, questions.get())
        covers.load(book, 100, 150)
        assertTrue("discarded placeholder was evicted from cover cache", questions.get() > before)
        System.getenv("RUINA_LOOK")?.let { folder ->
            File(folder, "letter.png").writeBytes(covers.load(book, 300, 450)!!.encodePng()!!)
            File(folder, "binding.png").writeBytes(BookLooks.bound(book, 300).cover.encodePng()!!)
        }
        Unit
    }

    @Test
    fun aBookOutOfReachIsAskedAgainLater() = runBlocking {
        val book = book("c.epub", null)
        val file = File(place.folder.address("files/c.epub"))
        file.setReadable(false)
        assertNotNull(covers.load(book, 40, 60))
        assertNull(place.database.awaitBookCoverData(book))
        file.setReadable(true)
        BookCovers.clearMemory()
        assertNotNull(covers.load(book, 40, 60))
        assertNotNull(place.database.awaitBookCoverData(book))
    }
}
