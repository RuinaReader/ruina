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
import androidx.annotation.StyleRes
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource

// What the settings are called on the screen, and which of them this device can do

val SUPPORTED_THEMES = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
    arrayOf(SettingsManager.Theme.DAYNIGHT, SettingsManager.Theme.LIGHT, SettingsManager.Theme.DARK)
else
    arrayOf(SettingsManager.Theme.LIGHT, SettingsManager.Theme.DARK)

val SUPPORTED_THEME_COLORS = listOfNotNull(
    SettingsManager.ThemeColor.BOOK,
    SettingsManager.ThemeColor.ICON,
    // The system has colours of its own since Android 12
    SettingsManager.ThemeColor.DYNAMIC.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
    SettingsManager.ThemeColor.DEFAULT,
    SettingsManager.ThemeColor.CUSTOM
)

val SettingsManager.Lang.nameResId: StringResource
    get() = when (this) {
        SettingsManager.Lang.SYSTEM -> Res.string.as_in_the_system
        SettingsManager.Lang.EN -> Res.string.options_app_locale_en
        SettingsManager.Lang.RU -> Res.string.options_app_locale_ru
    }

val SettingsManager.Theme.nameResId: StringResource
    get() = when (this) {
        SettingsManager.Theme.DAYNIGHT -> Res.string.options_app_ui_theme_day_night
        SettingsManager.Theme.LIGHT -> Res.string.options_app_ui_theme_light
        SettingsManager.Theme.DARK -> Res.string.options_app_ui_theme_dark
    }

val SettingsManager.ThemeColor.nameResId: StringResource
    get() = when (this) {
        SettingsManager.ThemeColor.BOOK -> Res.string.book_colors
        SettingsManager.ThemeColor.ICON -> Res.string.icon_colors
        SettingsManager.ThemeColor.DYNAMIC -> Res.string.dynamic_colors
        SettingsManager.ThemeColor.DEFAULT -> Res.string.default_colors
        SettingsManager.ThemeColor.CUSTOM -> Res.string.custom_colors
    }

val SettingsManager.BookmarkWidth.nameResId: StringResource
    get() = when (this) {
        SettingsManager.BookmarkWidth.THIN -> Res.string.bookmark_width_thin
        SettingsManager.BookmarkWidth.NORMAL -> Res.string.bookmark_width_normal
        SettingsManager.BookmarkWidth.WIDE -> Res.string.bookmark_width_wide
    }

val SettingsManager.OpeningAnimation.nameResId: StringResource
    get() = when (this) {
        SettingsManager.OpeningAnimation.ALL -> Res.string.opening_animation_all
        SettingsManager.OpeningAnimation.BOOKS -> Res.string.opening_animation_books
        SettingsManager.OpeningAnimation.OFF -> Res.string.opening_animation_off
    }

val SettingsManager.LoggingLevel.nameResId: StringResource
    get() = when (this) {
        SettingsManager.LoggingLevel.OFF -> Res.string.logging_level_off
        SettingsManager.LoggingLevel.ERROR -> Res.string.logging_level_error
        SettingsManager.LoggingLevel.WARN -> Res.string.logging_level_warn
        SettingsManager.LoggingLevel.INFO -> Res.string.logging_level_info
        SettingsManager.LoggingLevel.DEBUG -> Res.string.logging_level_debug
        SettingsManager.LoggingLevel.VERBOSE -> Res.string.logging_level_verbose
    }

val SettingsManager.ScreenOrientation.nameResId: StringResource
    get() = when (this) {
        SettingsManager.ScreenOrientation.PORTRAIT -> Res.string.portrait
        SettingsManager.ScreenOrientation.LANDSCAPE -> Res.string.landscape
        SettingsManager.ScreenOrientation.PORTRAIT_REVERSE -> Res.string.reverse_portrait
        SettingsManager.ScreenOrientation.LANDSCAPE_REVERSE -> Res.string.reverse_landscape
        SettingsManager.ScreenOrientation.SENSOR -> Res.string.by_sensor
        SettingsManager.ScreenOrientation.SYSTEM_SENSOR -> Res.string.by_system
    }

@get:StyleRes
val SettingsManager.Theme.themeId: Int
    get() = when (this) {
        SettingsManager.Theme.DAYNIGHT -> R.style.AppTheme_DayNight
        SettingsManager.Theme.LIGHT -> R.style.AppTheme_Light
        SettingsManager.Theme.DARK -> R.style.AppTheme_Dark
    }
