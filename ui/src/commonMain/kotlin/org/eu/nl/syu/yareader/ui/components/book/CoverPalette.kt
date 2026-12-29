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

import androidx.compose.ui.graphics.ImageBitmap
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The colours a picture is made of. The same as Palette of AndroidX finds, so that a book looks the same on all systems.
 * ColorCutQuantizer and the conversions are taken from there:
 *
 * Copyright 2017 The Android Open Source Project, licensed under the Apache License, Version 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0). Changed: Kotlin, no filters.
 */

/** @property population how many points have about this colour. */
internal class Swatch(val rgb: Int, val population: Int) {
    val hsl = hslOf(rgb)
}

/** Hue in degrees, saturation and lightness. */
internal fun hslOf(color: Int): FloatArray {
    val r = color.red / 255f
    val g = color.green / 255f
    val b = color.blue / 255f
    val high = max(r, max(g, b))
    val low = min(r, min(g, b))
    val delta = high - low
    val lightness = (high + low) / 2f
    if (delta == 0f) return floatArrayOf(0f, 0f, lightness)
    val hue = when (high) {
        r -> (g - b) / delta % 6f
        g -> (b - r) / delta + 2f
        else -> (r - g) / delta + 4f
    } * 60f % 360f
    val saturation = delta / (1f - abs(2f * lightness - 1f))
    return floatArrayOf((if (hue < 0) hue + 360f else hue).coerceIn(0f, 360f), saturation.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f))
}

internal fun colorOfHsl(hue: Float, saturation: Float, lightness: Float): Int {
    val c = (1f - abs(2 * lightness - 1f)) * saturation
    val m = lightness - .5f * c
    val x = c * (1f - abs(hue / 60f % 2f - 1f))
    val (r, g, b) = when (hue.toInt() / 60) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun channel(value: Float) = (255 * (value + m)).roundToInt().coerceIn(0, 255)
    return rgb(channel(r), channel(g), channel(b))
}

internal val Int.red get() = this shr 16 and 0xFF
internal val Int.green get() = this shr 8 and 0xFF
internal val Int.blue get() = this and 0xFF

internal fun rgb(red: Int, green: Int, blue: Int) = 0xFF shl 24 or (red shl 16) or (green shl 8) or blue

/** At most [count] colours. */
internal fun swatchesOf(picture: ImageBitmap, count: Int): List<Swatch> = ColorCut(samplesOf(picture), count).swatches

/** Some 6000 points of the picture, spread evenly. */
private fun samplesOf(picture: ImageBitmap): IntArray {
    val scale = min(1.0, sqrt(SAMPLES / (picture.width.toDouble() * picture.height)))
    val width = ceil(picture.width * scale).toInt()
    val height = ceil(picture.height * scale).toInt()
    val row = IntArray(picture.width)
    val samples = IntArray(width * height)
    for (y in 0 until height) {
        picture.readPixels(row, startY = nearest(y, height, picture.height), height = 1)
        for (x in 0 until width) samples[y * width + x] = row[nearest(x, width, picture.width)]
    }
    return samples
}

/** The point of the picture in the middle of this one. In between two it is the first, as when Android makes a picture smaller. */
private fun nearest(point: Int, count: Int, length: Int) = ceil((point + .5) * length / count).toInt() - 1

private const val SAMPLES = 6000.0

/** Median cut: the box with the most colours in it is split until there are enough boxes. */
private class ColorCut(pixels: IntArray, limit: Int) {
    private val histogram = IntArray(1 shl BITS * 3)
    private val colors: IntArray
    val swatches: List<Swatch>

    init {
        for (pixel in pixels) histogram[pack(pixel.red shr 8 - BITS, pixel.green shr 8 - BITS, pixel.blue shr 8 - BITS)]++
        colors = histogram.indices.filter { histogram[it] > 0 }.toIntArray()
        swatches = if (colors.size <= limit) colors.map { Swatch(widen(first(it), second(it), third(it)), histogram[it]) } else cut(limit)
    }

    private fun cut(limit: Int): List<Swatch> {
        val boxes = PriorityQueue<Box>(limit) { a, b -> b.volume - a.volume }
        boxes.offer(Box(0, colors.lastIndex))
        while (boxes.size < limit) {
            val box = boxes.poll() ?: break
            // As in the original, which loses this box; there are always more colours than boxes
            if (!box.canSplit) break
            boxes.offer(box.split())
            boxes.offer(box)
        }
        return boxes.map { it.average() }
    }

    private inner class Box(private val lower: Int, private var upper: Int) {
        private var population = 0
        private val low = IntArray(3)
        private val high = IntArray(3)

        init {
            fit()
        }

        val volume get() = (high[0] - low[0] + 1) * (high[1] - low[1] + 1) * (high[2] - low[2] + 1)
        val canSplit get() = upper > lower

        private fun fit() {
            low.fill(Int.MAX_VALUE)
            high.fill(Int.MIN_VALUE)
            population = 0
            for (i in lower..upper) {
                val color = colors[i]
                population += histogram[color]
                for (channel in 0..2) {
                    val value = channelOf(color, channel)
                    low[channel] = min(low[channel], value)
                    high[channel] = max(high[channel], value)
                }
            }
        }

        /** Keeps the lower part, and returns the other. */
        fun split(): Box {
            val middle = middle()
            val other = Box(middle + 1, upper)
            upper = middle
            fit()
            return other
        }

        private fun middle(): Int {
            val lengths = IntArray(3) { high[it] - low[it] }
            val longest = lengths.indices.maxBy { lengths[it] }
            // Sorted by the longest side first
            swap(longest)
            colors.sort(lower, upper + 1)
            swap(longest)
            var count = 0
            for (i in lower..upper) {
                count += histogram[colors[i]]
                if (count >= population / 2) return min(upper - 1, i)
            }
            return lower
        }

        private fun swap(channel: Int) {
            for (i in lower..upper) {
                val color = colors[i]
                colors[i] = when (channel) {
                    0 -> color
                    1 -> pack(second(color), first(color), third(color))
                    else -> pack(third(color), second(color), first(color))
                }
            }
        }

        fun average(): Swatch {
            val sums = IntArray(3)
            var total = 0
            for (i in lower..upper) {
                val color = colors[i]
                total += histogram[color]
                for (channel in 0..2) sums[channel] += histogram[color] * channelOf(color, channel)
            }
            val (r, g, b) = sums.map { (it / total.toFloat()).roundToInt() }
            return Swatch(widen(r, g, b), total)
        }
    }

    private companion object {
        /** Of each channel. */
        const val BITS = 5
        const val MASK = (1 shl BITS) - 1

        fun pack(r: Int, g: Int, b: Int) = r shl BITS * 2 or (g shl BITS) or b
        fun first(color: Int) = color shr BITS * 2 and MASK
        fun second(color: Int) = color shr BITS and MASK
        fun third(color: Int) = color and MASK
        fun channelOf(color: Int, channel: Int) = color shr BITS * (2 - channel) and MASK
        fun widen(r: Int, g: Int, b: Int) = rgb(r shl 8 - BITS, g shl 8 - BITS, b shl 8 - BITS)
    }
}
