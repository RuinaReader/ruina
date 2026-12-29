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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class PictureRoomTest {
    private val room = PictureRoom(picture = Size(400f, 200f), window = Size(800f, 800f))

    @Test
    fun aSmallPictureIsEnlargedInTheMiddle() = assertEquals(PicturePlace(2f, Offset(0f, 200f)), room.fit)

    @Test
    fun whatIsUnderTheMouseStaysThere() {
        // It fills the window in both directions already
        val before = room.scaled(room.fit, 5f, Offset(400f, 400f))
        val mouse = Offset(300f, 500f)
        val after = room.scaled(before, 8f, mouse)
        assertEquals((mouse - before.corner) / before.scale, (mouse - after.corner) / after.scale)
    }

    @Test
    fun thereIsNeverAGapAtTheSide() {
        val large = room.scaled(room.fit, 8f, Offset.Zero)
        assertEquals(Offset.Zero, room.moved(large, Offset(9999f, 9999f)).corner)
        assertEquals(Offset(800f - 3200f, 800f - 1600f), room.moved(large, Offset(-9999f, -9999f)).corner)
        // This one is lower than the window
        assertEquals(Offset(0f, 200f), room.moved(room.fit, Offset(50f, 50f)).corner)
    }

    @Test
    fun theSizeHasLimits() {
        assertEquals(PictureRoom.MAX_SCALE, room.scaled(room.fit, 100f, Offset.Zero).scale)
        assertEquals(1f, room.scaled(room.fit, .01f, Offset.Zero).scale)
        val big = PictureRoom(Size(8000f, 8000f), Size(800f, 800f))
        assertEquals(big.fit, big.scaled(big.fit, .01f, Offset.Zero))
        val tiny = PictureRoom(Size(8f, 8f), Size(800f, 800f))
        assertEquals(tiny.fit, tiny.scaled(tiny.fit, 1000f, Offset.Zero))
    }
}
