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

package org.eu.nl.syu.yareader.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    private var now = 1_000L
    private val timer = SleepTimer { now }

    @Test
    fun getsQuietAndThenIsDueOnce() {
        timer.sleepIn(60_000)
        now += 40_000
        assertEquals(SleepTimer.Step(1f, false), timer.step())
        now += 14_000
        assertEquals(.5f, timer.step().volume, .001f)
        now += 5_990
        assertEquals(.05f, timer.step().volume, .001f)
        now += 10
        assertEquals(SleepTimer.Step(1f, true), timer.step())
        assertNull(timer.goal.value)
        assertEquals(SleepTimer.Step(1f, false), timer.step())
    }

    @Test
    fun theEndOfAChapterIsToldInFull() {
        timer.sleepAtChapterEnd()
        now += 10 * 3_600_000L
        assertEquals(SleepTimer.Step(1f, false), timer.step())
        assertTrue(timer.takeChapterEnd())
        assertFalse(timer.takeChapterEnd())
    }

    @Test
    fun canBeCancelled() {
        timer.sleepIn(1_000)
        timer.cancel()
        now += 5_000
        assertFalse(timer.step().isDue)
    }
}
