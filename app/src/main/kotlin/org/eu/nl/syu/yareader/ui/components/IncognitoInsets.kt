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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

fun Modifier.statusBarPaddingIfHidden(showStatusBar: Boolean): Modifier =
    if (showStatusBar) this else this.statusBarsPadding()

@Deprecated("Use statusBarPaddingIfHidden")
fun Modifier.incognitoStatusBarsPadding(showIncognitoStrip: Boolean): Modifier =
    if (showIncognitoStrip) this else this.statusBarsPadding()

@Composable
fun statusBarScaffoldContentWindowInsets(showStatusBar: Boolean): WindowInsets =
    if (showStatusBar) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets

@Deprecated("Use statusBarScaffoldContentWindowInsets")
@Composable
fun incognitoScaffoldContentWindowInsets(showIncognitoStrip: Boolean): WindowInsets =
    if (showIncognitoStrip) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets

@Composable
fun statusBarTopAppBarWindowInsets(showStatusBar: Boolean): WindowInsets =
    if (showStatusBar) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets

@Deprecated("Use statusBarTopAppBarWindowInsets")
@Composable
fun incognitoTopAppBarWindowInsets(showIncognitoStrip: Boolean): WindowInsets =
    if (showIncognitoStrip) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets

@Composable
fun IncognitoModeStrip(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.statusBarsPadding(),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(Res.string.incognito_mode),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
