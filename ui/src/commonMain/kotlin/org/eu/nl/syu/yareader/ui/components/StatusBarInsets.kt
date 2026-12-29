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
import androidx.compose.runtime.Composable

fun Modifier.statusBarPaddingIfHidden(showStatusBar: Boolean): Modifier =
    if (showStatusBar) this else this.statusBarsPadding()

@Composable
fun statusBarScaffoldContentWindowInsets(showStatusBar: Boolean): WindowInsets =
    if (showStatusBar) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets

@Composable
fun statusBarTopAppBarWindowInsets(showStatusBar: Boolean): WindowInsets =
    if (showStatusBar) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets
