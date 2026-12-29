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
package org.eu.nl.syu.yareader.library

import java.io.File

/** Where the folder with the user's books is. */
object SyncFolder {
    /** Below the folder the user has chosen. */
    const val BOOKS = "files"

    /** Beside it: books that were deleted. */
    const val REMOVED = "removed"

    /** Below [BOOKS]: what the devices tell each other. The name keeps it out of the library and of file managers. */
    const val STATUS = ".yareader"

    /** @param id like "primary:Books/New" or, for a card, "1A2B-3C4D:Books". */
    fun pathOfDocument(id: String, primary: File): File? {
        val volume = id.substringBefore(':', "")
        val folder = id.substringAfter(':')
        if (volume.isEmpty() || folder.split('/').any { it == ".." }) return null
        val root = if (volume == "primary") primary else File("/storage", volume)
        return if (folder.isEmpty()) root else File(root, folder)
    }
}
