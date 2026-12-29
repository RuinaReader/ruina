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

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.components.book.CoverButton

/**
 * How the app shows that nothing is being remembered.
 *
 * @property isEverywhere whether the eye is on all pages, and not only on Home.
 * @property isGray whether the marbled papers lose their colours.
 */
@Immutable
internal class Incognito(val isOn: Boolean, val isEverywhere: Boolean, val isGray: Boolean, val turnOff: () -> Unit)

internal val LocalIncognito = staticCompositionLocalOf { Incognito(isOn = false, isEverywhere = false, isGray = false, turnOff = {}) }

/** Says that nothing is being remembered, and ends that. It isn't there at other times. */
@Composable
internal fun IncognitoButton(modifier: Modifier = Modifier, isHome: Boolean = false) {
    val incognito = LocalIncognito.current
    if (!incognito.isOn || !(isHome || incognito.isEverywhere)) return
    val context = LocalContext.current
    CoverButton(
        Icons.Outlined.VisibilityOff, stringResource(R.string.incognito_turn_off),
        onClick = {
            incognito.turnOff()
            Toast.makeText(context, R.string.incognito_is_off, Toast.LENGTH_SHORT).show()
        },
        modifier
    )
}
