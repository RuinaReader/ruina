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
import android.graphics.Color
import androidx.annotation.WorkerThread
import androidx.compose.runtime.Immutable
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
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
internal class BookColors(val ground: Int, val accent: Int, val marble: IntArray) {
    private val hue = FloatArray(3).also { ColorUtils.colorToHSL(ground, it) }

    /** The ground colour in another lightness, and at most as saturated as [saturation]. */
    fun ground(saturation: Float, lightness: Float): Int {
        // Dark yellow is olive; the shadow of something yellow is brown
        val shade = if (lightness < .35f && hue[0] in 38f..72f) 28f else hue[0]
        return ColorUtils.HSLToColor(floatArrayOf(shade, min(hue[1], saturation), lightness))
    }

    /** The cloth of the back cover. */
    val board = ground(.8f, .16f)

    /** Something that stays the same for a book, so that its marbling does too. */
    val seed: Float
        get() = hue[0] % 7f

    companion object {
        val HOUSE = BookColors(
            ground = Color.rgb(0x1C, 0x2F, 0x60),
            accent = Color.rgb(0xF0, 0xC2, 0x6B),
            marble = intArrayOf(
                Color.rgb(0xC9, 0x48, 0x3E), Color.rgb(0xF0, 0xE8, 0xCD), Color.rgb(0x1C, 0x2F, 0x60),
                Color.rgb(0xF0, 0xC2, 0x6B), Color.rgb(0x8E, 0x2B, 0x3A)
            )
        )

        @WorkerThread
        fun of(cover: Bitmap): BookColors {
            val swatches = Palette.from(cover).maximumColorCount(14).resizeBitmapArea(6000).clearFilters().generate().swatches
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
                ColorUtils.HSLToColor(floatArrayOf(hsl[0], min(hsl[1], saturation), lightness))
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

internal fun mixColor(from: Int, to: Int, amount: Float): Int = Color.argb(
    mixChannel(Color.alpha(from), Color.alpha(to), amount),
    mixChannel(Color.red(from), Color.red(to), amount),
    mixChannel(Color.green(from), Color.green(to), amount),
    mixChannel(Color.blue(from), Color.blue(to), amount)
)

private fun mixChannel(from: Int, to: Int, amount: Float): Int = (from + (to - from) * amount).toInt()
