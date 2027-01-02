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
package org.eu.nl.syu.yareader.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BannerMotionTest {

    private val moments = List(400) { it / 100f }

    @Test
    fun theRibbonComesOutAndStaysOut() {
        assertEquals(1f, Motion.hidden(0f), 0f)
        assertEquals(0f, Motion.hidden(3f), 1e-4f)
        assertTrue(moments.zipWithNext().all { (a, b) -> Motion.hidden(b) <= Motion.hidden(a) })
    }

    @Test
    fun nothingIsWrittenBeforeTheFirstStrokeAndEverythingAfterTwoSeconds() {
        assertEquals(0f, Motion.pen(Motion.FIRST_STROKE), 1e-4f)
        assertEquals(1f, Motion.pen(2.1f), 1e-4f)
        assertTrue(moments.zipWithNext().all { (a, b) -> Motion.pen(b) >= Motion.pen(a) })
    }

    @Test
    fun theRibbonIsHeldByTheBookAndNeverLeavesTheBanner() {
        for (time in moments + 100f) {
            assertEquals(Motion.drawnHeight(78f), Motion.height(78f, time), 1e-4f)
            for (x in 60..262) assertTrue(kotlin.math.abs(Motion.height(x.toFloat(), time)) < 9f)
        }
    }

    @Test
    fun aHandWritesWhatMayBeWrittenAtOnce() {
        val pens = generateSequence(0f) { Motion.follow(it, 1f, 1 / 60f) }.take(180).toList()
        assertTrue(pens.zipWithNext().all { (a, b) -> b in a..a + .014f })
        // Half of it isn't there before half a second, and all after two
        assertTrue(pens[30] < .5f)
        assertEquals(1f, pens[120], .02f)
    }
}
