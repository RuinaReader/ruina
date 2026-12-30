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

import java.lang.foreign.Arena
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget

/**
 * A picture of the engine outside of Java's heap.
 *
 * When made with [owned], its memory is returned as soon as [close] is called; otherwise it stays until GC.
 */
class BufferTarget private constructor(
    override val width: Int,
    override val height: Int,
    val pixels: ByteBuffer,
    private val arena: Arena?
) : PixelTarget, AutoCloseable {

    constructor(width: Int, height: Int) : this(
        width,
        height,
        ByteBuffer.allocateDirect(Math.multiplyExact(Math.multiplyExact(width, height), BYTES)).order(ByteOrder.nativeOrder()),
        arena = null
    )

    override val platformObject: Any get() = pixels

    val isClosed: Boolean get() = arena != null && !arena.scope().isAlive

    @Synchronized
    override fun close() {
        val owned = arena ?: return
        if (owned.scope().isAlive) owned.close()
    }

    companion object {
        const val BYTES = 4

        /** Allocates native memory that the caller gives back with [close]. */
        fun owned(width: Int, height: Int): BufferTarget? {
            val size = try {
                Math.multiplyExact(Math.multiplyExact(width.toLong(), height.toLong()), BYTES.toLong())
            } catch (_: ArithmeticException) {
                return null
            }
            val arena = Arena.ofShared()
            return try {
                val pixels = arena.allocate(size).asByteBuffer().order(ByteOrder.nativeOrder())
                BufferTarget(width, height, pixels, arena)
            } catch (_: OutOfMemoryError) {
                arena.close()
                null
            }
        }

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
