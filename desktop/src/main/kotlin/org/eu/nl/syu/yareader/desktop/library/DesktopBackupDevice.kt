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

package org.eu.nl.syu.yareader.desktop.library

import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.backup.BackupDevice
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.desktop.window.ScreenScale
import org.eu.nl.syu.yareader.dictionary.WordLookup
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.settings.PropNames.App
import org.eu.nl.syu.yareader.settings.ScreenUnits
import org.eu.nl.syu.yareader.settings.SettingsManager

/** What the program knows about settings from another device. Speech isn't there yet, so its settings stay as they are. */
class DesktopBackupDevice(override val screen: DesktopScreen) : BackupDevice {
    override val isPhone get() = false

    override suspend fun find(setting: String, name: String): String? = when (setting) {
        App.BACKGROUND_IMAGE, App.BACKGROUND_IMAGE_DAY, App.BACKGROUND_IMAGE_NIGHT -> name.takeIf { it in PICTURES }
        App.TTS_ENGINE, App.TTS_VOICE -> null
        // The command itself doesn't come with it
        App.DICTIONARY -> name.takeIf { id -> WordLookup.entries.any { it.id == id && it != WordLookup.COMMAND } }
        else -> name.takeIf { it in fonts() }
    }

    private suspend fun fonts(): Set<String> = BackgroundThread.await {
        ReaderEngineObjectsAccessor.peekEngineObjects()?.engine?.getFontFaceList()?.toSet().orEmpty()
    }

    private companion object {
        val PICTURES = SettingsManager.INTERNAL_BACKGROUNDS.map { it.id } + SettingsManager.BACKGROUND_NONE.id
    }
}

/** @property scale how much larger than usual the desktop wants everything */
class DesktopScreen(val scale: Float) : ScreenUnits {
    /** That of a tablet: a window has margins like one. */
    override val smallestWidthDp get() = 800
    override fun dpToPx(dp: Int) = dp * scale
    override fun spToPx(sp: Float) = sp * scale

    /** What the engine takes by itself is for the narrow pixels of a phone. */
    override val fontSize get() = (FONT_SIZE * scale).roundToInt()
    /** For sizes in points: those of other programs on a computer, not those of a phone. */
    val dpi get() = (ScreenScale.USUAL_DPI * scale).roundToInt()

    private companion object {
        const val FONT_SIZE = 20
    }
}
