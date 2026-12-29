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

package org.eu.nl.syu.yareader.reader

import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.jetbrains.compose.resources.StringResource

/** What the [ReaderView] gets from the window it is in. */
class ReaderHost(
    val navigation: ReaderNavigation,
    val messages: ReaderMessages,
    val device: ReaderDevice,
    val settings: SettingsManager,
    val isIncognito: () -> Boolean
)

/** The ways out of the page. */
interface ReaderNavigation {
    fun openBookInfo(book: BookInfo)
    fun openSearch(book: BookInfo)
    fun openSettings()
    fun openAbout()

    /** @param page 0 for the recent books, 1 for all */
    fun openLibrary(page: Int)

    /** Lets the user choose a file to read. */
    fun openFileChooser()

    /** Asks before it opens a page in the browser. */
    fun openUrl(url: String)
    fun openDefinition(text: String)
    fun openDictionary(text: String)
    fun editBookmark(bookmark: Bookmark, isNew: Boolean, listener: BookmarkEditActionsListener)
    fun leaveReader()
}

interface ReaderMessages {
    fun showMessage(text: StringResource, vararg values: Any)
    fun showProgress(task: String, progress: ReaderProgress, book: BookInfo?)
    fun hideProgress()
}

/** The screen and the system around the page. */
interface ReaderDevice {
    var isFullScreen: Boolean

    /** From 0 to 100, or -1 for that of the system. */
    var brightness: Int

    /** Keeps the screen from turning for as long as something is shown that would be lost. */
    fun lockOrientation()
    fun unlockOrientation()

    /** Without them, reading aloud can't be paused from the lock screen. */
    fun askForNotifications()
    fun copyQuote(book: BookInfo, quote: String)
    fun shareQuote(book: BookInfo, quote: String)
}
