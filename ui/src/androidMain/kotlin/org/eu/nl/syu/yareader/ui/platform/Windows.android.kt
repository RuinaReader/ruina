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

import android.app.Activity
import android.os.Build
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

actual fun fullWindowDialog(dismissOnClickOutside: Boolean) =
    DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = dismissOnClickOutside, decorFitsSystemWindows = false)

@Composable
actual fun KeepFullscreen(isFullscreen: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, isFullscreen) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (isFullscreen && window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.statusBars())
            }
        }
        onDispose { }
    }
}

@Composable
actual fun EscapeHandler(enabled: Boolean, onEscape: () -> Unit) = Unit

@OptIn(ExperimentalMaterial3Api::class)
actual fun sheetProperties(hasLightBars: Boolean) =
    ModalBottomSheetProperties(isAppearanceLightStatusBars = hasLightBars, isAppearanceLightNavigationBars = hasLightBars)

/** While a book is open, the system bars have the colour of its page. */
internal var isPageBehindBars = false
    private set

@Suppress("DEPRECATION")
@Composable
actual fun SystemBars(color: Color, colorAfterwards: Color) {
    val view = LocalView.current
    DisposableEffect(view, color, colorAfterwards) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        fun paint(color: Color) {
            window?.statusBarColor = color.toArgb()
            window?.navigationBarColor = color.toArgb()
            controller?.isAppearanceLightStatusBars = color.luminance() > .5f
            controller?.isAppearanceLightNavigationBars = color.luminance() > .5f
        }
        isPageBehindBars = true
        paint(color)
        onDispose {
            isPageBehindBars = false
            paint(colorAfterwards)
        }
    }
}

// From a camera at the side the engine keeps clear anyway
@Composable
actual fun hasCameraInTheMiddle(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val view = LocalView.current
    val width = view.rootView.width
    return view.display?.cutout?.boundingRects.orEmpty().any {
        it.top <= 0 && it.right >= width / 3 && it.left <= width * 2 / 3
    }
}

actual val isDarkKnownFromSystem = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

// Since Android 12
actual val hasSystemColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
