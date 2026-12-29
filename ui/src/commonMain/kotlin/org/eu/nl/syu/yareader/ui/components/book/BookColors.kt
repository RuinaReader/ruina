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

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.abs
import kotlin.math.min

/**
 * The colours a book lends to everything around it, taken from its cover.
 *
 * @property ground the colour the cover is mostly made of.
 * @property accent the colour that stands out against it: ribbons and buttons.
 * @property marble the colours of its endpapers and page edges.
 */
@Immutable
class BookColors(val ground: Int, val accent: Int, val marble: IntArray) {
    private val hue = hslOf(ground)

    /** The ground colour in another lightness, and at most as saturated as [saturation]. */
    fun ground(saturation: Float, lightness: Float): Int {
        // Dark yellow is olive; the shadow of something yellow is brown
        val shade = if (lightness < .35f && hue[0] in 38f..72f) 28f else hue[0]
        return colorOfHsl(shade, min(hue[1], saturation), lightness)
    }

    /** The cloth of the back cover. */
    val board = ground(.8f, .16f)

    /** Something that stays the same for a book, so that its marbling does too. */
    val seed: Float
        get() = hue[0] % 7f

    companion object {
        val HOUSE = BookColors(
            ground = 0xFF1C2F60.toInt(),
            accent = 0xFFF0C26B.toInt(),
            marble = intArrayOf(
                0xFFC9483E.toInt(), 0xFFF0E8CD.toInt(), 0xFF1C2F60.toInt(), 0xFFF0C26B.toInt(), 0xFF8E2B3A.toInt()
            )
        )

        /** Takes some milliseconds. */
        fun of(cover: ImageBitmap): BookColors {
            val swatches = swatchesOf(cover, 14)
            if (swatches.isEmpty()) return HOUSE
            // The colour that covers most, but a strong colour counts for more than grey or white
            // and a pale one for less: it is what the pictures stand on, not the picture
            val ground = swatches.maxBy {
                it.population * (.12f + vividness(it.hsl)) * (1f - (it.hsl[2] - .55f).coerceAtLeast(0f) * 1.7f).coerceAtLeast(.1f)
            }
            val accent = swatches
                .filter { it !== ground && it.hsl[2] in .35f..0.9f }
                .maxByOrNull { swatch ->
                    val contrast = hueDistance(swatch.hsl[0], ground.hsl[0]) / 180f + abs(swatch.hsl[2] - ground.hsl[2])
                    vividness(swatch.hsl) * (.25f + contrast)
                }
                ?.takeIf { vividness(it.hsl) > .15f }
            val hsl = ground.hsl
            fun tone(saturation: Float, lightness: Float) =
                colorOfHsl(hsl[0], min(hsl[1], saturation), lightness)
            val accentColor = accent?.rgb ?: tone(.6f, .72f)
            val rest = swatches.sortedByDescending { it.population }
                .map { it.rgb }
                .filter { it != ground.rgb && it != accentColor }
                .take(2)
            val marble = listOf(ground.rgb, tone(.35f, .87f), tone(.7f, .2f), accentColor) + rest
            return BookColors(ground.rgb, accentColor, marble.toIntArray())
        }

        private fun vividness(hsl: FloatArray) = hsl[1] * (1f - abs(hsl[2] - .5f) * 1.5f).coerceAtLeast(0f)

        private fun hueDistance(a: Float, b: Float): Float {
            val distance = abs(a - b) % 360f
            return if (distance > 180f) 360f - distance else distance
        }
    }
}

fun mixColor(from: Int, to: Int, amount: Float): Int = mixChannel(from ushr 24, to ushr 24, amount) shl 24 or
    (mixChannel(from.red, to.red, amount) shl 16) or
    (mixChannel(from.green, to.green, amount) shl 8) or
    mixChannel(from.blue, to.blue, amount)

private fun mixChannel(from: Int, to: Int, amount: Float): Int = (from + (to - from) * amount).toInt()
