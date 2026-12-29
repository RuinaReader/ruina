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

package org.eu.nl.syu.yareader.desktop

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.LibraryConnection
import org.eu.nl.syu.yareader.desktop.library.DesktopBackupDevice
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.SeriesSuggestions
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.SettingsManager

/** @param suggestions where the answers about series are kept */
class DesktopServices(
    override val settings: KeyValueStore,
    override val storage: BookStorage,
    private val library: LibraryAccess,
    suggestions: KeyValueStore,
) : AppServices {
    override val seriesSuggestions = SeriesSuggestions(suggestions)

    /** Whoever imports books emits here. */
    override val libraryImports = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override fun connectToLibrary(): LibraryConnection = object : LibraryConnection, LibraryAccess by library {
        // The library stays open until the end of the program
        override fun close() = Unit
    }

    override fun settingsManager(listener: SettingsManager.OnSettingsChangeListener?) =
        SettingsManager(settings, DesktopBackupDevice.screen, listener)

    /** For the window to show, one after another. */
    val messages = Channel<String>(Channel.UNLIMITED)

    override fun showMessage(text: String) {
        messages.trySend(text)
    }

    // Nothing is kept outside of the library
    override fun forget(books: Collection<BookInfo>) = Unit
}
