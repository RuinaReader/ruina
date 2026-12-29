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

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.components.book.CoverButton

/**
 * How the app shows that nothing is being remembered.
 *
 * @property isEverywhere whether the eye is on all pages, and not only on Home.
 * @property isAlwaysThere whether the eye is also there while it is off, to turn it on.
 * @property isGray whether the marbled papers lose their colours.
 */
@Immutable
internal class Incognito(
    val isOn: Boolean = false,
    val isEverywhere: Boolean = false,
    val isAlwaysThere: Boolean = false,
    val isGray: Boolean = false,
    val onSet: (Boolean) -> Unit = {}
) {
    val hasEye get() = isOn || isAlwaysThere

    val icon get() = if (isOn) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility

    /** What a tap on the eye does. */
    val action get() = if (isOn) R.string.incognito_turn_off else R.string.incognito_turn_on

    fun toggle(context: Context) {
        onSet(!isOn)
        Toast.makeText(context, if (isOn) R.string.incognito_is_off else R.string.incognito_is_on, Toast.LENGTH_SHORT).show()
    }
}

internal val LocalIncognito = staticCompositionLocalOf { Incognito() }

/** Turns the incognito mode on or off, and shows which it is. */
@Composable
internal fun IncognitoButton(modifier: Modifier = Modifier) {
    val incognito = LocalIncognito.current
    if (!incognito.hasEye || !incognito.isEverywhere) return
    val context = LocalContext.current
    CoverButton(incognito.icon, stringResource(incognito.action), onClick = { incognito.toggle(context) }, modifier)
}

/** The same on Home, where it is as high as the status of the sync beside it. */
@Composable
internal fun HomeIncognitoButton() {
    val incognito = LocalIncognito.current
    if (!incognito.hasEye) return
    val context = LocalContext.current
    Surface(
        onClick = { incognito.toggle(context) },
        modifier = Modifier.semantics { role = Role.Button },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.background.copy(alpha = .82f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            Icon(incognito.icon, contentDescription = stringResource(incognito.action), modifier = Modifier.size(18.dp))
        }
    }
}
