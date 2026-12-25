/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

object LibraryUiDefaults {
    const val BOOK_COVER_ASPECT_RATIO = 2f / 3f
    const val COVER_WARMUP_MAX_ITEMS = 24

    val RECENT_COVER_HEIGHT: Dp = 90.dp
    val BOOK_INFO_COVER_HEIGHT: Dp = 140.dp
    val BOOK_OVERVIEW_COVER_HEIGHT: Dp = 280.dp

    val AUDIOBOOK_COVER_HEIGHT: Dp = 96.dp

    /** The width for which the covers on the shelf are loaded. */
    fun shelfCoverWidth(isWide: Boolean): Dp = if (isWide) 160.dp else 120.dp

    fun coverRequestSizePx(density: Density, coverHeight: Dp): Pair<Int, Int> {
        val heightPx = with(density) { coverHeight.roundToPx() }
        val widthPx = max(1, (heightPx * BOOK_COVER_ASPECT_RATIO).toInt())
        return Pair(widthPx, max(1, heightPx))
    }
}
