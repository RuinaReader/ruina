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

import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget
import org.eu.nl.syu.yareader.models.PositionProperties

/** A page as the engine has drawn it. */
class PageImage(val pixels: PixelTarget, val position: PositionProperties) {
    /** Its memory is gone. */
    @Volatile
    var isReleased = false
        internal set

    /** Whether one can be turned into the other. */
    fun isCompatible(other: PageImage): Boolean = position.isCompatible(other.position)

    override fun toString() = "PageImage($position)"
}

/**
 * Draws the pages of the open book, and keeps two of them: the one that is read, and the one it was or will be turned to.
 *
 * @param release takes back the memory from the allocator, where that has to be done
 * @param beforeDrawing the last moment to tell the engine what belongs to the picture, such as the battery
 */
class PageImages(
    private val document: EngineDocument,
    private val allocator: PixelAllocator,
    private val release: (PixelTarget) -> Unit = {},
    private val beforeDrawing: () -> Unit = {},
) {
    private val lock = Any()
    private var next: PageImage? = null

    @Volatile
    private var areOld = true

    /** The page that was drawn last. The engine may already be somewhere else. */
    @Volatile
    var current: PageImage? = null
        private set

    /** Where the engine was when a page was drawn last. */
    @Volatile
    var position: PositionProperties? = null
        private set

    @Volatile
    var width = 0
        private set

    @Volatile
    var height = 0
        private set

    /** False if the book is one long page that is scrolled. */
    val isPageMode: Boolean get() = position?.pageMode != 0

    /** On the thread of the engine. */
    fun resize(width: Int, height: Int) {
        BackgroundThread.ensureBackground()
        document.resize(width, height)
        this.width = width
        this.height = height
        invalidate()
    }

    /** Pages look different from now on. The old pictures stay until another one is drawn. */
    fun invalidate() {
        areOld = true
    }

    /**
     * Draws a page if there is no picture of it. On the thread of the engine.
     *
     * @param offset 0 for the current page. Others are pages before or after it, or pixels if the book is scrolled
     * @return null if there is no such page
     */
    fun prepare(offset: Int): PageImage? {
        BackgroundThread.ensureBackground()
        synchronized(lock) {
            if (areOld) {
                clear()
                areOld = false
            }
            val here = document.getPositionProps(null) ?: return null
            position = here
            if (offset == 0) {
                if (current?.position == here) return current
                if (next?.position == here) {
                    swap()
                    return current
                }
                current?.let(::free)
                current = null
                return draw(here).also { current = it }
            }
            val isPageMode = here.pageMode != 0
            val hasMoved = when {
                !isPageMode -> document.processCommand(ReaderCommand.DCMD_GO_POS, here.y + offset)
                offset > 0 -> document.processCommand(ReaderCommand.DCMD_PAGEDOWN, offset)
                else -> document.processCommand(ReaderCommand.DCMD_PAGEUP, -offset)
            }
            if (!hasMoved) return null
            try {
                val there = document.getPositionProps(null) ?: return null
                listOf(current, next).firstOrNull { it?.position == there }?.let { return it }
                next?.let(::free)
                next = null
                return draw(there).also { next = it }
            } finally {
                when {
                    !isPageMode -> document.processCommand(ReaderCommand.DCMD_GO_POS, here.y)
                    offset > 0 -> document.processCommand(ReaderCommand.DCMD_PAGEUP, offset)
                    else -> document.processCommand(ReaderCommand.DCMD_PAGEDOWN, -offset)
                }
            }
        }
    }

    /**
     * Draws the current page in its new look before the engine knows where everything else is, if it can. On its thread.
     *
     * This picture is only to be looked at until the next [prepare] draws the page again, with its number.
     *
     * @param place where to go before, for a book that was just opened. null for the page that is shown
     */
    fun prepareAhead(place: String? = null): Boolean {
        BackgroundThread.ensureBackground()
        synchronized(lock) {
            val last = if (place == null) position else unknownPosition()
            if (!areOld || last == null) return false
            val pixels = allocator.allocate(width, height) ?: return false
            beforeDrawing()
            if (!document.renderPageAhead(pixels, place)) {
                release(pixels)
                return false
            }
            clear()
            current = PageImage(pixels, last)
            return true
        }
    }

    private fun unknownPosition() = PositionProperties().also {
        it.pageMode = 1
        it.pageWidth = width
        it.pageHeight = height
        it.fullHeight = height
    }

    private fun draw(position: PositionProperties): PageImage? {
        val pixels = allocator.allocate(width, height) ?: return null
        beforeDrawing()
        if (!document.renderPage(pixels)) log.error("the engine could not draw $position")
        return PageImage(pixels, position)
    }

    /**
     * A page that is drawn already. Waits for the engine if it is drawing one.
     *
     * @param offset 0 for the current page, else the side on which the page is
     */
    fun ready(offset: Int): PageImage? = synchronized(lock) {
        val here = position
        if (areOld || here == null) return null
        if (offset == 0) {
            if (current?.position != here && next?.position == here) swap()
            return current?.takeIf { it.position == here }
        }
        return listOfNotNull(next, current).firstOrNull {
            it.position.isCompatible(here) && if (offset < 0) it.position.percent < here.percent else it.position.percent > here.percent
        }
    }

    /** What is given to [block] isn't released before that is done. */
    fun <T> use(block: (PageImage?) -> T): T = synchronized(lock) { block(current) }

    /** Gives all memory back. */
    fun clear() = synchronized(lock) {
        current?.let(::free)
        current = null
        next?.let(::free)
        next = null
    }

    private fun swap() {
        val old = current
        current = next
        next = old
    }

    private fun free(image: PageImage) {
        image.isReleased = true
        release(image.pixels)
    }

    private companion object {
        val log = SRLog.create("pages")
    }
}
