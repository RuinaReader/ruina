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

package org.eu.nl.syu.yareader.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import java.net.URI
import java.net.URISyntaxException
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitFindBooksByPathName
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.components.AppStatusBarItem
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewRoute
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.viewmodel.MainViewModel

/**
 * The parts of the first screen for audiobooks.
 *
 * @property shelf all of them; gets what opens one and what plays one
 * @property bar what is played now; gets what opens the player
 */
class AudiobookParts(
    val shelf: @Composable (onOpen: (Long) -> Unit, onPlay: (Long) -> Unit) -> Unit,
    val bar: @Composable (onOpenPlayer: (Long) -> Unit) -> Unit
)

/** What the screens ask of the window they are in. */
interface AppWindow {
    /** Null until the engine is there. */
    val covers: BookCovers?

    /** Null where they can't be played. */
    val audiobooks: AudiobookParts?

    /** Something still covers the screens. */
    val isCovered: Boolean

    /** The reader saves its position after it is closed. */
    val isReaderJustClosed: Boolean

    /** @param chapter to begin there, if there is no [bookmark] */
    fun openBook(book: BookInfo, bookmark: Bookmark? = null, chapter: Int = -1)
    fun onBookEdited(before: BookInfo, after: BookInfo)

    /** Each part of the window has read the settings on its own; now they are changed. */
    fun applySettings()
    fun replayFirstStart()

    /** What the user calls the folder of the library, null if there is none. */
    val libraryFolderName: String?

    /** @return false if it can't be used */
    suspend fun chooseLibraryFolder(address: String): Boolean

    /** Looks for new books in it. @return false if that wasn't possible */
    suspend fun searchLibraryFolder(): Boolean

    /** The same without waiting, and exchanges with the other devices. */
    fun syncNow()
}

/**
 * What all screens share. The values are read where they are shown, so the screens needn't be made again when one changes.
 *
 * @property connection for what a screen asks the library by itself
 */
class AppScreens(
    val window: AppWindow,
    val navController: NavHostController,
    val main: MainViewModel,
    val library: LibraryViewModel,
    val connection: LibraryAccess,
    settings: State<SRProperties>,
    statusItems: State<List<AppStatusBarItem>>,
) {
    val settings by settings
    val covers get() = window.covers
    private val statusItems by statusItems

    /** The strip at the top has made room for the bar of the system already. */
    val hasStatusStrip get() = statusItems.isNotEmpty()
    val hasAudiobooks get() = settings.getProperty(PropNames.App.AUDIOBOOKS_ENABLED) != "0"

    fun back() {
        navController.popBackStack()
    }

    /** For a screen that the app may have been started with, so there may be none behind it. */
    fun backOr(route: String) {
        if (!navController.popBackStack()) navController.navigate(route) {
            popUpTo(route) { inclusive = false }
            launchSingleTop = true
        }
    }

    fun leaveSettings() {
        window.applySettings()
        backOr(LibraryRoutes.Library)
    }

    fun showBook(book: BookInfo) = navController.navigate(BookOverviewRoute(filePath = pathOf(book), bookId = book.id))

    @Composable
    fun isShown(entry: NavBackStackEntry): Boolean {
        val current by navController.currentBackStackEntryAsState()
        return current?.destination?.id == entry.destination.id
    }

    /** @return a book with nothing but its path if the library doesn't know it */
    suspend fun findBook(id: Long?, path: String): BookInfo {
        val lookupPath = lookupPathOf(path)
        log.info("looking for book $id, $lookupPath")
        return id?.takeIf { it > 0 }?.let { connection.awaitFindBooks(BookInfo().apply { this.id = it }).firstOrNull() }
            ?: connection.awaitFindBooksByPathName(lookupPath).firstOrNull()
            ?: BookInfo(lookupPath)
    }

    companion object {
        private val log = SRLog.create("screens")

        fun pathOf(book: BookInfo) = lookupPathOf(book.fileInfo.pathNameWA ?: book.fileInfo.pathName ?: "")

        /** The library knows files by their path. */
        fun lookupPathOf(address: String): String {
            if (BookAddress.parse(address).isInLibrary) return address
            return if (address.startsWith("file:")) try {
                URI(address).path ?: address
            } catch (_: URISyntaxException) {
                address
            } else address
        }
    }
}
