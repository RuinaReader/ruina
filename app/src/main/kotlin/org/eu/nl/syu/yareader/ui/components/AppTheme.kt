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
package org.eu.nl.syu.yareader.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.RuinaTheme

/** The theme, and the icon that was chosen for the app. */
@Composable
fun AppTheme(
    themeMode: SettingsManager.Theme,
    themeColorCode: String,
    customSeedHex: String,
    bookTint: BookTint?,
    appIcon: AppIcon,
    content: @Composable () -> Unit
) = CompositionLocalProvider(LocalAppIcon provides appIcon) {
    RuinaTheme(themeMode, themeColorCode, customSeedHex, bookTint, content)
}
