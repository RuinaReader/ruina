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

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** How far the status bar reaches into the tab that is shown. Only its marbled paper may lie there. */
val LocalTabTop = compositionLocalOf { 0.dp }

/** Hides what is pushed up behind the status bar. At the top of the page there is only the paper, which may be seen. */
@Composable
fun StatusBarGround(pushed: () -> Int) {
    val top = LocalTabTop.current
    if (top > 0.dp) Box(
        Modifier.fillMaxWidth().height(top)
            .graphicsLayer { alpha = (pushed() / top.toPx()).coerceIn(0f, 1f) * .94f }
            .background(MaterialTheme.colorScheme.background)
    )
}

fun Modifier.statusBarPaddingIfHidden(showStatusBar: Boolean): Modifier =
    if (showStatusBar) this else this.statusBarsPadding()

@Composable
fun statusBarScaffoldContentWindowInsets(showStatusBar: Boolean): WindowInsets =
    if (showStatusBar) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets

@Composable
fun statusBarTopAppBarWindowInsets(showStatusBar: Boolean): WindowInsets =
    if (showStatusBar) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets
