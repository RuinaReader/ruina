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

import android.content.pm.ActivityInfo
import android.view.KeyEvent
import android.view.WindowManager
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.reader.ReaderActionRegistry
import org.eu.nl.syu.yareader.ui.screens.reader.nameResId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {

    private class Screen(override val smallestWidthDp: Int, val density: Float) : ScreenUnits {
        override fun dpToPx(dp: Int) = dp * density
        override fun spToPx(sp: Float) = sp * density
    }

    private val phone = Screen(411, 2.75f)
    private fun load(store: KeyValueStore, screen: ScreenUnits = phone) = SettingsManager(store, screen)

    // What the first start leaves in the store

    @Test
    fun aNewPhoneGetsTheMarginsOfItsScreen() {
        val store = MemoryStore()
        val settings = load(store)
        assertEquals("Literata", settings.getSetting(PropNames.Engine.PROP_FONT_FACE))
        assertEquals("36", store.getString(PropNames.Engine.PROP_STATUS_FONT_SIZE))
        assertEquals("50", store.getString(PropNames.Engine.PROP_PAGE_MARGIN_LEFT))
        assertEquals("30", store.getString(PropNames.Engine.PROP_PAGE_MARGIN_TOP))
        assertEquals("75", store.getString(PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT))
    }

    @Test
    fun aTabletGetsWiderMargins() {
        val store = MemoryStore()
        load(store, Screen(800, 2f))
        assertEquals("80", store.getString(PropNames.Engine.PROP_PAGE_MARGIN_RIGHT))
        assertEquals("50", store.getString(PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM))
    }

    @Test
    fun textAndMarginsStayAsLargeWhenTheDensityOfTheScreenChanges() {
        val size = PropNames.Engine.PROP_FONT_SIZE
        val margin = PropNames.Engine.PROP_PAGE_MARGIN_LEFT
        val store = MemoryStore()
        load(store, Screen(411, 2f))
        store.change(size to "40")
        load(store, Screen(360, 3f))
        assertEquals("60", store.getString(size))
        assertEquals("60", store.getString(margin))
        assertEquals("39", store.getString(PropNames.Engine.PROP_STATUS_FONT_SIZE))
        load(store, Screen(411, 2f))
        assertEquals("40", store.getString(size))
        assertEquals("40", store.getString(margin))
    }

    @Test
    fun sizesFromBeforeTheDensityWasStoredAreForThisScreen() {
        val store = MemoryStore(PropNames.Engine.PROP_FONT_SIZE to "47", PropNames.Engine.PROP_PAGE_MARGIN_LEFT to "25")
        load(store)
        assertEquals("47", store.getString(PropNames.Engine.PROP_FONT_SIZE))
        assertEquals("25", store.getString(PropNames.Engine.PROP_PAGE_MARGIN_LEFT))
    }

    @Test
    fun aSecondStartChangesNothing() {
        val store = MemoryStore("app.ui.theme" to "DARK", PropNames.Engine.PROP_PAGE_MARGIN_LEFT to "5")
        load(store)
        val before = store.all
        load(store)
        assertEquals(before, store.all)
        assertEquals("DARK", store.getString("app.ui.theme"))
        assertEquals("5", store.getString(PropNames.Engine.PROP_PAGE_MARGIN_LEFT))
    }

    // Settings of older versions

    @Test
    fun oldNamesBecomeNewOnesAndKeepTheirType() {
        val store = MemoryStore("pref_theme" to "DARK", "pref_onboarding_complete" to true, "pref_fullscreen" to "1", "app.fullscreen" to "0")
        load(store)
        assertEquals("DARK", store.getString("app.ui.theme"))
        assertEquals(true, store.all["app.onboarding.complete"])
        // The newer one wins
        assertEquals("0", store.getString("app.fullscreen"))
        assertTrue(store.all.keys.none { it.startsWith("pref_") })
    }

    @Test
    fun theColoursOfTheSystemBecomeThoseOfTheBookOnce() {
        val store = MemoryStore(PropNames.App.THEME_COLOR to "dynamic")
        load(store)
        assertEquals("book", store.getString(PropNames.App.THEME_COLOR))
        store.change(PropNames.App.THEME_COLOR to "dynamic")
        load(store)
        assertEquals("dynamic", store.getString(PropNames.App.THEME_COLOR))
    }

    @Test
    fun loggingEverythingIsTurnedDownOnce() {
        val store = MemoryStore(PropNames.App.LOGGING_LEVEL to "5")
        load(store)
        assertEquals("2", store.getString(PropNames.App.LOGGING_LEVEL))
        store.change(PropNames.App.LOGGING_LEVEL to "5")
        load(store)
        assertEquals("5", store.getString(PropNames.App.LOGGING_LEVEL))
    }

    @Test
    fun theOldDefaultForSpacesIsReplaced() {
        val spaces = PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT
        val old = MemoryStore(spaces to "85")
        load(old)
        assertEquals("75", old.getString(spaces))
        val chosen = MemoryStore(spaces to "85", PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT to "0")
        load(chosen)
        assertEquals("85", chosen.getString(spaces))
    }

    // Saving

    @Test
    fun savingLeavesWhatOthersHaveChanged() {
        val store = MemoryStore("own" to "1", "gone" to "1", "of others" to "old")
        val settings = load(store)
        store.change("of others" to "new")
        settings.setSettings(SRProperties(settings.properties).apply { setProperty("own", "2"); remove("gone") }, false)
        assertEquals("2", store.getString("own"))
        assertEquals("new", store.getString("of others"))
        assertFalse("gone" in store)
        assertNull(settings.getSetting("gone"))
    }

    // Numbers that are in the settings and backups of users

    @Test
    fun theNumbersOfTheKeysAreThoseOfAndroid() {
        val keys = mapOf(
            Keys.DIGIT_2 to KeyEvent.KEYCODE_2, Keys.DIGIT_8 to KeyEvent.KEYCODE_8, Keys.UP to KeyEvent.KEYCODE_DPAD_UP,
            Keys.DOWN to KeyEvent.KEYCODE_DPAD_DOWN, Keys.LEFT to KeyEvent.KEYCODE_DPAD_LEFT, Keys.RIGHT to KeyEvent.KEYCODE_DPAD_RIGHT,
            Keys.CENTER to KeyEvent.KEYCODE_DPAD_CENTER, Keys.VOLUME_UP to KeyEvent.KEYCODE_VOLUME_UP,
            Keys.VOLUME_DOWN to KeyEvent.KEYCODE_VOLUME_DOWN, Keys.CAMERA to KeyEvent.KEYCODE_CAMERA, Keys.MENU to KeyEvent.KEYCODE_MENU,
            Keys.SEARCH to KeyEvent.KEYCODE_SEARCH, Keys.PAGE_UP to KeyEvent.KEYCODE_PAGE_UP, Keys.PAGE_DOWN to KeyEvent.KEYCODE_PAGE_DOWN,
            Keys.ESCAPE to KeyEvent.KEYCODE_ESCAPE
        )
        assertEquals(15, keys.size)
        keys.forEach { (own, android) -> assertEquals(android, own) }
    }

    @Test
    fun theOrderOfTheListsStays() {
        assertEquals(
            listOf(
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            ),
            SettingsManager.ScreenOrientation.entries.map { it.code }
        )
        assertEquals(listOf("None", "Paper", "Slide", "VertSlide"), PageAnimationType.entries.map { it.name })
        assertEquals(listOf("None", "LeftEdge", "RightEdge"), BrightnessControlType.entries.map { it.name })
        assertEquals(listOf("DAYNIGHT", "LIGHT", "DARK"), SettingsManager.Theme.entries.map { it.name })
    }

    @Test
    fun theDefaultIconIsThatOfTheManifest() =
        assertEquals(AppIcon.DEFAULT.code, SettingsManager.Defaults.MAIN[PropNames.App.APP_ICON])

    @Test
    fun everyActionHasAName() {
        val others = listOf(
            ReaderActionRegistry.REPEAT, ReaderActionRegistry.START_SELECTION, ReaderActionRegistry.OPEN_BOOK, ReaderActionRegistry.MENU_MORE
        )
        // One without a name is an error
        for (action in ReaderActionRegistry.AVAILABLE_ACTIONS.toList() + others) action.nameResId
    }

    @Test
    fun screenOrientationCodeFallsBackToSystem() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, AndroidUtils.screenOrientationCode("0"))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, AndroidUtils.screenOrientationCode("1"))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR, AndroidUtils.screenOrientationCode("4"))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER, AndroidUtils.screenOrientationCode("5"))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER, AndroidUtils.screenOrientationCode(null))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER, AndroidUtils.screenOrientationCode("99"))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER, AndroidUtils.screenOrientationCode("bad"))
    }

    @Test
    fun brightnessConvertsBetweenPercentAndWindowValue() {
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, AndroidUtils.windowBrightnessOf(-1), 0.0001f)
        assertEquals(0.01f, AndroidUtils.windowBrightnessOf(0), 0.0001f)
        assertEquals(0.5f, AndroidUtils.windowBrightnessOf(50), 0.0001f)
        assertEquals(1.0f, AndroidUtils.windowBrightnessOf(100), 0.0001f)
        assertEquals(1.0f, AndroidUtils.windowBrightnessOf(150), 0.0001f)

        assertEquals(-1, AndroidUtils.brightnessPercentOf(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE))
        assertEquals(0, AndroidUtils.brightnessPercentOf(0f))
        assertEquals(50, AndroidUtils.brightnessPercentOf(0.5f))
        assertEquals(100, AndroidUtils.brightnessPercentOf(1f))
    }

    @Test
    fun keepScreenOnTimeoutParsesChoicesAndOldValues() {
        assertEquals(null, AndroidUtils.keepScreenOnTimeoutMs(null))
        assertEquals(null, AndroidUtils.keepScreenOnTimeoutMs("0"))
        assertEquals(null, AndroidUtils.keepScreenOnTimeoutMs("bad"))
        assertEquals(null, AndroidUtils.keepScreenOnTimeoutMs("99"))
        assertEquals(60_000L, AndroidUtils.keepScreenOnTimeoutMs("1"))
        assertEquals(120_000L, AndroidUtils.keepScreenOnTimeoutMs("2"))
        assertEquals(300_000L, AndroidUtils.keepScreenOnTimeoutMs("5"))
        assertEquals(Long.MAX_VALUE, AndroidUtils.keepScreenOnTimeoutMs("-1"))
    }
}
