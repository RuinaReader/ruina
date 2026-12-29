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

package org.eu.nl.syu.yareader.desktop.window

import java.io.File
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.DeviceFolders
import org.eu.nl.syu.yareader.ui.textOf

/**
 * The folders of the computer, beginning at home.
 *
 * @param library the folder that the user has chosen for it
 * @param media where desktops put cards and sticks, in a folder for each user
 */
class ComputerFolders(
    private val home: File,
    private val library: () -> File?,
    private val onOpen: (File) -> Unit,
    private val media: List<File> = listOf(File("/run/media"), File("/media"))
) : DeviceFolders {
    override val roots: List<DeviceFolders.Root>
        get() = buildList {
            add(DeviceFolders.Root(textOf(Res.string.browse_home), home.path))
            library()?.let { add(DeviceFolders.Root(textOf(Res.string.browse_library), it.path)) }
            media.flatMap { File(it, System.getProperty("user.name")).listFiles().orEmpty().toList() }
                .filter { it.isDirectory }.sorted()
                .forEach { add(DeviceFolders.Root(it.name, it.path)) }
            add(DeviceFolders.Root(textOf(Res.string.browse_computer), "/"))
        }

    override fun open(book: File) = onOpen(book)
}
