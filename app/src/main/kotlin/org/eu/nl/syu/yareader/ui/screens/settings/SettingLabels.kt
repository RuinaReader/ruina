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

import android.os.Build
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.settings.SettingsManager

// What the settings are called on the screen, and which of them this device can do

val SUPPORTED_THEMES = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
    arrayOf(SettingsManager.Theme.DAYNIGHT, SettingsManager.Theme.LIGHT, SettingsManager.Theme.DARK)
else
    arrayOf(SettingsManager.Theme.LIGHT, SettingsManager.Theme.DARK)

val SUPPORTED_THEME_COLORS = listOfNotNull(
    SettingsManager.ThemeColor.BOOK,
    // The system has colours of its own since Android 12
    SettingsManager.ThemeColor.DYNAMIC.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
    SettingsManager.ThemeColor.DEFAULT,
    SettingsManager.ThemeColor.CUSTOM
)

@get:StringRes
val SettingsManager.Lang.nameResId: Int
    get() = when (this) {
        SettingsManager.Lang.SYSTEM -> R.string.as_in_the_system
        SettingsManager.Lang.EN -> R.string.options_app_locale_en
        SettingsManager.Lang.RU -> R.string.options_app_locale_ru
    }

@get:StringRes
val SettingsManager.Theme.nameResId: Int
    get() = when (this) {
        SettingsManager.Theme.DAYNIGHT -> R.string.options_app_ui_theme_day_night
        SettingsManager.Theme.LIGHT -> R.string.options_app_ui_theme_light
        SettingsManager.Theme.DARK -> R.string.options_app_ui_theme_dark
    }

@get:StringRes
val SettingsManager.ThemeColor.nameResId: Int
    get() = when (this) {
        SettingsManager.ThemeColor.BOOK -> R.string.book_colors
        SettingsManager.ThemeColor.DYNAMIC -> R.string.dynamic_colors
        SettingsManager.ThemeColor.DEFAULT -> R.string.default_colors
        SettingsManager.ThemeColor.CUSTOM -> R.string.custom_colors
    }

@get:StringRes
val SettingsManager.OpeningAnimation.nameResId: Int
    get() = when (this) {
        SettingsManager.OpeningAnimation.ALL -> R.string.opening_animation_all
        SettingsManager.OpeningAnimation.BOOKS -> R.string.opening_animation_books
        SettingsManager.OpeningAnimation.OFF -> R.string.opening_animation_off
    }

@get:StringRes
val SettingsManager.LoggingLevel.nameResId: Int
    get() = when (this) {
        SettingsManager.LoggingLevel.OFF -> R.string.logging_level_off
        SettingsManager.LoggingLevel.ERROR -> R.string.logging_level_error
        SettingsManager.LoggingLevel.WARN -> R.string.logging_level_warn
        SettingsManager.LoggingLevel.INFO -> R.string.logging_level_info
        SettingsManager.LoggingLevel.DEBUG -> R.string.logging_level_debug
        SettingsManager.LoggingLevel.VERBOSE -> R.string.logging_level_verbose
    }

@get:StringRes
val SettingsManager.ScreenOrientation.nameResId: Int
    get() = when (this) {
        SettingsManager.ScreenOrientation.PORTRAIT -> R.string.portrait
        SettingsManager.ScreenOrientation.LANDSCAPE -> R.string.landscape
        SettingsManager.ScreenOrientation.PORTRAIT_REVERSE -> R.string.reverse_portrait
        SettingsManager.ScreenOrientation.LANDSCAPE_REVERSE -> R.string.reverse_landscape
        SettingsManager.ScreenOrientation.SENSOR -> R.string.by_sensor
        SettingsManager.ScreenOrientation.SYSTEM_SENSOR -> R.string.by_system
    }

@get:StyleRes
val SettingsManager.Theme.themeId: Int
    get() = when (this) {
        SettingsManager.Theme.DAYNIGHT -> R.style.AppTheme_DayNight
        SettingsManager.Theme.LIGHT -> R.style.AppTheme_Light
        SettingsManager.Theme.DARK -> R.style.AppTheme_Dark
    }
