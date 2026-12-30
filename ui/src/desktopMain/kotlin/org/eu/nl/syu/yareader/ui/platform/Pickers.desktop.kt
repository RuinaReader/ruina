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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import java.io.File
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.extensions.ChosenFile

/** How this program lets the user choose files. */
interface DesktopPickers {
    /** @return their paths, none if the user has changed their mind */
    suspend fun pick(what: Choice): List<String>

    /**
     * Asks before another file is replaced.
     *
     * @param name for the new file; the user can change it
     * @return its path, null if the user has changed their mind
     */
    suspend fun save(name: String): String?

    enum class Choice { FOLDER, PICTURE, BOOKS, BACKUP, PRONUNCIATIONS, EXTENSION, ANY }

    companion object {
        /** Set at the start. */
        lateinit var current: DesktopPickers
    }
}

@Composable
private fun rememberPicker(what: DesktopPickers.Choice, onPicked: (String) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val answer by rememberUpdatedState(onPicked)
    return { scope.launch { DesktopPickers.current.pick(what).firstOrNull()?.let { answer(it) } } }
}

@Composable
actual fun rememberFolderPicker(onPicked: (String) -> Unit): () -> Unit = rememberPicker(DesktopPickers.Choice.FOLDER, onPicked)

@Composable
actual fun rememberPicturePicker(onPicked: (String) -> Unit): () -> Unit = rememberPicker(DesktopPickers.Choice.PICTURE, onPicked)

@Composable
actual fun rememberBackupPicker(onPicked: (String) -> Unit): () -> Unit = rememberPicker(DesktopPickers.Choice.BACKUP, onPicked)

@Composable
actual fun rememberSavePicker(onPicked: (String) -> Unit): (String) -> Unit {
    val scope = rememberCoroutineScope()
    val answer by rememberUpdatedState(onPicked)
    return { name -> scope.launch { DesktopPickers.current.save(name)?.let { answer(it) } } }
}

@Composable
actual fun rememberFilePicker(kind: FileKind, onMissing: () -> Unit, onAnswered: (ChosenFile?) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val answer by rememberUpdatedState(onAnswered)
    return {
        scope.launch {
            val path = DesktopPickers.current.pick(if (kind == FileKind.EXTENSION) DesktopPickers.Choice.EXTENSION else DesktopPickers.Choice.ANY).firstOrNull()
            answer(path?.let(::File)?.let {
                object : ChosenFile {
                    override val name: String get() = it.name
                    override fun open() = it.inputStream()
                }
            })
        }
    }
}

/** Here a program may read what its user may read. */
@Composable
actual fun rememberStorageAccess(onAnswered: () -> Unit): StorageAccess = object : StorageAccess {
    override val isGranted get() = true
    override fun request() = Unit
}
