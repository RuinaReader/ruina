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

import android.content.Context
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.androidSettings
import org.jetbrains.compose.resources.StringResource

/** A window around the reader that does nothing. */
object NoHost : ReaderNavigation, ReaderMessages, ReaderDevice {
    fun make(context: Context) = ReaderHost(this, this, this, androidSettings(context), isIncognito = { false })

    override var isFullScreen = false
    override var brightness = -1

    override fun openBookInfo(book: BookInfo) = Unit
    override fun openSearch(book: BookInfo) = Unit
    override fun openSettings() = Unit
    override fun openAbout() = Unit
    override fun openLibrary(page: Int) = Unit
    override fun openFileChooser() = Unit
    override fun openUrl(url: String) = Unit
    override fun openDefinition(text: String) = Unit
    override fun openDictionary(text: String) = Unit
    override fun editBookmark(bookmark: Bookmark, isNew: Boolean, listener: BookmarkEditActionsListener) = Unit
    override fun leaveReader() = Unit
    override fun showMessage(text: StringResource, vararg values: Any) = Unit
    override fun showProgress(task: String, progress: ReaderProgress, book: BookInfo?) = Unit
    override fun hideProgress() = Unit
    override fun lockOrientation() = Unit
    override fun unlockOrientation() = Unit
    override fun askForNotifications() = Unit
    override fun copyQuote(book: BookInfo, quote: String) = Unit
    override fun shareQuote(book: BookInfo, quote: String) = Unit
}
