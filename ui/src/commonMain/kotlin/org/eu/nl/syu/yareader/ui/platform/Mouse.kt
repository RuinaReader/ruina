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
package org.eu.nl.syu.yareader.ui.platform

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed

/** The program is mainly used with a mouse, and not with fingers. */
expect val hasMouse: Boolean

/** The right button, or the wheel pressed down: both open the menu of the reader. */
val PointerButtons.isForMenu: Boolean get() = isSecondaryPressed || isTertiaryPressed

/** For a row that goes on to the side: a wheel over it moves it, as long as there is more. To be put before the scrolling. */
expect fun Modifier.wheelToTheSide(state: ScrollableState): Modifier

/** The pointer over an edge that can be moved to the sides. */
expect val sidewaysPointer: PointerIcon

/** Where one is dragged with the mouse, at the right side. Fingers move the page itself. */
@Composable
expect fun BoxScope.PageScrollbar(state: ScrollState)

@Composable
expect fun BoxScope.PageScrollbar(state: LazyListState)

@Composable
expect fun BoxScope.PageScrollbar(state: LazyGridState)
