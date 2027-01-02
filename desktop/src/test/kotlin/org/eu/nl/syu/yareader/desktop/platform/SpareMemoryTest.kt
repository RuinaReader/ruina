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

package org.eu.nl.syu.yareader.desktop.platform

import org.eu.nl.syu.yareader.desktop.platform.SpareMemory.Heap
import org.junit.Assert.assertEquals
import org.junit.Test

class SpareMemoryTest {
    private var heap = heap(60, 20)
    private var cleaned = 0
    private val memory = SpareMemory({ cleaned++; heap = heap(25, 20) }) { heap }

    private fun heap(size: Long, used: Long) = Heap(size shl 20, used shl 20)

    private fun steps(vararg heaps: Heap) = heaps.map { heap = it; memory.step(); cleaned }

    @Test
    fun itWaitsUntilTheProgramRests() {
        assertEquals(listOf(0, 0, 0, 1), steps(heap(300, 100), heap(500, 400), heap(600, 300), heap(600, 300)))
    }

    @Test
    fun whatIsNeededIsLeftAlone() {
        steps(heap(300, 100), heap(300, 100))
        assertEquals(listOf(1, 1, 1, 1), steps(heap(25, 20), heap(25, 20), heap(40, 35), heap(40, 35)))
        assertEquals(listOf(1, 2), steps(heap(90, 80), heap(90, 80)))
    }

    /** An open book may really need it. */
    @Test
    fun itDoesNotTryAgainAndAgain() {
        val memory = SpareMemory({ cleaned++ }) { heap(400, 350) }
        repeat(10) { memory.step() }
        assertEquals(1, cleaned)
    }
}
