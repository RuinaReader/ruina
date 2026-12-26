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

import org.eu.nl.syu.yareader.settings.PropNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBarLayoutTest {
    private val usual = StatusBarLayout.fromSwitches { null }

    @Test
    fun startsWithTheTitleInTheCenter() {
        assertEquals(listOf(StatusBarItem.CLOCK, StatusBarItem.BATTERY), usual.left)
        assertEquals(listOf(StatusBarItem.TITLE), usual.center)
        assertEquals(listOf(StatusBarItem.PAGE), usual.right)
    }

    @Test
    fun whatWasSwitchedOffStaysOff() {
        val switches = mapOf(
            PropNames.Engine.PROP_SHOW_BATTERY to false,
            PropNames.Engine.PROP_SHOW_BATTERY_PERCENT to true,
            PropNames.Engine.PROP_SHOW_PAGE_COUNT to false,
            PropNames.Engine.PROP_SHOW_POS_PERCENT to true
        )
        val layout = StatusBarLayout.fromSwitches(switches::get)
        assertEquals(listOf(StatusBarItem.CLOCK), layout.left)
        assertEquals(listOf(StatusBarItem.PERCENT), layout.right)
    }

    @Test
    fun isTheSameAfterSaving() {
        val layout = usual.toggled(StatusBarItem.CHAPTER_LEFT, StatusBarSlot.RIGHT)
        assertEquals(layout, StatusBarLayout.from(layout.toProperties()::get))
    }

    @Test
    fun emptyPartsAreSavedToo() {
        val empty = StatusBarLayout(emptyList(), emptyList(), emptyList())
        assertEquals(StatusBarSlot.entries.map { it.property }.toSet(), empty.toProperties().keys)
        assertEquals(empty, StatusBarLayout.from(empty.toProperties()::get))
    }

    @Test
    fun unknownItemsAreIgnored() {
        val saved = mapOf(StatusBarSlot.LEFT.property to "clock,something new, battery")
        assertEquals(listOf(StatusBarItem.CLOCK, StatusBarItem.BATTERY), StatusBarLayout.from(saved::get).left)
    }

    @Test
    fun itemMovesToAnotherPart() {
        val moved = usual.toggled(StatusBarItem.TITLE, StatusBarSlot.LEFT)
        assertEquals(listOf(StatusBarItem.CLOCK, StatusBarItem.BATTERY, StatusBarItem.TITLE), moved.left)
        assertTrue(moved.center.isEmpty())
    }

    @Test
    fun itemIsTakenOutOfItsPart() {
        val without = usual.toggled(StatusBarItem.TITLE, StatusBarSlot.CENTER)
        assertFalse(StatusBarItem.TITLE in without)
        assertEquals(usual.left, without.left)
    }
}
