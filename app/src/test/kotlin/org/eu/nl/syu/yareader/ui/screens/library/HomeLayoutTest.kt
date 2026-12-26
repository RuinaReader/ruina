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

package org.eu.nl.syu.yareader.ui.screens.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    @Test
    fun withoutASettingEverythingIsWhereItWas() {
        val layout = HomeLayout.of(null)
        assertEquals(listOf(HomePart.AlsoOpen, HomePart.ThisWeek, HomePart.NewBooks), layout.movable)
        assertTrue(HomePart.entries.filter { it != HomePart.NewBooks }.all(layout::shows))
        assertFalse(layout.shows(HomePart.NewBooks))
    }

    @Test
    fun orderAndSwitchesAreKept() {
        val layout = HomeLayout.of(null).with(HomePart.Passage, false).with(HomePart.NewBooks, true).move(HomePart.NewBooks, HomePart.AlsoOpen)
        val again = HomeLayout.of(layout.toString())
        assertEquals(listOf(HomePart.NewBooks, HomePart.AlsoOpen, HomePart.ThisWeek), again.movable)
        assertTrue(again.shows(HomePart.NewBooks))
        assertFalse(again.shows(HomePart.Passage))
        assertEquals(layout.toString(), again.toString())
    }

    @Test
    fun movesInBothDirections() {
        val layout = HomeLayout.of(null)
        assertEquals(listOf(HomePart.ThisWeek, HomePart.AlsoOpen, HomePart.NewBooks), layout.move(HomePart.AlsoOpen, HomePart.ThisWeek).movable)
        assertEquals(listOf(HomePart.ThisWeek, HomePart.AlsoOpen, HomePart.NewBooks), layout.move(HomePart.ThisWeek, HomePart.AlsoOpen).movable)
        assertEquals("only among each other", layout.toString(), layout.move(HomePart.AlsoOpen, HomePart.CurrentBook).toString())
    }

    @Test
    fun settingsOfOtherVersionsDoNoHarm() {
        val layout = HomeLayout.of("week, something,-open,week,,current")
        assertEquals(listOf(HomePart.ThisWeek, HomePart.AlsoOpen, HomePart.NewBooks), layout.movable)
        assertFalse(layout.shows(HomePart.AlsoOpen))
        assertTrue("newer than the setting", layout.shows(HomePart.SyncStatus))
    }
}
