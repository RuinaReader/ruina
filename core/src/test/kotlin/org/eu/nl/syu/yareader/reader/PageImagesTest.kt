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

package org.eu.nl.syu.yareader.reader

import java.lang.reflect.Proxy
import org.eu.nl.syu.yareader.core.Cancellable
import org.eu.nl.syu.yareader.core.TaskQueue
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.PixelTarget
import org.eu.nl.syu.yareader.models.PositionProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PageImagesTest {
    private class Picture(override val width: Int, override val height: Int) : PixelTarget {
        override val platformObject get() = this
        var page = -1
    }

    /** Ten pages, or one long one of 1000 pixels. */
    private inner class Book {
        var page = 0
        var isScrolled = false
        var y = 0
        var isAheadPossible = true
        var placeAhead: String? = null

        val document = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(EngineDocument::class.java)) { _, method, args ->
            when (method.name) {
                "resize" -> true
                "getPositionProps" -> position()
                "renderPage" -> true.also {
                    (args[0] as Picture).page = page
                    drawn++
                }
                "renderPageAhead" -> isAheadPossible.also {
                    placeAhead = args[1] as String?
                    if (it) (args[0] as Picture).page = AHEAD
                }
                "processCommand" -> run(args[0] as ReaderCommand, args[1] as Int)
                else -> error(method.name)
            }
        } as EngineDocument

        private fun position() = PositionProperties().apply {
            pageMode = if (isScrolled) 0 else 1
            pageNo = page
            pageCount = 10
            pageHeight = 100
            pageWidth = 50
            fullHeight = 1000
            y = if (isScrolled) this@Book.y else page * 100
        }

        private fun run(command: ReaderCommand, param: Int): Boolean {
            if (command == ReaderCommand.DCMD_GO_POS) return true.also { y = param.coerceIn(0, 900) }
            val wanted = if (command == ReaderCommand.DCMD_PAGEDOWN) page + param else page - param
            return (wanted in 0..9).also { if (it) page = wanted }
        }
    }

    private companion object {
        const val AHEAD = 77
    }

    private object Here : TaskQueue {
        override fun post(task: () -> Unit) = task()
        override fun postFirst(task: () -> Unit) = task()
        override fun postDelayed(delayMillis: Long, task: () -> Unit) = Cancellable { }
        override val isCurrent get() = true
    }

    private var drawn = 0
    private var allocated = 0
    private val released = mutableListOf<PixelTarget>()
    private val book = Book()
    private val images = PageImages(book.document, { width, height -> Picture(width, height).also { allocated++ } }, released::add)

    private val PageImage?.page get() = (this!!.pixels as Picture).page

    @Before
    fun prepare() {
        TaskQueues.engine = Here
        images.resize(50, 100)
    }

    @Test
    fun drawsAPageOnlyOnce() {
        val first = images.prepare(0)
        assertSame(first, images.prepare(0))
        assertEquals(1, drawn)
        assertSame(first, images.current)
        images.invalidate()
        assertNull(images.ready(0))
        // It is still on the screen
        assertFalse(first!!.isReleased)
        assertNotSame(first, images.prepare(0))
        assertTrue(first.isReleased)
    }

    @Test
    fun theNextPageIsReadyWhenTheUserTurnsToIt() {
        images.prepare(0)
        val next = images.prepare(1)
        assertEquals(1, next.page)
        // The engine is where it was
        assertEquals(0, book.page)
        assertSame(next, images.ready(1))
        assertNull(images.ready(-1))
        book.page = 1
        assertSame(next, images.prepare(0))
        assertEquals(2, drawn)
        // And the one before is there to turn back
        assertEquals(0, images.ready(-1).page)
    }

    @Test
    fun aPictureAheadIsOnlyForTheMeantime() {
        assertFalse("nothing has changed", images.prepare(0).let { images.prepareAhead() })
        images.invalidate()
        assertTrue(images.prepareAhead())
        assertEquals(AHEAD, images.current.page)
        // It doesn't say which page it is, so nobody may take it for one
        assertNull(images.ready(0))
        assertEquals(0, images.prepare(0).page)
        assertEquals(allocated - 1, released.size)
    }

    @Test
    fun whatCanNotBeDrawnAheadLeavesTheOldPicture() {
        val old = images.prepare(0)
        images.invalidate()
        book.isAheadPossible = false
        assertFalse(images.prepareAhead())
        assertSame(old, images.current)
        assertFalse(old!!.isReleased)
        assertEquals(allocated - 1, released.size)
    }

    @Test
    fun aBookThatWasJustOpenedHasAPictureAheadOfItsPlace() {
        assertFalse("nobody knows which page", images.prepareAhead())
        assertTrue(images.prepareAhead("/body/p[3]"))
        assertEquals("/body/p[3]", book.placeAhead)
        assertEquals(AHEAD, images.current.page)
        assertTrue(images.isPageMode)
    }

    @Test
    fun thereIsNoPageBeyondTheEnds() {
        assertNull(images.prepare(-1))
        book.page = 9
        assertNull(images.prepare(1))
        assertEquals(9, book.page)
    }

    @Test
    fun aLongPageIsMovedByPixels() {
        book.isScrolled = true
        book.y = 300
        images.prepare(0)
        assertFalse(images.isPageMode)
        assertEquals(400, images.prepare(100)!!.position.y)
        assertEquals(300, book.y)
    }

    @Test
    fun keepsTwoPagesAndGivesTheOthersBack() {
        for (page in 0..5) {
            book.page = page
            images.prepare(0)
            images.prepare(1)
        }
        assertEquals(2, allocated - released.size)
        images.clear()
        assertEquals(allocated, released.size)
        assertEquals(released.size, released.toSet().size)
        assertNull(images.current)
    }

    @Test
    fun withoutMemoryThereIsNoPicture() {
        val poor = PageImages(book.document, { _, _ -> null })
        poor.resize(50, 100)
        assertNull(poor.prepare(0))
        assertNull(poor.current)
    }
}
