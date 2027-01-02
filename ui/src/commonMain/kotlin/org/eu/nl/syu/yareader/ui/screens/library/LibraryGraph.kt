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

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.savedstate.read
import androidx.navigation.toRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.core.AppInfo
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.awaitAllBooks
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.library.FileState
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.normalizeSeriesName
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudioPlayerRoute
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobookOverviewRoute
import org.eu.nl.syu.yareader.ui.screens.history.ReadingStatsScreen
import org.eu.nl.syu.yareader.ui.screens.history.RewindRoute
import org.eu.nl.syu.yareader.ui.screens.history.RewindScreen
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.ui.screens.settings.sync.SyncQuestionsScreen
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel

/** @param initialPage the page of the library to begin with */
fun NavGraphBuilder.libraryGraph(app: AppScreens, initialPage: () -> Int) {
    val navController = app.navController
    val library = app.library

    composable(LibraryRoutes.Library) {
        val incognitoMode by app.main.incognitoMode.collectAsState()
        LibraryScreen(
            onShowSettings = { navController.navigate(LibraryRoutes.Settings) },
            onShowAbout = { navController.navigate(LibraryRoutes.About) },
            onOpenImport = { navController.navigate(LibraryRoutes.Import) },
            onShowSyncQuestions = { navController.navigate(LibraryRoutes.SyncQuestions) },
            homeLayout = app.settings.getProperty(PropNames.App.HOME_LAYOUT),
            onCustomizeHome = { navController.navigate(LibraryRoutes.HomeSettings) },
            onShowDevices = { navController.navigate(LibraryRoutes.Devices) },
            onOpenBrowse = { navController.navigate(LibraryRoutes.Browse) },
            onRefreshLibrary = {
                library.requestLibraryRefresh()
                // Look for new books too; the library is refreshed again if there are any
                app.window.syncNow()
            },
            onOpenAudioPlayer = { bookId -> navController.navigate(AudioPlayerRoute(bookId)) { launchSingleTop = true } },
            onOpenAudiobookOverview = { bookId -> if (app.hasAudiobooks) navController.navigate(AudiobookOverviewRoute(bookId)) },
            onShowRewind = { year -> navController.navigate(RewindRoute(year)) },
            onShowHistory = { period ->
                app.main.showReadingHistory(period = period)
                navController.navigate(LibraryRoutes.History)
            },
            onShowBookmarks = {
                if (library.allBooks.value.isEmpty()) library.requestLibraryRefresh() else library.loadBookmarkEntries()
                navController.navigate(LibraryRoutes.Bookmarks)
            },
            onShowDebug = { if (AppInfo.current.isDebug) navController.navigate(LibraryRoutes.Debug) },
            incognitoMode = incognitoMode,
            showIncognitoStrip = app.hasStatusStrip,
            onToggleIncognito = {
                app.main.setIncognitoMode(!incognitoMode)
                app.window.applySettings()
            },
            initialPage = initialPage(),
            libraryViewModel = library,
            bookCoverManager = app.covers,
            bookTapAction = LibraryBookTapAction.fromCode(app.settings.getProperty(PropNames.App.LIBRARY_ITEM_TAP_ACTION)),
            onOpenBook = { app.window.openBook(it) },
            onOpenBookInfo = app::showBook,
            onOpenSeries = { firstBook ->
                val name = firstBook.series?.trim().orEmpty()
                if (name.isNotEmpty()) navController.navigate(SeriesOverviewRoute(seriesName = name, firstBookId = firstBook.id))
            },
            onRemoveBookFromRecent = { library.removeBooksFromRecent(listOf(it)) },
            onDeleteBooks = { books, isEverywhere -> library.deleteBooksOrTell(books, isEverywhere) }
        )
    }

    composable<BookOverviewRoute> { entry ->
        val route = entry.toRoute<BookOverviewRoute>()
        var changesByOthers by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) { DeviceSync.current.libraryChanges.collect { changesByOthers++ } }
        val loadedBook by produceState<BookInfo?>(initialValue = null, route.filePath, route.bookId, changesByOthers) {
            suspend fun load() = withContext(Dispatchers.IO) { app.findBook(route.bookId, route.filePath) }
            value = load()
            if (app.window.isReaderJustClosed) repeat(2) {
                delay(700)
                val current = load()
                if (current.lastPosition?.posText != value?.lastPosition?.posText) value = current
            }
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            BookOverviewScreen(
                initialBookInfo = loadedBook ?: return@Surface,
                bookCoverManager = app.covers,
                dbServiceAccessor = app.connection,
                showIncognitoStrip = app.hasStatusStrip,
                isCurrentScreen = app.isShown(entry),
                onClose = app::back,
                onOpenBook = { app.window.openBook(it) },
                onEditBookInfo = { book -> navController.navigate(BookInfoRoute(filePath = AppScreens.pathOf(book), bookId = book.id)) },
                onShowReadingHistory = { book ->
                    book.id?.let {
                        app.main.showReadingHistory(it)
                        navController.navigate(LibraryRoutes.History)
                    }
                },
                onShowBookmarks = { book ->
                    book.id?.let {
                        if (library.allBooks.value.isEmpty()) library.requestLibraryRefresh() else library.loadBookmarkEntries()
                        navController.navigate("${LibraryRoutes.Bookmarks}/$it")
                    }
                },
                onOpenChapter = { book, chapter -> app.window.openBook(book, chapter = chapter) },
                onBookDecrypted = { library.requestLibraryRefresh() },
                onDeleteBook = { book, isEverywhere -> library.deleteBooksOrTell(listOf(book), isEverywhere) { if (it.deletedCount > 0) app.back() } }
            )
        }
    }

    composable<MissingBookRoute> { entry ->
        val route = entry.toRoute<MissingBookRoute>()
        val libraryBooks by library.allBooks.collectAsState()
        // The library is loaded again when books were added, and this one may be among them
        var searches by remember { mutableIntStateOf(0) }
        val found by produceState<Pair<BookInfo, FileState>?>(initialValue = null, route, libraryBooks, searches) {
            value = withContext(Dispatchers.IO) {
                val book = app.findBook(route.bookId, route.filePath)
                book to (book.fileInfo.address?.let { AppServices.current.storage.find(it) } ?: FileState.NOT_THERE)
            }
        }
        // Behind this page there may be the one about the book that has just been given up
        fun leaveBook() {
            app.back()
            if (navController.currentDestination?.hasRoute<BookOverviewRoute>() == true) app.back()
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            val (book, state) = found ?: return@Surface
            MissingBookScreen(
                book = book,
                state = state,
                folderName = app.window.libraryFolderName,
                libraryBooks = libraryBooks,
                bookCoverManager = app.covers,
                showIncognitoStrip = app.hasStatusStrip,
                onBack = app::back,
                onOpenBook = {
                    app.back()
                    app.window.openBook(book)
                },
                onSearchFolder = {
                    val isDone = app.window.searchLibraryFolder()
                    library.requestLibraryRefresh()
                    searches++
                    isDone
                },
                onLookAgain = { searches++ },
                onChooseFolder = { folder ->
                    if (app.window.chooseLibraryFolder(folder)) {
                        app.window.searchLibraryFolder()
                        library.requestLibraryRefresh()
                    }
                    searches++
                },
                onTreatAsMissing = { library.treatAsMissing(book) },
                onAddFile = { navController.navigate(LibraryRoutes.Import) },
                onForgetBook = {
                    library.deleteBooks(listOf(book), saveBookInfo = false) { result ->
                        if (result.deletedCount > 0) leaveBook() else sayNotMoved()
                    }
                },
                onUseBook = { target ->
                    library.portMissingBookData(book, target) { isMoved ->
                        if (isMoved) {
                            leaveBook()
                            app.showBook(target)
                        } else sayNotMoved()
                    }
                }
            )
        }
    }

    composable<SeriesOverviewRoute> { entry ->
        val route = entry.toRoute<SeriesOverviewRoute>()
        // It can be renamed on its page
        var currentName by rememberSaveable { mutableStateOf(route.seriesName) }
        var action by rememberSaveable { mutableStateOf<SeriesAction?>(null) }
        val seriesIcons by library.seriesIcons.collectAsState()
        val books by produceState<List<BookInfo>?>(initialValue = null, currentName, route.firstBookId) {
            value = withContext(Dispatchers.IO) {
                val name = normalizeSeriesName(currentName.ifEmpty { app.findBook(route.firstBookId, "").series.orEmpty() })
                if (name.isEmpty()) emptyList()
                else groupBooksBySeries(app.connection.awaitBookList(BooksSorting(), BookFilters()))[name].orEmpty()
            }
        }
        SeriesActionDialogs(
            action = action,
            seriesName = currentName,
            viewModel = library,
            bookCoverManager = app.covers,
            onDeleteBooks = { books, isEverywhere -> library.deleteBooksOrTell(books, isEverywhere) },
            onDismiss = { action = null },
            onDone = { newName ->
                action = null
                when {
                    newName != null -> currentName = newName
                    // It takes a moment, and the user may have left the page already
                    navController.currentBackStackEntry?.id == entry.id -> app.back()
                }
            }
        )
        SeriesOverviewScreen(
            seriesName = currentName,
            seriesBooks = books,
            icon = seriesIcons[currentName],
            bookCoverManager = app.covers,
            showIncognitoStrip = app.hasStatusStrip,
            onBack = app::back,
            onAction = { action = it },
            onOpenBook = { app.window.openBook(it) },
            onOpenBookInfo = app::showBook
        )
    }

    composable<BookInfoRoute> { entry ->
        val route = entry.toRoute<BookInfoRoute>()
        // It saves the whole book as it was when the screen was opened
        DisposableEffect(route.filePath) {
            val hold = DeviceSync.current.hold(BookAddress.parse(AppScreens.lookupPathOf(route.filePath)), bookId = route.bookId)
            onDispose { DeviceSync.current.releaseWhenSaved(hold) }
        }
        val authors by library.allAuthors.collectAsState()
        val loadedBook by produceState<BookInfo?>(initialValue = null, route.filePath, route.bookId) {
            value = withContext(Dispatchers.IO) { app.findBook(route.bookId, route.filePath) }
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            val book = loadedBook ?: return@Surface
            BookInfoScreen(
                initialBookInfo = book,
                bookCoverManager = app.covers,
                availableAuthors = authors,
                showIncognitoStrip = app.hasStatusStrip,
                isCurrentScreen = app.isShown(entry),
                onClose = app::back,
                onInfoChanged = { updated ->
                    app.window.onBookEdited(book, updated)
                    library.saveEditedBook(updated)
                }
            )
        }
    }

    composable(LibraryRoutes.History) {
        val bookId by app.main.selectedBookId.collectAsState()
        val books by rememberBooksOfHistory(app, library)
        ReadingStatsScreen(
            library = app.connection,
            books = books,
            covers = app.covers,
            book = bookId,
            firstPeriod = app.main.statsPeriod,
            showIncognitoStrip = app.hasStatusStrip,
            onShowBook = app::showBook,
            onShowRewind = { year -> navController.navigate(RewindRoute(year)) },
            onBack = app::back
        )
    }

    composable<RewindRoute> { entry ->
        val books by rememberBooksOfHistory(app, library)
        RewindScreen(entry.toRoute<RewindRoute>().year, app.connection, books, app.covers, app.hasStatusStrip, app::back)
    }

    composable(LibraryRoutes.SyncQuestions) {
        SyncQuestionsScreen(showIncognitoStrip = app.hasStatusStrip, onBack = app::back)
    }

    // All of them, or those of one book
    for (route in listOf(LibraryRoutes.Bookmarks, "${LibraryRoutes.Bookmarks}/{bookId}")) composable(route) { entry ->
        Surface(modifier = Modifier.fillMaxSize()) {
            BookmarksScreen(
                viewModel = library,
                bookId = entry.arguments?.read { getStringOrNull("bookId") }?.toLongOrNull(),
                showIncognitoStrip = app.hasStatusStrip,
                onBack = app::back,
                onOpenBookmark = { app.window.openBook(it.bookInfo, it.bookmark) }
            )
        }
    }
}

/** What was read was read, even if the library shows another folder now. */
@Composable
private fun rememberBooksOfHistory(app: AppScreens, library: LibraryViewModel): State<List<BookInfo>> {
    val shown by library.allBooks.collectAsState()
    LaunchedEffect(Unit) { if (shown.isEmpty()) library.requestLibraryRefresh() }
    return produceState(shown, shown) { value = app.connection.awaitAllBooks() }
}

private fun sayNotMoved() = AppServices.current.showMessage(textOf(Res.string.missing_book_not_moved))

private fun LibraryViewModel.deleteBooksOrTell(books: Collection<BookInfo>, isEverywhere: Boolean, onDone: (LibraryViewModel.DeleteBooksResult) -> Unit = {}) =
    deleteBooks(books, saveBookInfo = false, isEverywhere = isEverywhere) { result ->
        if (result.infoDeleteFailed.isNotEmpty())
            MessageDialog(Res.string.error, Res.string.failed_to_delete_info_about_following_files_).showDialog()
        onDone(result)
    }
