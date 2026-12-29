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

package org.eu.nl.syu.yareader.ui.screens.settings

import androidx.annotation.StyleRes
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.settings.SettingsManager

@get:StyleRes
val SettingsManager.Theme.themeId: Int
    get() = when (this) {
        SettingsManager.Theme.DAYNIGHT -> R.style.AppTheme_DayNight
        SettingsManager.Theme.LIGHT -> R.style.AppTheme_Light
        SettingsManager.Theme.DARK -> R.style.AppTheme_Dark
    }
