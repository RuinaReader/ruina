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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturesTest {
    private fun ImageBitmap.colorAt(x: Int, y: Int) = IntArray(1).also { readPixels(it, x, y, 1, 1) }[0]

    @Test
    fun aPictureIsDecodedInTheWidthThatIsNeeded() {
        val colors = intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt())
        val data = imageOf(IntArray(80 * 40) { colors[it % 80 / 40] }, 80, 40).encodePng()!!
        val picture = decodePicture(data, 20)!!
        assertEquals(20 to 10, picture.width to picture.height)
        assertEquals(colors.toList(), listOf(picture.colorAt(3, 5), picture.colorAt(16, 5)))
        assertNull(decodePicture("no picture".toByteArray(), 20))
        assertNull(decodePicture(ByteArray(0), 20))
    }

    @Test
    fun transparencyStays() {
        val picture = imageOf(IntArray(16) { 0x80FF0000.toInt() }, 4, 4)
        assertEquals(0x80FF0000.toInt(), decodePicture(picture.encodePng()!!, 4)!!.colorAt(1, 1))
    }

    @Test
    fun whatTheEngineDrawsHasItsColours() {
        val target = BufferTarget(2, 1)
        target.pixels.put(byteArrayOf(1, 2, 3, -1, 0, 0, 0, 0))
        val picture = target.toImageBitmap()
        assertEquals(listOf(0xFF010203.toInt(), 0), listOf(picture.colorAt(0, 0), picture.colorAt(1, 0)))
    }

    @Test
    fun theMemoryKeepsWhatWasUsedLast() {
        val memory = MemoryCache<String, String>(10) { it.length }
        memory["a"] = "1234"
        memory["b"] = "1234"
        memory["a"]
        memory["c"] = "1234"
        assertEquals(listOf("1234", null, "1234"), listOf(memory["a"], memory["b"], memory["c"]))
        memory["a"] = "12345678"
        assertEquals(listOf("12345678", null), listOf(memory["a"], memory["c"]))
        assertEquals("12345678", memory.remove("a"))
        assertNull(memory["a"])
        memory["d"] = "1234567890"
        assertEquals("1234567890", memory["d"])
    }

    @Test
    fun ownedBufferReleasesItsMemoryWhenClosed() {
        val target = BufferTarget.owned(2, 1)!!
        assertFalse(target.isClosed)
        target.pixels.put(byteArrayOf(1, 2, 3, -1, 0, 0, 0, 0))
        val picture = target.toImageBitmap()
        assertEquals(0xFF010203.toInt(), picture.colorAt(0, 0))
        assertTrue("toImageBitmap closes owned buffers", target.isClosed)
        // Safe to call twice.
        target.close()
    }
}
