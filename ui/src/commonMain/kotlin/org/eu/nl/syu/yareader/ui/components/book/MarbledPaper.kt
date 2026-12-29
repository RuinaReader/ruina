/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import androidx.compose.ui.graphics.ImageBitmap
import org.eu.nl.syu.yareader.image.imageOf
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Combed marbled paper, as glued inside the covers of old books. */
object MarbledPaper {
    fun paint(colors: IntArray, seed: Float, width: Int, height: Int): ImageBitmap =
        imageOf(pixels(colors, seed, width, height), width, height)

    /**
     * The pattern depends on the shape only, and not on the resolution. Below some 600 pixels the narrow bands
     * of the comb get steps.
     *
     * With u to the right and v down, a point has the height
     * `t = 1.15v + .55sin(1.3u + s) + .28sin(2.9u + 1.7v + 2s) + .16sin(5.3v - 2.1u) + .62comb(1.7u) + .1sin(21u)`
     * and the band `2.7t + .2sin(7u + 6v)`. The waves that run at an angle are taken apart with
     * `sin(a + b) = sin(a)cos(b) + cos(a)sin(b)`: so there are waves for each row and each column, but none for each
     * point, of which there are half a million.
     */
    internal fun pixels(colors: IntArray, seed: Float, width: Int, height: Int): IntArray {
        val pixels = IntArray(width * height)
        val count = colors.size
        val upright = FloatArray(width)
        val a = Waves(width) { it / width.toFloat() * WAVES * 2.9f + seed * 2 }
        val b = Waves(width) { it / width.toFloat() * WAVES * -2.1f }
        val c = Waves(width) { it / width.toFloat() * WAVES * 7f }
        for (x in 0 until width) {
            val u = x / width.toFloat() * WAVES
            // The comb pulls the bands into points.
            upright[x] = .55f * sin(u * 1.3f + seed) + .62f * abs(u * 1.7f % 2f - 1f) + .1f * sin(u * 21f)
        }
        var i = 0
        for (y in 0 until height) {
            val v = y / width.toFloat() * WAVES
            val level = v * 1.15f
            val sinA = .28f * sin(v * 1.7f)
            val cosA = .28f * cos(v * 1.7f)
            val sinB = .16f * sin(v * 5.3f)
            val cosB = .16f * cos(v * 5.3f)
            val sinC = .2f * sin(v * 6f)
            val cosC = .2f * cos(v * 6f)
            for (x in 0 until width) {
                val t = level + upright[x] + a.sin[x] * cosA + a.cos[x] * sinA + b.sin[x] * cosB + b.cos[x] * sinB
                val f = t * 2.7f + c.sin[x] * cosC + c.cos[x] * sinC
                val band = floor(f).toInt()
                val blend = (f - band - .82f) / .18f
                val color = colors[Math.floorMod(band, count)]
                pixels[i++] = if (blend <= 0f) color else mixColor(color, colors[Math.floorMod(band + 1, count)], blend)
            }
        }
        return pixels
    }

    private class Waves(count: Int, angle: (Int) -> Float) {
        val sin = FloatArray(count) { sin(angle(it)) }
        val cos = FloatArray(count) { cos(angle(it)) }
    }

    private const val WAVES = 5.2f
}
