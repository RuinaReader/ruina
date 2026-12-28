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

package org.eu.nl.syu.yareader.core

import java.io.File

/**
 * The app's own folders. The library folder, which the user chooses and sees, isn't one of them.
 *
 * They may not exist yet.
 */
interface AppFolders {

    /** The files of the settings. */
    val settings: File

    /** What can't be made again: fonts, extensions. */
    val data: File

    val database: File

    /** The app's own copies of books. */
    val books: File

    /** Originals of books that were decrypted. */
    val encryptedOriginals: File get() = File(books, "encrypted-originals")

    /** Temporary copies while a book is open. The system must not empty it. */
    val openBooks: File

    /** What belongs to this device: what the sync remembers, logs. */
    val state: File

    /** Can be made again: the engine's cache, covers. */
    val cache: File

    /** Emptied at each start. */
    val temporary: File
}
