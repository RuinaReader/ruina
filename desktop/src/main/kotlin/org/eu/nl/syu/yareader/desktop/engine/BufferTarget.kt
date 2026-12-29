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

package org.eu.nl.syu.yareader.desktop.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget

/** A picture of the engine outside of Java's heap. Its memory is given back when nothing knows [pixels] any more. */
class BufferTarget(override val width: Int, override val height: Int) : PixelTarget {

    /** Red, green, blue and alpha of each pixel, one row after the other. */
    val pixels: ByteBuffer = ByteBuffer.allocateDirect(Math.multiplyExact(Math.multiplyExact(width, height), BYTES)).order(ByteOrder.nativeOrder())

    override val platformObject: Any get() = pixels

    companion object {
        const val BYTES = 4

        val ALLOCATOR = PixelAllocator { width, height ->
            try {
                BufferTarget(width, height)
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: ArithmeticException) {
                null
            }
        }
    }
}
