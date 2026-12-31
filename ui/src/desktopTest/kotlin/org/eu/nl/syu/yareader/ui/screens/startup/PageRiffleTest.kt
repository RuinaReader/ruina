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

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRiffleTest {
    @Test
    fun neighboursKeepTheirOrderFromTheFoldToTheEdge() {
        val page = Rect(0f, 0f, 329f, 470f)
        val leaf = LeafMesh()
        val previous = FloatArray(leaf.xs.size)
        for (body in listOf(0f, .5f, 1f)) {
            previous.fill(page.width)
            for (step in 0..1000) {
                val turn = step / 1000f
                assertTrue(leaf.placePage(page, turn, 1457f, body, back = turn >= .5f))
                for (i in previous.indices) {
                    val x = leaf.xs[i]
                    if (x > previous[i] + .001f) {
                        throw AssertionError("At $turn, vertex $i went from ${previous[i]} to $x")
                    }
                    previous[i] = x
                }
            }
        }
    }

    @Test
    fun theSpineTurnsBeforeTheTip() {
        val page = Rect(0f, 0f, 329f, 470f)
        val leaf = LeafMesh()
        assertTrue(leaf.placePage(page, .5f, 1457f, 1f, back = true))
        assertTrue(leaf.edgeX < page.left)
        assertTrue(leaf.placePage(page, .5f, 1457f, 1f, back = false))
        assertTrue(leaf.edgeX > page.left)
    }

    @Test
    fun pagesKeepTheirOrderEvenWhenTheyHurry() {
        for (pace in listOf(.5f, 1f)) {
            for (ready in listOf(300, 610, 1200, 2200, 3400)) {
                val riffle = PageRiffle(pace)
                riffle.begin(180f * pace)
                for (ms in 0..ready + 750) {
                    val now = ms.toFloat()
                    riffle.advance(now)
                    if (ms == ready) riffle.finish(now, if (pace == 1f) 7 else 3)
                    var oldest = 1f
                    var newest = 0f
                    riffle.forEach(now, newestFirst = false) { turn, _ ->
                        assertTrue(turn <= oldest)
                        oldest = turn
                    }
                    riffle.forEach(now, newestFirst = true) { turn, _ ->
                        assertTrue(turn >= newest)
                        newest = turn
                    }
                }
            }
        }
    }

    @Test
    fun aSlowPagePicksUpSpeedWithoutAJump() {
        val riffle = PageRiffle(.5f)
        riffle.begin(90f)
        val now = 2200f
        riffle.advance(now)
        fun first(at: Float): Float {
            var turn = 0f
            riffle.forEach(at, newestFirst = false) { t, _ -> turn = maxOf(turn, t) }
            return turn
        }
        val before = first(now - 1f)
        val at = first(now)
        assertTrue(at > before)
        riffle.finish(now, 3)
        assertEquals(at, first(now), .00001f)
        assertEquals(at - before, first(now + 1f) - at, .0002f)
    }
}
