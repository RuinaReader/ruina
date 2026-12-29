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

package org.eu.nl.syu.yareader.ui.components.book

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import org.eu.nl.syu.yareader.image.imageOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDrawingTest {
    /** What Palette of AndroidX has found in the same picture on a phone, in this order. */
    private val expected = listOf(
        0xFFB8C0C0 to 764, 0xFFB860B8 to 382, 0xFF383830 to 763, 0xFFD8C038 to 382, 0xFF38D8C0 to 382, 0xFFB85838 to 382,
        0xFFB820B8 to 382, 0xFF4098C0 to 382, 0xFF389838 to 382, 0xFF404090 to 382, 0xFF4040D8 to 382, 0xFF38D838 to 382,
        0xFF98C038 to 382, 0xFFB81838 to 382
    )

    @Test
    fun aCoverHasTheSameColoursAsOnAndroid() {
        val picture = picture(90, 140) { x, y -> rgb(x * 255 / 90, y * 255 / 140, x * y and 0xFF) }
        assertEquals(expected.map { (color, count) -> color.toInt() to count }, swatchesOf(picture, 14).map { it.rgb to it.population })
    }

    @Test
    fun aPlainCoverHasOneColour() {
        val blue = rgb(0x20, 0x40, 0x80)
        val swatch = swatchesOf(picture(30, 40) { _, _ -> blue }, 14).single()
        assertEquals(blue to 30 * 40, swatch.rgb to swatch.population)
        assertEquals(blue, BookColors.of(picture(30, 40) { _, _ -> blue }).ground)
    }

    private fun picture(width: Int, height: Int, color: (Int, Int) -> Int) =
        imageOf(IntArray(width * height) { color(it % width, it / width) }, width, height)

    @Test
    fun colourGoesToHslAndBack() {
        for (red in 0..255 step 15) for (green in 0..255 step 15) for (blue in 0..255 step 15) {
            val (h, s, l) = hslOf(rgb(red, green, blue))
            assertEquals(rgb(red, green, blue), colorOfHsl(h, s, l))
        }
    }

    @Test
    fun aRectangleIsPlacedOnItsCorners() {
        val corners = floatArrayOf(10f, 20f, 200f, 5f, 190f, 330f, 12f, 280f)
        val matrix = Matrix()
        assertTrue(matrix.place(Size(100f, 150f), corners))
        listOf(Offset(0f, 0f), Offset(100f, 0f), Offset(100f, 150f), Offset(0f, 150f)).forEachIndexed { i, corner ->
            val place = matrix.map(corner)
            assertEquals(corners[i * 2], place.x, .01f)
            assertEquals(corners[i * 2 + 1], place.y, .01f)
        }
        assertFalse(matrix.place(Size(100f, 150f), floatArrayOf(5f, 0f, 5f, 0f, 5f, 9f, 5f, 9f)))
    }
}
