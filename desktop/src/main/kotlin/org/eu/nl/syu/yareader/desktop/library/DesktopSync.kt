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

package org.eu.nl.syu.yareader.desktop.library

import java.io.File
import java.io.IOException
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.DecryptedSources
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.SyncPlatform
import org.eu.nl.syu.yareader.sync.SyncStore
import org.eu.nl.syu.yareader.sync.direct.DirectPlatform

/** What the exchange with other devices needs from this program. */
class DesktopSync(
    private val library: DesktopLibrary,
    override val storage: BookStorage,
    override val sources: DecryptedSources,
    override val memoryFile: File,
    private val settings: KeyValueStore,
    /** Null for a program that doesn't connect, such as a test. */
    override val direct: DirectPlatform? = null,
    private val libraryFolder: () -> File?,
) : SyncPlatform {

    /** The name that the user has given the computer, or else the one it has in the network. */
    override val defaultName: String
        get() = lines("/etc/machine-info").firstOrNull { it.startsWith("PRETTY_HOSTNAME=") }?.substringAfter('=')?.trim('"', '\'', ' ')?.ifEmpty { null }
            ?: lines("/proc/sys/kernel/hostname").firstOrNull()?.trim()?.ifEmpty { null }
            ?: "Linux"

    /** What the maker says that it is: a laptop, or something with a screen of its own. */
    override val kind: String by lazy { if (lines("/sys/class/dmi/id/chassis_type").firstOrNull()?.trim()?.toIntOrNull() in LAPTOPS) "laptop" else "computer" }

    override val icon get() = settings.getString(PropNames.App.APP_ICON)?.ifEmpty { null }

    private fun lines(file: String): List<String> = try {
        File(file).readLines()
    } catch (_: IOException) {
        emptyList()
    }

    override fun openStore(): SyncStore? = libraryFolder()?.let(SyncStore::inFolder)

    /** The program keeps its database open. */
    override fun connect(): SyncPlatform.Connection = object : SyncPlatform.Connection, LibraryAccess by library {
        override suspend fun awaitReady(): Boolean {
            // It has been opened, or not, when the first question is answered
            library.awaitCurrentBook()
            return library.database.isOpen
        }

        override fun close() = Unit
    }

    // There are no screens yet that keep anything
    override suspend fun onBooksRemoved(library: LibraryAccess, books: Collection<BookInfo>) = Unit

    private companion object {
        /** Portable, laptop, notebook, small notebook, tablet, convertible and detachable, as the standard for that numbers them. */
        val LAPTOPS = setOf(8, 9, 10, 14, 30, 31, 32)
    }
}
