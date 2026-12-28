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
import java.util.Properties
import org.eu.nl.syu.yareader.image.BitmapAllocator
import org.eu.nl.syu.yareader.library.loadDocument
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The way between Kotlin and C++. */
@RunWith(AndroidJUnit4::class)
class EngineTest {

    private fun <T> withDocument(block: (EngineDocument) -> T): T = TestEngine.run {
        val document = ReaderEngines.active.createDocument()
        document.createDocView()
        document.resize(1080, 1920)
        try {
            block(document)
        } finally {
            document.recycle()
        }
    }

    @Test
    fun allLettersSurviveTheWayThereAndBack() = withDocument { document ->
        document.createDefaultDocument("", "")
        val samples = listOf("abc", "Маяк", "a😀b", "👍🏽", "x\uDBFF\uDFFDy", "𝔘𝔫𝔦", "a\uD83Db", "a\uDE00b", "a\uFFFFb", "", "x".repeat(100_000) + "😀")
        for (sample in samples) {
            document.applySettings(Properties().apply { setProperty("test", sample) })
            assertEquals(sample, Properties().also { document.getSettings(it) }.getProperty("test"))
        }
        // In the engine such a character ends the text, as it always has
        document.applySettings(Properties().apply { setProperty("test", "a\u0000b") })
        assertEquals("a", Properties().also { document.getSettings(it) }.getProperty("test"))
    }

    @Test
    fun aCallbackThatThrowsDoesNotEndTheApp() = withDocument { document ->
        var calls = 0
        document.setDocViewCallback(object : TestEngine.Callback() {
            override fun onLoadFileStart(filename: String?) = fail()
            override fun onLoadFileFormatDetected(fileFormat: DocumentFormat?): String? = fail()
            override fun onLoadFileProgress(percent: Int) = fail()
            override fun onLoadFileEnd() = fail()
            private fun fail(): Nothing {
                calls++
                error("test")
            }
        })
        assertTrue(document.loadDocument(TestEngine.book("test.epub").path))
        assertTrue(calls >= 3)
        document.requestRender()
        assertTrue(document.getPageText(100).orEmpty().isNotBlank())
    }

    @Test
    fun aCoverWithoutMemoryIsNull() = TestEngine.run {
        fun draw(allocator: PixelAllocator) =
            TestEngine.engine.drawBookCover(null, 300, 450, true, null, "Title", "Author", null, 0, allocator)
        assertNull(draw { _, _ -> null })
        assertNull(draw { _, _ -> error("test") })
        val cover = draw(BitmapAllocator())
        assertNotNull(cover)
        assertEquals(300 to 450, cover!!.width to cover.height)
    }

    @Test
    fun aPictureOnThePageIsFound() = withDocument { document ->
        document.setDocViewCallback(TestEngine.Callback())
        assertTrue(document.loadDocument(TestEngine.book("test.epub").path))
        document.requestRender()
        val step = 40
        val pages = generateSequence(0) { it + 1 }.takeWhile { it < 60 }
        val picture = pages.firstNotNullOfOrNull { page ->
            document.processCommand(ReaderCommand.DCMD_GO_PAGE, page)
            if (document.getPositionProps(null, true)!!.imageCount == 0) null
            else (0 until 1920 step step).firstNotNullOfOrNull { y ->
                document.getEmbeddedImage(540, y, BitmapAllocator())
            }
        }
        assertTrue(picture!!.width >= 8 && picture.height >= 8)
        assertNull(document.getEmbeddedImage(0, 0, BitmapAllocator()))
        // Points of the document move with the page
        val point = document.docToWindowPoint(10, 20)
        assertNotNull(point)
    }
}
