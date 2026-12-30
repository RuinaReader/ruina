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

import android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon

actual val hasMouse = false

actual fun Modifier.wheelToTheSide(state: ScrollableState): Modifier = this

actual val sidewaysPointer: PointerIcon = PointerIcon(TYPE_HORIZONTAL_DOUBLE_ARROW)

@Composable
actual fun BoxScope.PageScrollbar(state: ScrollState) = Unit

@Composable
actual fun BoxScope.PageScrollbar(state: LazyListState) = Unit

@Composable
actual fun BoxScope.PageScrollbar(state: LazyGridState) = Unit
