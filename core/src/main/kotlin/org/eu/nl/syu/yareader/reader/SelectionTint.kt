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

package org.eu.nl.syu.yareader.reader

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The colour over selected text. It is mixed with the page in a way that leaves the text as it is: on bright paper it is
 * multiplied, like a text marker, and on dark paper it is added like light.
 *
 * @property color what the page is mixed with, opaque
 * @property isLight the page gets brighter ("screen") instead of darker ("multiply")
 */
data class SelectionTint(val color: Int, val isLight: Boolean) {
    /** What becomes of a colour of the page. */
    fun on(color: Int): Int = channels(color, this.color) { page, tint -> if (isLight) page + tint - page * tint else page * tint }

    companion object {
        /** As strong as the text can take it. */
        fun of(paper: Int, ink: Int, accent: Int): SelectionTint {
            val isLight = luminance(ink) > luminance(paper)
            val base = if (isLight) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            val bright = brighten(accent)
            val needed = min(contrast(paper, ink) * KEPT, READABLE)
            return generateSequence(STRONGEST) { it - STEP }.takeWhile { it >= WEAKEST }
                .map { SelectionTint(mix(base, bright, it), isLight) }
                .firstOrNull { contrast(it.on(paper), it.on(ink)) >= needed }
                ?: SelectionTint(mix(base, bright, WEAKEST), isLight)
        }

        /** For what is marked by the engine, which can only use one colour: a bit of that of the text. */
        fun plain(paper: Int, ink: Int): Int = mix(paper, ink, PLAIN)

        private const val STRONGEST = .5f
        private const val WEAKEST = .15f
        private const val STEP = .05f
        private const val PLAIN = .22f
        private const val READABLE = 7f
        private const val KEPT = .6f

        /** As bright as its hue can be: with a dark one, a text marker would only make the paper dirty. */
        private fun brighten(color: Int): Int {
            val most = listOf(16, 8, 0).maxOf { color shr it and 0xFF }
            return if (most == 0) 0xFF808080.toInt() else channels(color, 0) { channel, _ -> channel * 255 / most }
        }

        private fun mix(one: Int, other: Int, part: Float) = channels(one, other) { a, b -> a + (b - a) * part }

        private inline fun channels(one: Int, other: Int, result: (Float, Float) -> Float): Int {
            var color = 0xFF
            for (shift in listOf(16, 8, 0)) {
                val value = result((one shr shift and 0xFF) / 255f, (other shr shift and 0xFF) / 255f)
                color = (color shl 8) or (value * 255 + .5f).toInt().coerceIn(0, 255)
            }
            return color
        }

        private fun luminance(color: Int): Float {
            fun part(shift: Int): Float {
                val value = (color shr shift and 0xFF) / 255f
                return if (value <= .04045f) value / 12.92f else ((value + .055f) / 1.055f).pow(2.4f)
            }
            return .2126f * part(16) + .7152f * part(8) + .0722f * part(0)
        }

        /** From 1 to 21, as WCAG has it. */
        internal fun contrast(one: Int, other: Int): Float {
            val a = luminance(one)
            val b = luminance(other)
            return (max(a, b) + .05f) / (min(a, b) + .05f)
        }
    }
}
