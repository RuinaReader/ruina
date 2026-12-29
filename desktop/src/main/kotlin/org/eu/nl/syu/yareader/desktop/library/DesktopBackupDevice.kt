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

import org.eu.nl.syu.yareader.backup.BackupDevice
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.settings.PropNames.App
import org.eu.nl.syu.yareader.settings.ScreenUnits
import org.eu.nl.syu.yareader.settings.SettingsManager

/** What the program knows about settings from another device. Speech and dictionaries aren't there yet, so theirs stay as they are. */
object DesktopBackupDevice : BackupDevice {
    override val isPhone get() = false

    override val screen = object : ScreenUnits {
        // Until there is a window that knows better
        override val smallestWidthDp get() = 800
        override fun dpToPx(dp: Int) = dp.toFloat()
        override fun spToPx(sp: Float) = sp
    }

    private val PICTURES = SettingsManager.INTERNAL_BACKGROUNDS.map { it.id } + SettingsManager.BACKGROUND_NONE.id

    override suspend fun find(setting: String, name: String): String? = when (setting) {
        App.BACKGROUND_IMAGE, App.BACKGROUND_IMAGE_DAY, App.BACKGROUND_IMAGE_NIGHT -> name.takeIf { it in PICTURES }
        App.TTS_ENGINE, App.TTS_VOICE, App.DICTIONARY -> null
        else -> name.takeIf { it in fonts() }
    }

    private suspend fun fonts(): Set<String> = BackgroundThread.await {
        ReaderEngineObjectsAccessor.peekEngineObjects()?.engine?.getFontFaceList()?.toSet().orEmpty()
    }
}
