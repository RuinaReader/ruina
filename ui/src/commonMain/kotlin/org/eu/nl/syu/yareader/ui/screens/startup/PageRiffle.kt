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

package org.eu.nl.syu.yareader.ui.screens.startup

import kotlin.math.min

/**
 * Somebody flicks through the pages of a book. They come quickly at first and more and more slowly the longer it takes,
 * until [finish]: then the last few follow quickly again. A page never overtakes the one before it.
 *
 * @param pace shorter than 1 for somebody in a hurry.
 */
internal class PageRiffle(pace: Float) {
    internal class Leaf(val start: Float, val length: Float, val hurryFrom: Float = 0f, val slowerBy: Float = 0f) {
        fun turn(now: Float): Float {
            if (slowerBy == 0f) return angle(progress(now, start, length))
            // The delay starts at the old speed and runs out smoothly.
            val left = 1f - progress(now, hurryFrom, min(length * .5f, start + length - hurryFrom))
            val delay = slowerBy * (now - hurryFrom) * left * left
            return angle(progress(now - delay, start, length))
        }
    }

    private val every = (40f * pace).coerceAtLeast(26f)
    private val length = 380f * pace
    private val inTheAir = ArrayDeque<Leaf>()
    private var next = 0f
    private var started = 0

    /** So many lie on the left. */
    var landed = 0
        private set

    /** When the last page begins to turn; null before [finish]. */
    var lastStart: Float? = null
        private set

    val hasBegun: Boolean get() = started > 0 || next > 0f

    fun begin(at: Float) {
        next = at
    }

    fun advance(now: Float) {
        while (lastStart == null && hasBegun && next <= now) {
            val slower = (started - QUICK).coerceAtLeast(0)
            inTheAir += Leaf(next, min(length * power(1.2f, slower), MAX_LENGTH))
            started++
            // The first few slip off the thumb in pairs.
            val gap = when {
                started == 1 || started > QUICK -> power(1.35f, slower)
                started % 2 == 0 -> .84f
                else -> 1.16f
            }
            next += min(every * gap, MAX_PAUSE)
        }
        while (inTheAir.isNotEmpty() && inTheAir.first().let { now >= it.start + it.length }) {
            inTheAir.removeFirst()
            landed++
        }
    }

    /** What was waited for is there: [count] more pages, and those that are in the air hurry as well. */
    fun finish(now: Float, count: Int) {
        if (lastStart != null) return
        for (i in inTheAir.indices) {
            val leaf = inTheAir[i]
            if (leaf.length > length) {
                val start = now - length * progress(now, leaf.start, leaf.length)
                inTheAir[i] = Leaf(start, length, now, 1f - length / leaf.length)
            }
        }
        var at = maxOf(now, (inTheAir.lastOrNull()?.start ?: 0f) + every)
        repeat(count) {
            inTheAir += Leaf(at, length)
            lastStart = at
            at += every
        }
    }

    /** How much of its way the last page has gone, 0..1. */
    fun lastTurn(now: Float): Float = lastStart?.let { angle(progress(now, it, length)) } ?: 0f

    /** The last page is nearly there. */
    fun isEnding(now: Float): Boolean = lastStart.let { it != null && now >= it + length * .7f }

    /** The backs are seen from oldest to newest, the fronts in the opposite order. */
    inline fun forEach(now: Float, newestFirst: Boolean, draw: (turn: Float, isLast: Boolean) -> Unit) {
        for (i in inTheAir.indices) {
            val leaf = inTheAir[if (newestFirst) inTheAir.lastIndex - i else i]
            val turn = leaf.turn(now)
            if (turn > 0f && turn < 1f) draw(turn, leaf.start == lastStart)
        }
    }

    private fun power(base: Float, times: Int): Float {
        var result = 1f
        repeat(min(times, 30)) { result *= base }
        return result
    }

    private companion object {
        // The middle of the turn already looks fast because the page is seen edge on.
        fun angle(t: Float): Float {
            val ramp = .16f
            val end = min(t, 1f - t)
            val distance = if (end < ramp) end * end / (2f * ramp) else end - ramp / 2f
            val turn = distance / (1f - ramp)
            return mix(if (t < .5f) turn else 1f - turn, easeInOut(t), .5f)
        }

        /** So many follow each other quickly before they get slower. */
        const val QUICK = 7
        const val MAX_PAUSE = 1250f
        const val MAX_LENGTH = 760f
    }
}
