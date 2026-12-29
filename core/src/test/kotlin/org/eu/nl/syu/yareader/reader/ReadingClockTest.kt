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
import org.junit.Test

class ReadingClockTest {
    private var now = 1000L
    private var isCounted = true
    private var mayBegin = true
    private val stretches = mutableListOf<Long>()
    private val clock = ReadingClock({ isCounted }, { mayBegin }, { now }, stretches::add)

    private fun read(millis: Long) {
        now += millis
    }

    @Test
    fun countsWhileItRuns() {
        clock.reset(5000)
        read(100)
        clock.start()
        read(200)
        clock.start()
        read(300)
        clock.update()
        assertEquals(5500, clock.total)
        read(50)
        clock.stop()
        read(1000)
        clock.stop()
        clock.update()
        assertEquals(5550, clock.total)
        assertEquals(listOf(500L, 50L), stretches)
    }

    @Test
    fun nothingCountsBelowAPanel() {
        clock.start()
        read(10)
        clock.pause()
        read(20)
        // The window comes back to the front, but the panel is still open
        clock.start()
        read(40)
        clock.resume()
        read(80)
        clock.stop()
        assertEquals(90, clock.total)
    }

    @Test
    fun incognitoTimeDoesNotCount() {
        clock.start()
        read(10)
        isCounted = false
        clock.stop()
        clock.start()
        isCounted = true
        read(20)
        clock.stop()
        assertEquals(0, clock.total)
        assertEquals(emptyList<Long>(), stretches)
    }

    @Test
    fun aFinishedBookKeepsItsTime() {
        clock.reset(700)
        mayBegin = false
        clock.start()
        read(10)
        clock.stop()
        assertEquals(700, clock.total)
    }

    @Test
    fun theNumberCanBeChangedWhileItRuns() {
        clock.start()
        read(10)
        clock.setTotal(100)
        read(5)
        clock.stop()
        assertEquals(115, clock.total)
    }
}
