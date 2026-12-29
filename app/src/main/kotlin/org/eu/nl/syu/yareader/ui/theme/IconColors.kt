/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import org.eu.nl.syu.yareader.AppIcon

/**
 * What an icon lends to the app, for those who want both to match. The colours are those of its drawing.
 *
 * @property marble the paper on top of the pages that aren't about a book.
 */
@Immutable
internal class IconColors(val tint: BookTint, val marble: IntArray) {
    private constructor(ground: Long, accent: Long, vararg paper: Long) :
        this(BookTint(ground.toInt(), accent.toInt()), paper.map { it.toInt() }.toIntArray())

    companion object {
        private val MIDNIGHT = IconColors(0xFF1B2438, 0xFFC39A54, 0xFF3A4A6E, 0xFFE9E2D3, 0xFFC39A54, 0xFFCFC6B8, 0xFF87704A)
        private val FOREST = IconColors(0xFF23382F, 0xFF94AE78, 0xFF3F5E50, 0xFFE3E5D6, 0xFF94AE78, 0xFFC5CDB8, 0xFF6B845E)
        private val PLUM = IconColors(0xFF33283F, 0xFFA68CC4, 0xFF594C6E, 0xFFE4DDE8, 0xFFA68CC4, 0xFFCBC1D3, 0xFF7D6894)

        fun of(icon: AppIcon): IconColors = when (icon) {
            AppIcon.FOREST -> FOREST
            AppIcon.PLUM -> PLUM
            else -> MIDNIGHT
        }
    }
}

/** Paper in the colours of the app: they are close to each other, because it lies behind a title and not around a book. */
internal fun ColorScheme.marble(): IntArray = listOf(
    primaryContainer, lerp(background, onBackground, .06f), lerp(primary, primaryContainer, .45f), secondaryContainer, tertiaryContainer
).map { it.toArgb() }.toIntArray()

/** The marbled paper of the pages that aren't about a book. */
internal val LocalMarble = staticCompositionLocalOf { intArrayOf() }
