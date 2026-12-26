/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2026 YAReader Contributors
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

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ScreenShapeTest {
    private val phone = ScreenShape(
        corners = listOf(
            ScreenShape.Corner(105, 105, 105), ScreenShape.Corner(975, 105, 105),
            ScreenShape.Corner(975, 2235, 105), ScreenShape.Corner(105, 2235, 105)
        ),
        cutouts = listOf(ScreenShape.Cutout(515, 0, 566, 94))
    )

    @Test
    fun hasTheOrderOfTheEngine() {
        assertArrayEquals(
            intArrayOf(105, 105, 105, 975, 105, 105, 975, 2235, 105, 105, 2235, 105),
            phone.cornerValues()
        )
        assertArrayEquals(intArrayOf(515, 0, 566, 94), phone.cutoutValues())
    }

    @Test
    fun isSeenFromThePage() {
        val belowTheTopBar = phone.movedBy(0, 200)
        assertArrayEquals(
            intArrayOf(105, -95, 105, 975, -95, 105, 975, 2035, 105, 105, 2035, 105),
            belowTheTopBar.cornerValues()
        )
        assertArrayEquals(intArrayOf(515, -200, 566, -106), belowTheTopBar.cutoutValues())
    }
}
