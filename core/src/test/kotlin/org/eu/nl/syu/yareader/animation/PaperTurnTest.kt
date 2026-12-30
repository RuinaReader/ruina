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

package org.eu.nl.syu.yareader.animation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperTurnTest {

    /** What can be seen in each column of the window: true for the page that is turned. Checks that no part comes from outside of the page. */
    private fun columns(width: Int, isSpread: Boolean, edge: Int): List<Boolean?> {
        val columns = arrayOfNulls<Boolean>(width)
        PaperTurn(width, isSpread).draw(object : PaperTurn.Sheets {
            override fun part(isTurned: Boolean, left: Int, right: Int, toLeft: Int, toRight: Int) {
                assertTrue("part $left..$right of $width at $edge", left >= 0 && left < right && right <= width + 1)
                for (x in toLeft until toRight) columns[x] = isTurned
            }

            override fun shade(left: Int, right: Int, alpha: Int, isLight: Boolean) {
                assertTrue("shade $left..$right of $width at $edge", left in 0 until right && right <= width && alpha in 0..255)
            }
        }, edge)
        return columns.toList()
    }

    @Test
    fun aTurnedPageLeavesNoHoles() {
        for (width in listOf(301, 1080, 1200)) for (isSpread in listOf(false, true)) for (edge in 0..width) {
            val hole = columns(width, isSpread, edge).indexOf(null)
            assertEquals("hole in $width, spread $isSpread, edge at $edge", -1, hole)
        }
    }

    @Test
    fun itBeginsAndEndsWithAWholePage() {
        for (isSpread in listOf(false, true)) {
            assertEquals(List(600) { true }, columns(600, isSpread, 600))
            assertEquals(List(600) { false }, columns(600, isSpread, 0))
        }
    }

    @Test
    fun theOtherPageIsSeenRightOfTheEdge() {
        assertEquals(List(1000) { it < 400 }, columns(1000, false, 400))
        // Beside a middle, the back of the turned page is the next one
        assertEquals(List(1000) { it < 300 }, columns(1000, true, 300))
        assertEquals(List(1000) { it < 800 }, columns(1000, true, 800))
    }
}
