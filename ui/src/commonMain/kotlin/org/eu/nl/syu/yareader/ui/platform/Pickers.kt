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

import androidx.compose.runtime.Composable
import org.eu.nl.syu.yareader.extensions.ChosenFile

/**
 * Lets the user choose a folder for the library.
 *
 * @param onPicked gets its address: that of a document tree on Android, a path elsewhere. Not called if none was chosen.
 * @return opens the picker
 */
@Composable
expect fun rememberFolderPicker(onPicked: (String) -> Unit): () -> Unit

/** @param onPicked gets an address for `loadPicture`. */
@Composable
expect fun rememberPicturePicker(onPicked: (String) -> Unit): () -> Unit

/** @param onPicked gets the address of a backup, or of any other file: their names say little. */
@Composable
expect fun rememberBackupPicker(onPicked: (String) -> Unit): () -> Unit

/**
 * Lets the user choose where a new file goes.
 *
 * @return opens the picker, with a name for the file
 */
@Composable
expect fun rememberSavePicker(onPicked: (String) -> Unit): (String) -> Unit

enum class FileKind { ANY, EXTENSION }

/**
 * For a file that is only read once.
 *
 * @param onMissing if there is nothing here that can choose files
 * @param onAnswered gets null if the user has changed their mind
 */
@Composable
expect fun rememberFilePicker(kind: FileKind, onMissing: () -> Unit, onAnswered: (ChosenFile?) -> Unit): () -> Unit

/** The permission to use all files of the device. */
interface StorageAccess {
    val isGranted: Boolean

    /** Asks in the way that this version of the system wants it. */
    fun request()
}

/** @param onAnswered also if the user has not given it. */
@Composable
expect fun rememberStorageAccess(onAnswered: () -> Unit): StorageAccess
