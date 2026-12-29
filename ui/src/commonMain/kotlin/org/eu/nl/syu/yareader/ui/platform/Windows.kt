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

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/** There is room for larger covers, or for two things next to each other. */
val isWideWindow: Boolean
    @Composable @ReadOnlyComposable get() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp

/** There is also room for names beside the pages. */
val isWindowRoomy: Boolean
    @Composable @ReadOnlyComposable get() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 920.dp

/** Whether the desktop prefers dark programs, null if this system answers that by itself or not at all. */
val LocalSystemIsDark = compositionLocalOf<Boolean?> { null }

/**
 * What Escape does before it goes back, where there is a keyboard. Not for the back gesture of Android: there the
 * keyboard on the screen takes the first one.
 */
@Composable
expect fun EscapeHandler(enabled: Boolean, onEscape: () -> Unit)

/** For a dialog that takes the whole window, and also what is behind the bars of the system. */
expect fun fullWindowDialog(dismissOnClickOutside: Boolean = true): DialogProperties

/**
 * To be put into a sheet or dialog. On Android each of them has a window of its own, which brings the status bar of the
 * system back: in fullscreen that would lie on top of the status bar that the page has.
 */
@Composable
expect fun KeepFullscreen(isFullscreen: Boolean)

/** For the sheets in front of a page: the bars of the system keep showing what suits the page. */
@OptIn(ExperimentalMaterial3Api::class)
expect fun sheetProperties(hasLightBars: Boolean): ModalBottomSheetProperties

/** The colour of the bars of the system while this is shown, and the one that they get when it is not shown any more. */
@Composable
expect fun SystemBars(color: Color, colorAfterwards: Color)

/** Whether a camera is cut out of the middle of the upper edge. A status bar there has to go around it. */
@Composable
expect fun hasCameraInTheMiddle(): Boolean

/** Whether the system says if programs should be dark. */
expect val isDarkKnownFromSystem: Boolean

/** The system has colours of its own that programs may use. */
expect val hasSystemColors: Boolean
