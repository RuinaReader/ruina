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

package org.eu.nl.syu.yareader.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard

/** Reads the code that another device shows. */
@Stable
interface CodeCamera {
    val isAllowed: Boolean

    /** Asks the user for the camera. */
    fun ask()

    /** The user has said no before, and only there it can be changed. */
    fun openSettings()

    /** What the camera sees, until there is a code in it. */
    @Composable
    fun Picture(modifier: Modifier, onBroken: () -> Unit, onRead: (String) -> Unit)
}

/**
 * @param onAnswered the user has been asked, and may also have said no.
 * @return null where codes aren't read with a camera.
 */
@Composable
expect fun rememberCodeCamera(onAnswered: () -> Unit): CodeCamera?

/** Whoever has this text can do something with it, so the system isn't to show it around. */
expect fun secretClip(text: String): ClipEntry

/** @return null if something else than text is copied, or nothing. */
expect suspend fun textIn(clipboard: Clipboard): String?

/**
 * The screen stays on while this is shown.
 *
 * @param onGone the user has left this page. Not called when it is only made anew, for example because the device was turned.
 */
@Composable
expect fun StayAwake(onGone: () -> Unit)
