/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/** Combed marbled paper, as glued inside the covers of old books. */
internal object MarbledPaper {
    fun paint(colors: IntArray, seed: Float, width: Int, height: Int): Bitmap {
        val pixels = IntArray(width * height)
        val count = colors.size
        for (y in 0 until height) {
            val v = y / width.toFloat() * WAVES
            for (x in 0 until width) {
                val u = x / width.toFloat() * WAVES
                var t = v * 1.15f + .55f * sin(u * 1.3f + seed) + .28f * sin(u * 2.9f + v * 1.7f + seed * 2) +
                    .16f * sin(v * 5.3f - u * 2.1f)
                // The comb pulls the bands into points.
                t += .62f * abs(u * 1.7f % 2f - 1f) + .1f * sin(u * 21f)
                val f = t * 2.7f + .2f * sin(u * 7f + v * 6f)
                val band = floor(f).toInt()
                val blend = max(0f, (f - band - .82f) / .18f)
                pixels[y * width + x] =
                    mixColor(colors[Math.floorMod(band, count)], colors[Math.floorMod(band + 1, count)], blend)
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private const val WAVES = 5.2f
}
