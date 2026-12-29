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
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.DialogProperties

actual fun fullWindowDialog(dismissOnClickOutside: Boolean) =
    DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = dismissOnClickOutside)

@Composable
actual fun KeepFullscreen(isFullscreen: Boolean) = Unit

@Composable
actual fun EscapeHandler(enabled: Boolean, onEscape: () -> Unit) = BackHandler(enabled, onEscape)

@OptIn(ExperimentalMaterial3Api::class)
actual fun sheetProperties(hasLightBars: Boolean) = ModalBottomSheetProperties()

@Composable
actual fun SystemBars(color: Color, colorAfterwards: Color) = Unit

@Composable
actual fun hasCameraInTheMiddle() = false

actual val isDarkKnownFromSystem = true

actual val hasSystemColors = false
