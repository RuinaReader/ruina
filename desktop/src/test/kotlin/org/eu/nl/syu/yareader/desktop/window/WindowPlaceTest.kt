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

import java.awt.Dimension
import java.awt.Rectangle
import java.nio.file.Files
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowPlaceTest {
    private val left = Rectangle(0, 0, 1920, 1080)
    private val right = Rectangle(1920, 0, 2560, 1440)

    @Test
    fun `the scale is read from what the desktop writes`() {
        assertEquals(1f, ScreenScale.scaleOf("96"), 0f)
        assertEquals(1.5f, ScreenScale.scaleOf(" 144\n"), 0f)
        for (unusable in listOf(null, "", "abc", "0", "-96", "100000", "NaN")) assertEquals("$unusable", 1f, ScreenScale.scaleOf(unusable), 0f)
    }

    @Test
    fun `a window stays where it was only as long as somebody can take hold of it`() {
        fun isKept(place: Rectangle, vararg screens: Rectangle) = WindowMemory.reachable(place, screens.toList()) == place
        val onTheRight = Rectangle(2000, 100, 1000, 800)
        assertTrue(isKept(onTheRight, left, right))
        assertTrue(!isKept(onTheRight, left))
        assertTrue(isKept(Rectangle(-900, 50, 1000, 800), left))
        assertTrue(!isKept(Rectangle(-950, 50, 1000, 800), left))
        // Its title is above the screen
        assertTrue(!isKept(Rectangle(100, -30, 1000, 800), left))
    }

    @Test
    fun `the first window fits on its screen`() {
        assertEquals(Rectangle(420, 130, 1080, 820), WindowMemory.first(left, 1f))
        assertEquals(1620, WindowMemory.first(right, 1.5f).width)
        for (scale in listOf(1f, 3f)) assertTrue(Rectangle(0, 30, 1024, 570).contains(WindowMemory.first(Rectangle(0, 30, 1024, 570), scale)))
    }

    @Test
    fun `a wrong guess about the frame doesn't change the size`() {
        assertEquals(Dimension(10, -6), WindowMemory.lostToFrame(Dimension(900, 700), Dimension(890, 706)))
        assertEquals(Dimension(), WindowMemory.lostToFrame(Dimension(900, 700), Dimension(1920, 540)))
    }

    @Test
    fun `the place is remembered`() {
        val folder = Files.createTempDirectory("ruina-place-test").toFile()
        try {
            val store = JsonFileStore.open(folder.resolve("window.json"))
            val memory = WindowMemory(store)
            assertNull(memory.place)
            memory.place = Rectangle(-10, 20, 300, 400)
            memory.isMaximized = true
            assertEquals(Rectangle(-10, 20, 300, 400), WindowMemory(store).place)
            assertTrue(WindowMemory(store).isMaximized)
            store.change("place" to "1 2 three")
            assertNull(memory.place)
        } finally {
            folder.deleteRecursively()
        }
    }
}
