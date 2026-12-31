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

package org.eu.nl.syu.yareader.backup

import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.settings.MemoryStore
import org.eu.nl.syu.yareader.settings.PropNames.App
import org.eu.nl.syu.yareader.settings.PropNames.Engine
import org.eu.nl.syu.yareader.settings.ScreenUnits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BackupSettingsTest {

    private class Device(private val density: Float, override val isPhone: Boolean, vararg names: String) : BackupDevice {
        private val known = names.toSet()
        override val screen = object : ScreenUnits {
            override val smallestWidthDp get() = 400
            override fun dpToPx(dp: Int) = dp * density
            override fun spToPx(sp: Float) = sp * density
        }
        override suspend fun find(setting: String, name: String) = name.takeIf { it in known }
    }

    private val phone = Device(2.75f, isPhone = true, "Literata", "Mine")
    private val computer = Device(1f, isPhone = false, "Literata")

    private val onPhone = MemoryStore(
        Engine.PROP_FONT_SIZE to "47", Engine.PROP_PAGE_MARGIN_LEFT to "50", App.FULLSCREEN to "1", App.THEME_COLOR to "DYNAMIC",
        Engine.PROP_FONT_FACE to "Mine", Engine.PROP_FALLBACK_FONT_FACES to "Mine; Literata", "app.key.action.press.92" to "PAGE_UP",
        App.SYNC_DIR to "content://folder", App.ONBOARDING_COMPLETE to "1", App.LOGGING_LEVEL to "2", "something.new" to "x",
        "app.ui.theme.color.book.offered" to "1",
    )

    /** As if it had been written to a file and read. */
    private fun BackupSettings.inFile() = BackupSettings.read(values, sizes, BackupFile.VERSION)

    @Test
    fun theSamePhoneGetsTheSame() = runBlocking {
        val changes = BackupSettings.of(onPhone, phone).inFile().changesFor(phone)
        val expected = onPhone.all - listOf(App.SYNC_DIR, App.ONBOARDING_COMPLETE, App.LOGGING_LEVEL, "something.new", "app.ui.theme.color.book.offered")
        assertEquals(expected + (Engine.PROP_FALLBACK_FONT_FACES to "Mine;Literata"), changes)
    }

    @Test
    fun anotherScreenGetsTheSameSize() = runBlocking {
        val changes = BackupSettings.of(onPhone, phone).inFile().changesFor(computer)
        assertEquals("17", changes[Engine.PROP_FONT_SIZE])
        assertEquals("one that the engine knows", "20", changes[Engine.PROP_PAGE_MARGIN_LEFT])
        assertFalse("this font isn't there", Engine.PROP_FONT_FACE in changes)
        assertEquals("Literata", changes[Engine.PROP_FALLBACK_FONT_FACES])
        assertEquals("PAGE_UP", changes["app.key.action.press.92"])
    }

    @Test
    fun toTheComputerAndBack() = runBlocking {
        val store = MemoryStore()
        store.change(BackupSettings.of(onPhone, phone).inFile().changesFor(computer))
        val fromComputer = BackupSettings.of(store, computer).inFile()
        assertFalse("older apps would take it for pixels of a phone", Engine.PROP_FONT_SIZE in fromComputer.values)
        val back = fromComputer.changesFor(phone)
        assertEquals("47", back[Engine.PROP_FONT_SIZE])
        assertEquals("50", back[Engine.PROP_PAGE_MARGIN_LEFT])
        assertEquals("1", back[App.FULLSCREEN])
    }

    @Test
    fun olderFilesHaveOnlyPixelsAndOldNames() = runBlocking {
        val old = BackupSettings.read(
            mapOf("pref_theme" to "DARK", "pref_language" to "ru", App.LOCALE to "en", Engine.PROP_FONT_SIZE to "47", App.SYNC_DIR to "content://x",
                Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT to "85"),
            null, version = 3
        )
        assertEquals(mapOf(App.THEME to "DARK", App.LOCALE to "en", Engine.PROP_FONT_SIZE to "47"), old.changesFor(phone))
        assertFalse("nobody knows how large that was", Engine.PROP_FONT_SIZE in old.changesFor(computer))
    }

    @Test
    fun sizesThatMakeNoSenseAreLeftOut() = runBlocking {
        val sizes = mapOf(Engine.PROP_FONT_SIZE to Float.NaN, Engine.PROP_STATUS_FONT_SIZE to -3f, App.SYNC_DIR to 3f)
        assertEquals(emptyMap<String, Any?>(), BackupSettings.read(emptyMap(), sizes, 4).changesFor(phone))
    }

    @Test
    fun removedDeadSettingsInOldBackupsAreIgnored() = runBlocking {
        val old = BackupSettings.read(
            mapOf(
                "app.night.mode" to "1",
                "app.toolbar.location" to "2",
                "app.selection.action" to "copy",
                "pref_toolbar_position" to "1",
                App.FULLSCREEN to "1",
            ),
            null,
            version = 3
        )
        assertEquals(mapOf(App.FULLSCREEN to "1"), old.changesFor(phone))
    }
}
