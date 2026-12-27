/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureFramingTest {
    private val ratio = 2f / 3f

    @Test
    fun startsWithAsMuchOfThePictureAsPossible() {
        val wide = PictureFraming(3000, 1500, ratio)
        assertEquals(1000f, wide.widthOf(wide.start), .01f)
        assertEquals(1500f, wide.heightOf(wide.start), .01f)
        val tall = PictureFraming(1000, 4000, ratio)
        assertEquals(1000f, tall.widthOf(tall.start), .01f)
        assertEquals(1500f, tall.heightOf(tall.start), .01f)
    }

    @Test
    fun neverLeavesThePicture() {
        for ((width, height) in listOf(3000 to 1500, 1000 to 4000, 200 to 300, 1 to 1)) {
            val framing = PictureFraming(width, height, ratio)
            for (zoom in listOf(.1f, 1f, 2.5f, 100f)) for (pan in listOf(-9999f, 0f, 9999f)) {
                val frame = framing.moved(framing.start, 400f, pan, -pan, zoom, 100f, -50f)
                assertTrue(frame.zoom in 1f..PictureFraming.MAX_ZOOM)
                val halfWidth = framing.widthOf(frame) / 2
                val halfHeight = framing.heightOf(frame) / 2
                assertTrue(frame.centerX - halfWidth >= -.01f && frame.centerX + halfWidth <= width + .01f)
                assertTrue(frame.centerY - halfHeight >= -.01f && frame.centerY + halfHeight <= height + .01f)
            }
        }
    }

    @Test
    fun followsTheFinger() {
        val framing = PictureFraming(3000, 1500, ratio)
        // The frame is 1000 pixels of the picture and 500 on the screen
        val frame = framing.moved(framing.start, 500f, panX = 100f)
        assertEquals(1300f, frame.centerX, .01f)
        assertEquals(750f, frame.centerY, .01f)
    }

    @Test
    fun zoomsAroundTheFingers() {
        val framing = PictureFraming(3000, 1500, ratio)
        val before = framing.start
        val after = framing.moved(before, 500f, zoomBy = 2f, focusX = 120f, focusY = -80f)
        fun under(frame: PictureFrame, x: Float, y: Float): Pair<Float, Float> {
            val pixels = framing.widthOf(frame) / 500f
            return frame.centerX + x * pixels to frame.centerY + y * pixels
        }
        assertEquals(under(before, 120f, -80f).first, under(after, 120f, -80f).first, .01f)
        assertEquals(under(before, 120f, -80f).second, under(after, 120f, -80f).second, .01f)
    }
}
