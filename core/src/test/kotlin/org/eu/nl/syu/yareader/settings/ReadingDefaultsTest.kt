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

package org.eu.nl.syu.yareader.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingDefaultsTest {

    private val shaping = PropNames.Engine.PROP_FONT_SHAPING
    private val hinting = PropNames.Engine.PROP_FONT_HINTING

    @Test
    fun theFullFeaturesOfAnOldSettingComeBackOnlyOnce() {
        val saved = MemoryStore(mapOf(shaping to "1"))
        ReadingDefaults.updateShaping(saved)
        assertEquals("2", saved.getString(shaping))
        // Chosen later, so it is meant
        saved.change(shaping to "1")
        ReadingDefaults.updateShaping(saved)
        assertEquals("1", saved.getString(shaping))
    }

    @Test
    fun aComputerGetsEvenLetters() {
        for (old in listOf(null, "2")) {
            val saved = MemoryStore(if (old == null) emptyMap() else mapOf(hinting to old))
            ReadingDefaults.updateForComputers(saved)
            assertEquals("2", saved.getString(shaping))
            assertEquals("3", saved.getString(hinting))
            saved.change(hinting to "2")
            ReadingDefaults.updateForComputers(saved)
            assertEquals("2", saved.getString(hinting))
        }
    }

    @Test
    fun whatSomebodyHasChosenStays() {
        val saved = MemoryStore(mapOf(shaping to "1", hinting to "0", SettingsPrefs.PREF_KEY_SHAPING_UPDATED to "1"))
        ReadingDefaults.updateShaping(saved)
        ReadingDefaults.updateForComputers(saved)
        assertEquals("1", saved.getString(shaping))
        assertEquals("0", saved.getString(hinting))
    }

    @Test
    fun theUsualShapingIsNotWritten() {
        val saved = MemoryStore(mapOf(shaping to "0"))
        ReadingDefaults.updateShaping(saved)
        assertNull(saved.getString(shaping))
    }

    @Test
    fun newScreensDefaultToFullShaping() {
        val screen = object : ScreenUnits {
            override val smallestWidthDp = 400
            override fun dpToPx(dp: Int) = dp * 2f
            override fun spToPx(sp: Float) = sp * 2f
        }
        assertEquals("2", ReadingDefaults.forScreen(screen)[shaping])
    }
}
