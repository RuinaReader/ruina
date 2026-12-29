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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMotionTest {
    private fun PageMotion.timeToEnd(step: Long): Long {
        var time = 0L
        while (!isDone && time < 10_000) {
            advance(step)
            time += step
        }
        return time
    }

    @Test
    fun takesEquallyLongOnEveryScreen() {
        for (step in listOf(1L, 4L, 8L, 16L, 33L)) {
            val motion = PageMotion(1080)
            motion.start(isForward = true, speed = 1080 / 300f)
            val time = motion.timeToEnd(step)
            assertTrue("$time ms with a frame each $step ms", time in 300L..300L + 2 * step)
            assertEquals(1080, motion.position)
        }
    }

    @Test
    fun goesBackToTheStart() {
        val motion = PageMotion(1000)
        motion.moveTo(200)
        motion.start(isForward = false, speed = 1f)
        assertEquals(200L, motion.timeToEnd(10))
        assertEquals(0, motion.position)
    }

    @Test
    fun aFlingRunsOut() {
        val motion = PageMotion(100_000)
        motion.start(isForward = true, speed = 2f, acceleration = -0.01f)
        assertTrue(motion.timeToEnd(1) in 190L..210L)
        assertTrue(motion.position in 150..250)
    }

    @Test
    fun staysWithinThePage() {
        val motion = PageMotion(500)
        motion.moveTo(-20)
        assertEquals(0, motion.position)
        motion.moveTo(900)
        assertEquals(500, motion.position)
        assertFalse(motion.isDone)
    }

    @Test
    fun aHitchDoesNotSkipTheTurn() {
        val motion = PageMotion(1000)
        motion.start(isForward = true, speed = 3f)
        motion.advance(5_000)
        assertEquals(150, motion.position)
        assertFalse(motion.isDone)
    }

    @Test
    fun aPageWithoutRoomIsDoneAtOnce() {
        val motion = PageMotion(-1)
        motion.start(isForward = true, speed = 1f)
        motion.advance(8)
        assertTrue(motion.isDone)
    }
}
