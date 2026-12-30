/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.animation

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A page that is turned like one of paper: it bends where it is lifted. Only the geometry, each system draws it in its own way.
 *
 * @param isSpread there are two pages beside each other, and one of them is turned
 */
class PaperTurn(private val width: Int, private val isSpread: Boolean) {

    /** Draws upright stripes, as high as the page. */
    interface Sheets {
        /** @param isTurned of the page that is lifted, else of the one that lies below it */
        fun part(isTurned: Boolean, left: Int, right: Int, toLeft: Int, toRight: Int)

        /** @param alpha up to 255, of white or of black */
        fun shade(left: Int, right: Int, alpha: Int, isLight: Boolean)
    }

    /** @param edge how far the page still reaches from the left: from [width] to 0 for the next page, the other way for the one before */
    fun draw(sheets: Sheets, edge: Int) {
        val middle = if (isSpread) width / 2 else 0
        if (edge < middle) {
            sheets.flat(true, 0, edge)
            // Its back
            sheets.bent(false, 0, middle, edge, middle, isMirrored = true)
            sheets.flat(false, middle, width)
        } else {
            sheets.flat(true, 0, middle)
            sheets.bent(true, middle, width, middle, edge, isMirrored = false)
            sheets.flat(false, edge, width)
        }
        if (edge in 1 until width) sheets.shadow(edge, edge + width / 10)
    }

    private fun Sheets.flat(isTurned: Boolean, left: Int, right: Int) {
        if (left < right) part(isTurned, left, right, left, right)
    }

    /**
     * The page goes up around a cylinder at the side where it is lifted.
     *
     * @param isMirrored it is lifted at its left side
     */
    private fun Sheets.bent(isTurned: Boolean, left: Int, right: Int, toLeft: Int, toRight: Int, isMirrored: Boolean) {
        val whole = (right - left).toFloat()
        val seen = (toRight - toLeft).toFloat()
        if (seen <= 0f || whole <= 0f) return
        val radius = whole * BENT_PART
        val hidden = whole - seen
        // Between which angles of the cylinder it is seen, and how much still lies flat
        var from = 0f
        var to = QUARTER
        var flat = seen - radius
        if (hidden < radius * (QUARTER - 1f)) {
            to = angleThatHides(hidden / radius)
            flat = seen - radius * sin(to)
        } else if (flat < 0f) {
            from = asin((1f - seen / radius).coerceIn(0f, 1f))
            flat = 0f
        }

        fun stripe(source: Float, sourceEnd: Float, target: Float, targetEnd: Float): Pair<Int, Int> {
            val a = target.roundToInt()
            val b = targetEnd.roundToInt()
            val at = if (isMirrored) toRight - b to toRight - a else toLeft + a to toLeft + b
            if (a < b) {
                val s = source.roundToInt()
                val e = max(sourceEnd.roundToInt(), s + 1)
                if (isMirrored) part(isTurned, right - e, right - s, at.first, at.second) else part(isTurned, left + s, left + e, at.first, at.second)
            }
            return at
        }
        if (flat > 0f) stripe(0f, flat, 0f, flat)
        val parts = (min(radius, seen) / STRIPE).toInt() + 1
        for (i in 0 until parts) {
            val a = from + (to - from) * i / parts
            val b = from + (to - from) * (i + 1) / parts
            val (x, end) = stripe(
                flat + radius * (a - from), flat + radius * (b - from),
                flat + radius * (sin(a) - sin(from)), flat + radius * (sin(b) - sin(from))
            )
            if (x < end) shade(x, end, (a / QUARTER * STRONGEST).toInt(), isLight = !isMirrored)
        }
    }

    private fun Sheets.shadow(left: Int, right: Int) {
        for (i in 0 until SHADOW_PARTS) {
            val a = left + (right - left) * i / SHADOW_PARTS
            val b = min(left + (right - left) * (i + 1) / SHADOW_PARTS, width)
            if (a < b) shade(a, b, STRONGEST / 2 - STRONGEST * 2 / 5 * i / SHADOW_PARTS, isLight = false)
        }
    }

    private companion object {
        const val QUARTER = (PI / 2).toFloat()

        /** The radius of the cylinder, as a part of the page. */
        const val BENT_PART = .3f

        /** In pixels. */
        const val STRIPE = 5f
        const val SHADOW_PARTS = 104
        const val STRONGEST = 96

        /** Seen from above, a page around a cylinder of radius 1 is shorter by its angle less the sine of it. */
        fun angleThatHides(length: Float): Float {
            var low = 0f
            var high = QUARTER
            repeat(16) {
                val middle = (low + high) / 2
                if (middle - sin(middle) < length) low = middle else high = middle
            }
            return high
        }
    }
}
