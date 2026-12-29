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

package org.eu.nl.syu.yareader

import kotlinx.coroutines.flow.Flow
import org.eu.nl.syu.yareader.db.LibraryConnection
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.SeriesSuggestions
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.theme.PrintedText

/** What the screens need of the program around them. */
interface AppServices {

    /** As they are stored, for what a screen keeps for itself. See [settingsManager] for the others. */
    val settings: KeyValueStore

    val storage: BookStorage

    val seriesSuggestions: SeriesSuggestions

    val printedText: PrintedText

    /** What moves without need stays still if the user has said so to the system. */
    val areAnimationsOn: Boolean

    /** Emits when an import has changed the library. */
    val libraryImports: Flow<*>

    /** To be closed by whoever asked for it. */
    fun connectToLibrary(): LibraryConnection

    /** @param listener is told what others change. */
    fun settingsManager(listener: SettingsManager.OnSettingsChangeListener? = null): SettingsManager

    /** For books that were deleted: what is kept about them outside of the library. */
    fun forget(books: Collection<BookInfo>)

    /** Says something in passing, over whatever is on the screen. Can be called from any thread. */
    fun showMessage(text: String)

    companion object {
        /** Set at the start, before the first screen. */
        lateinit var current: AppServices
    }
}
