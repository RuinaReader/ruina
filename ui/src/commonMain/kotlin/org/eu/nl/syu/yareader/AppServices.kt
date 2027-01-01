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

import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.db.LibraryConnection
import org.eu.nl.syu.yareader.extensions.AppExtensions
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.library.BookDecryption
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.SeriesSuggestions
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.playback.AudiobookPlayer
import org.eu.nl.syu.yareader.reader.PageBackgrounds
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.screens.licenses.LICENSES
import org.eu.nl.syu.yareader.ui.screens.licenses.LicenseEntry
import org.eu.nl.syu.yareader.ui.theme.PrintedText

/** What is kept of the page on which the last book was left. */
interface LastPage {
    /** Changes when there are other words. */
    val version: StateFlow<Int>

    /** @return the first words of the page on which [book] was left, or nothing if another one was read last. Takes a moment. */
    fun readQuote(book: BookInfo): String

    /** Gives the program the colours of [book], the one that is read now. */
    fun dress(book: BookInfo, look: BookLook)

    /** Where nothing is kept. */
    object None : LastPage {
        override val version = MutableStateFlow(0)
        override fun readQuote(book: BookInfo) = ""
        override fun dress(book: BookInfo, look: BookLook) = Unit
    }
}

/** What the screens need of the program around them. */
interface AppServices {

    /** As they are stored, for what a screen keeps for itself. See [settingsManager] for the others. */
    val settings: KeyValueStore

    val storage: BookStorage

    val seriesSuggestions: SeriesSuggestions

    val printedText: PrintedText

    /** The papers for the pages of books. */
    val pageBackgrounds: PageBackgrounds

    /** @return the font that the engine calls [face], for a sample of it. Another one if it isn't known here. */
    fun pageFont(face: String): FontFamily

    /** @return what the file [name] says, one of those in `assets/licenses` */
    fun readLicense(name: String): String

    /** Of all that is a part of this program. */
    val licenses: List<LicenseEntry> get() = LICENSES

    /** What moves without need stays still if the user has said so to the system. */
    val areAnimationsOn: Boolean

    val extensions: AppExtensions

    /** For the pages that manage them. Only asked where there are such pages. */
    val extensionManager: ExtensionManager get() = error("no extensions here")

    val decryption: BookDecryption

    val lastPage: LastPage

    val audioLibrary: AudioLibrary

    val audioPlayer: AudiobookPlayer

    /** Emits when an import has changed the library. */
    val libraryImports: Flow<*>

    /** To be closed by whoever asked for it. */
    fun connectToLibrary(): LibraryConnection

    /** @param listener is told what others change. */
    fun settingsManager(listener: SettingsManager.OnSettingsChangeListener? = null): SettingsManager

    /** For books that were deleted: what is kept about them outside of the library. */
    fun forget(books: Collection<BookInfo>)

    /**
     * Keeps pictures where the user finds them, in the folder of the library. Takes a while.
     *
     * @param folder for the pictures of one book.
     * @param pictures the names of the files, and what is in them. A name that is taken is changed a little.
     * @return how many could be written there, null if the user hasn't chosen such a folder.
     */
    fun savePictures(folder: String, pictures: List<Pair<String, ByteArray>>): Int?

    val sharing: Sharing

    /** Says something in passing, over whatever is on the screen. Can be called from any thread. */
    fun showMessage(text: String)

    companion object {
        /** Set at the start, before the first screen. */
        lateinit var current: AppServices
    }
}

/** Gives something to other programs. Tells the user about it where the system doesn't. */
interface Sharing {
    /** The system has a place where the user chooses who gets something. If not, it can only be copied. */
    val canSend: Boolean
    fun sendText(text: String)
    fun sendPicture(png: ByteArray)
    fun copyText(text: String)
    fun copyPicture(png: ByteArray)
}
