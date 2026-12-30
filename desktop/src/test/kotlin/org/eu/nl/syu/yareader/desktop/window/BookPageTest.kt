/*
 * Ruina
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

package org.eu.nl.syu.yareader.desktop.window

import org.eu.nl.syu.yareader.image.BufferTarget
import org.eu.nl.syu.yareader.settings.PageAnimationType
import org.jetbrains.skia.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BookPageTest {
    /** The window went white for a moment with each selection: it showed the memory into which the next page was drawn. */
    @Test
    fun aShownPageDoesNotChangeWithItsPixels() {
        val target = BufferTarget.ALLOCATOR.allocate(3, 2) as BufferTarget
        fun fill(value: Int) = repeat(target.pixels.capacity()) { target.pixels.put(it, value.toByte()) }
        fill(0x40)
        BookPage.imageOf(target).use { image ->
            fill(0xFF)
            val shown = Bitmap().apply { allocN32Pixels(3, 2, true) }
            image.readPixels(shown, 0, 0)
            assertEquals(0x40404040, shown.getColor(2, 1))
        }
    }

    @Test
    fun spareBuffersAreClosedWhenClearedOrTooMany() {
        val page = BookPage { PageAnimationType.None }
        val first = page.allocator.allocate(4, 4) as BufferTarget
        val second = page.allocator.allocate(4, 4) as BufferTarget
        page.release(first)
        page.release(second)
        assertFalse(first.isClosed)
        assertTrue("only one spare buffer is kept", second.isClosed)
        assertSame(first, page.allocator.allocate(4, 4))

        page.release(first)
        page.clear()
        assertTrue("clear releases pooled buffers", first.isClosed)

        val late = page.allocator.allocate(4, 4) as BufferTarget
        page.release(late)
        assertTrue("buffers returned after clear are closed at once", late.isClosed)
    }
}
