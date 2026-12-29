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

package org.eu.nl.syu.yareader.desktop.window

import org.junit.Assert.assertEquals
import org.junit.Test

class WheelPagesTest {
    private var time = 0L
    private val wheel = WheelPages { time }

    private fun add(vararg lines: Float) = lines.map { wheel.add(it) }

    @Test
    fun eachNotchOfAWheelTurnsAPage() = assertEquals(listOf(1, 1, -1), add(1f, 1f, -1f))

    @Test
    fun touchPadTurnsWhenItHasGoneFarEnough() = assertEquals(listOf(0, 0, 0, 1, 0), add(.25f, .25f, .25f, .25f, .25f))

    @Test
    fun anotherDirectionOrAPauseBeginsAgain() {
        assertEquals(listOf(0, 0, 0), add(.75f, -.5f, .75f))
        time += 1000
        assertEquals(listOf(0, 1), add(.5f, .5f))
    }
}
