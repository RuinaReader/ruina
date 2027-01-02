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

package org.eu.nl.syu.yareader.desktop.library

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.db.NewerDatabaseException
import org.eu.nl.syu.yareader.db.awaitFindBooksByPathName
import org.eu.nl.syu.yareader.db.awaitLoadMissingBooks
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.desktop.db.TestSchema
import org.eu.nl.syu.yareader.desktop.db.openTestDatabase
import org.eu.nl.syu.yareader.desktop.engine.DesktopEngine
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Before
    fun prepare() {
        TaskQueues.main = ThreadTaskQueue("main queue")
        TaskQueues.finder = ThreadTaskQueue::current
        DesktopEngine.install(ProgramFiles.find())
    }

    private fun library() = DesktopLibrary(ThreadTaskQueue("db"), File(folder.root, "base.db"), File(folder.root, "sqlite"))

    private fun book(path: String) =
        BookInfo(FileInfo("").apply { address = BookAddress.parse(path); fileName = "a.epub"; fingerprint = path; size = 1 }).apply { title = path }

    @Test
    fun booksOfAPhoneAreMissingHere() = runBlocking {
        val here = File(folder.root, "here.epub").apply { writeText("x") }.path
        val phone = listOf("/storage/emulated/0/Books/a.epub", "content://org.example/1", "/data/user/0/app/app_books/b.epub")
        val others = listOf(here, "/run/media/me/disk/c.epub", "stream:/files/d.epub", "restored://e")
        library().run {
            for (path in phone + others) assertTrue(awaitSaveBookInfo(book(path)))
            assertEquals(emptyList<BookInfo>(), awaitLoadMissingBooks())
            close()
        }
        library().run {
            assertEquals(phone.toSet(), awaitLoadMissingBooks().map { it.title }.toSet())
            assertEquals(here, awaitFindBooksByPathName(here).single().title)
            close()
        }
    }

    @Test
    fun aBigCoverIsMadeSmallerAndWhereItIsTransparentWhite() {
        val picture = BufferedImage(3200, 4800, BufferedImage.TYPE_INT_ARGB)
        picture.createGraphics().run { color = Color.RED; fillRect(0, 0, 3200, 2400); dispose() }
        val png = ByteArrayOutputStream().also { ImageIO.write(picture, "png", it) }.toByteArray()
        val small = ImageIO.read(DesktopLibraryPlatform.shrinkCover(png)!!.inputStream())
        assertEquals(1600 to 2400, small.width to small.height)
        assertColor(Color.RED, small.getRGB(800, 600))
        assertColor(Color.WHITE, small.getRGB(800, 1800))
        assertNull(DesktopLibraryPlatform.shrinkCover(ByteArray(1000)))
    }

    private fun assertColor(expected: Color, found: Int) = Color(found).let {
        val difference = maxOf(abs(it.red - expected.red), abs(it.green - expected.green), abs(it.blue - expected.blue))
        assertTrue("$it", difference < 6)
    }

    @Test
    fun aNewerDatabaseIsReportedAndStaysAsItWas() {
        openTestDatabase(File(folder.root, "base.db"), TestSchema(version = 99)).close()
        val library = library()
        // Answers come although there is no database
        assertFalse(runBlocking { library.awaitSaveBookInfo(book("/a.epub")) })
        assertTrue(library.database.openError is NewerDatabaseException)
        assertFalse(library.database.isOpen)
        library.close()
        openTestDatabase(File(folder.root, "base.db"), TestSchema(version = 99)).close()
    }

    @Test
    fun htmlOfBooks() {
        assertEquals("a b", HtmlText.of("a\n   b"))
        assertEquals("a\n\nb\n\n", HtmlText.of("<ul><li>a <li>b</ul>"))
        assertEquals("x", HtmlText.of("<style>p { color: red }</style><!-- <p>no</p> --><span class='a'>x</span>"))
        assertEquals("&unknown; & 3 < 4 € A", HtmlText.of("&unknown; &amp; 3 < 4 &euro; &#x41;"))
        assertEquals("<unfinished", HtmlText.of("<unfinished"))
    }
}
