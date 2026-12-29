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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.asAwtTransferable
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.IOException

/** Nobody holds a phone in front of the camera of a laptop if the phone can do it better. */
@Composable
actual fun rememberCodeCamera(onAnswered: () -> Unit): CodeCamera? = null

@OptIn(ExperimentalComposeUiApi::class)
actual fun secretClip(text: String): ClipEntry = ClipEntry(StringSelection(text))

@OptIn(ExperimentalComposeUiApi::class)
actual suspend fun textIn(clipboard: Clipboard): String? = try {
    clipboard.getClipEntry()?.asAwtTransferable?.takeIf { it.isDataFlavorSupported(DataFlavor.stringFlavor) }?.getTransferData(DataFlavor.stringFlavor) as? String
} catch (_: UnsupportedFlavorException) {
    null
} catch (_: IOException) {
    // The program that it was copied in has just ended
    null
}

/** The desktop decides that by itself. */
@Composable
actual fun StayAwake(onGone: () -> Unit) {
    val gone by rememberUpdatedState(onGone)
    DisposableEffect(Unit) { onDispose { gone() } }
}
