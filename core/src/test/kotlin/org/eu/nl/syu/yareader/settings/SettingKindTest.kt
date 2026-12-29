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
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingKindTest {

    private fun names(owner: Any): List<String> = owner.javaClass.declaredFields
        .filter { it.type == String::class.java }
        .map { it.isAccessible = true; it.get(owner) as String }
        .map { if (it.endsWith(".")) it + "4" else it }

    /** A new setting has to be put into one of the lists in SettingKind.kt. */
    @Test
    fun everySettingHasAKind() {
        val all = names(PropNames.App) + names(PropNames.Engine) + names(SettingsPrefs) + SettingsManager.Defaults.ALL_PREFS.keys
        assertTrue(all.size > 200)
        assertEquals(emptyList<String>(), all.distinct().filter { SettingKind.of(it) == null })
    }

    @Test
    fun whatMustNotLeaveTheDevice() {
        assertEquals(SettingKind.ThisDevice, SettingKind.of("app.sync.dir"))
        assertEquals(SettingKind.ThisDevice, SettingKind.of("app.onboarding.complete"))
        assertNull(SettingKind.of("something.new"))
    }

    @Test
    fun whatNeedsTranslating() {
        assertEquals(SettingKind.Size, SettingKind.of("crengine.page.margin.left"))
        assertEquals(SettingKind.Named, SettingKind.of("font.face.default"))
        assertEquals(SettingKind.Named, SettingKind.of("app.tts.voice"))
        assertEquals(SettingKind.Key, SettingKind.of("app.key.action.press.long.82"))
        assertEquals(SettingKind.Ordinary, SettingKind.of("app.tapzone.action.tap.long.3"))
        assertTrue(SettingKind.isOnlyForAndroid("app.keys.volume.keys.enabled"))
    }
}
