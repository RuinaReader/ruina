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

package org.eu.nl.syu.yareader.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The buttons that close the window and so on, where they are not in a title bar but beside the top row of each page. */
class WindowButtons {
    /** How much room they take at the end of that row. */
    var width by mutableStateOf(0.dp)

    /** Their colour on the paper of a book, null for that of the theme. */
    var ink by mutableStateOf<Color?>(null)
}

/** Null if the system has a title bar for them. */
val LocalWindowButtons = staticCompositionLocalOf<WindowButtons?> { null }

/** What lies on a page beside them is as high as they are. @param usual how high it is without them */
@Composable
fun besideWindowButtonsHeight(usual: Dp): Dp = if (LocalWindowButtons.current == null) usual else WINDOW_BUTTONS_HEIGHT

val WINDOW_BUTTONS_HEIGHT = 40.dp

/** @param usual the space that is there without them, too */
@Composable
fun Modifier.besideWindowButtons(usual: Dp = 0.dp): Modifier {
    val width = LocalWindowButtons.current?.width ?: 0.dp
    return padding(end = if (width > 0.dp) width + 8.dp else usual)
}

/** They are on the paper of a book for as long as this is there. */
@Composable
fun WindowButtonsOnPaper(ink: Color) {
    val buttons = LocalWindowButtons.current ?: return
    DisposableEffect(buttons, ink) {
        buttons.ink = ink
        onDispose { buttons.ink = null }
    }
}
