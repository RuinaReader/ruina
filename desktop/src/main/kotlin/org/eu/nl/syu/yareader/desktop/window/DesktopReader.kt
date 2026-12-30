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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.db.SearchHistoryItem
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.dictionary.normalizeDefinitionQuery
import org.eu.nl.syu.yareader.engine.ReaderEngine
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.library.BookReadiness
import org.eu.nl.syu.yareader.library.EditedPositions
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.StatusBarItem
import org.eu.nl.syu.yareader.reader.StatusBarLayout
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.components.book.BookPlaces
import org.eu.nl.syu.yareader.ui.components.message
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderScreen
import org.eu.nl.syu.yareader.ui.screens.startup.TappedBook
import org.eu.nl.syu.yareader.ui.screens.startup.UnknownBook
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.viewmodel.MainViewModel
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel
import org.jetbrains.skia.Graphics

/** Reads books in the window. Everything is for its thread. */
class DesktopReader(
    private val program: DesktopProgram,
    private val engine: ReaderEngine,
    val model: ReaderViewModel,
    private val main: MainViewModel,
    private val library: LibraryViewModel,
    private val opening: WindowOpening,
    private val covers: () -> BookCovers,
) {
    /** Where to begin the book that is opened next. Only once: whoever comes back to the reader wants to go on. */
    internal class Beginning(val place: String?, val chapter: Int, val isReadAloud: Boolean = false)

    private val scope = CoroutineScope(SupervisorJob() + TaskQueues.main.asDispatcher())
    val edited = EditedPositions(JsonFileStore.open(File(program.folders.state, "edited-positions.json")))
    private var beginning: Beginning? = null

    /** The settings close the book: where to go on reading it aloud when the user comes back, by its path. */
    private var pausedAloud: Pair<String, Beginning>? = null
    private var asked: Job? = null
    private var leftAt = Long.MIN_VALUE / 2

    /** The book in the window. */
    internal var current: OpenBook? = null
        private set

    val isFullScreen = MutableStateFlow(false)

    /** What closes the window. */
    var onExit: () -> Unit = {}

    val isJustClosed: Boolean get() = Utils.uptime() - leftAt < 2000

    // ---- Beginning and end

    /** @param chapter to begin there, if there is no [bookmark] */
    fun open(book: BookInfo, navController: NavController, bookmark: Bookmark?, chapter: Int) {
        val path = book.fileInfo.pathNameWA ?: return
        val authors = book.authors?.joinToString(", ")
        model.beginBookLoading(message = textOf(Res.string.loading), filePath = path, title = book.title, authors = authors, format = book.format.name)
        asked?.cancel()
        asked = scope.launch {
            when (val readiness = BookReadiness.of(book, program.storage, program.library, engine.isPdfSupportEnabled(), library::requestLibraryRefresh)) {
                BookReadiness.Missing -> {
                    model.clearBookLoading()
                    library.showMissingBook(book)
                }
                BookReadiness.Unsupported -> refuse(MessageDialog(Res.string.error, Res.string.unfortunately_this_file_type_is_not_supported))
                is BookReadiness.Encrypted -> refuse(MessageDialog(textOf(Res.string.encrypted_book_title), readiness.encryption.message()))
                BookReadiness.Ready -> {
                    beginning = Beginning(bookmark?.startPos, if (bookmark == null) chapter else -1)
                    model.pendingJumpToPage.value = 0
                    bookmark?.let(model::focusBookmark)
                    playOpening(book)
                    navController.navigate(ReaderRoute(filePath = path, bookId = book.id, startPos = bookmark?.startPos)) { launchSingleTop = true }
                }
            }
        }
    }

    // ---- How a book opens

    private var followed: Job? = null

    /** The book is taken from its shelf and opened, while the reader gets ready behind it. */
    private fun playOpening(book: BookInfo) {
        val shown = BookPlaces.find(book)
        model.loadingBookLook.value = shown?.first
        followed?.cancel()
        followed = scope.launch {
            val look = shown?.first ?: withTimeoutOrNull(COVER_MILLIS) { BookLooks.load(book, covers(), COVER_WIDTH) } ?: BookLooks.bound(book, COVER_WIDTH)
            model.loadingBookLook.value = look
            follow(
                opening.playBook(
                    TappedBook(
                        look, shown?.second, paperColor, inkColor, title = book.title?.ifBlank { null } ?: book.fileInfo.fileName.orEmpty(),
                        note = if (book.lastPosition == null) textOf(Res.string.book_opening_first_time) else ""
                    )
                )
            )
        }
    }

    /** The program was started with this file: nothing is known about it yet but its name. */
    fun beginWith(file: File) {
        val playing = opening.playBook(UnknownBook(paperColor, inkColor, file.nameWithoutExtension)) ?: return
        followed = scope.launch {
            // It is opened as soon as there is a window
            if (withTimeoutOrNull(FILE_MILLIS) { snapshotFlow { model.bookLoadingState.value.visible }.first { it } } == null) opening.remove(playing)
            else follow(playing)
        }
    }

    /** Lets the scene go when there is a page behind it. */
    private suspend fun follow(playing: WindowOpening.Playing?) {
        playing ?: return
        try {
            val end = snapshotFlow { model.bookLoadingState.value }.onEach {
                // Before the engine reports there are only guesses, and those are higher than its first numbers
                if (!it.indeterminate) playing.signals.loaded = maxOf(playing.signals.loaded, it.progress / 100f)
            }.first { !it.visible || it.isComplete || it.isFailed }
            // It can't be opened, or the reader was left again
            if (end.isFailed || !end.isComplete && current == null) return opening.remove(playing)
            withTimeoutOrNull(PAGE_MILLIS) { snapshotFlow { current?.page?.hasPage }.first { it != false } }
            playing.signals.ready = true
        } catch (e: CancellationException) {
            opening.remove(playing)
            throw e
        }
    }

    private val paperColor get() = settings.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF) or 0xFF000000.toInt()
    private val inkColor get() = settings.getColor(PropNames.Engine.PROP_FONT_COLOR, 0) or 0xFF000000.toInt()

    /** Files that were opened from anywhere, and where the library has these books; empty as long as that isn't known. */
    internal val filesFromOutside = HashMap<String, String>()

    fun open(file: File, navController: NavController) {
        val book = BookInfo(program.storage.addressOf(file).toText())
        val path = book.fileInfo.pathNameWA ?: return
        asked?.cancel()
        asked = scope.launch {
            when (val readiness = BookReadiness.of(book, program.storage, program.library, engine.isPdfSupportEnabled()) {}) {
                BookReadiness.Missing -> program.services.showMessage(textOf(Res.string.file_not_found, file.path))
                BookReadiness.Unsupported -> refuse(MessageDialog(Res.string.error, Res.string.unfortunately_this_file_type_is_not_supported))
                is BookReadiness.Encrypted -> refuse(MessageDialog(textOf(Res.string.encrypted_book_title), readiness.encryption.message()))
                BookReadiness.Ready -> {
                    if (current?.isOf(path) == true) return@launch
                    model.beginBookLoading(message = textOf(Res.string.loading), filePath = path, title = file.name, authors = null, format = book.format.name)
                    filesFromOutside.getOrPut(path) { "" }
                    beginning = null
                    navController.navigate(ReaderRoute(filePath = path)) { launchSingleTop = true }
                }
            }
        }
    }

    private fun refuse(reason: MessageDialog) {
        model.clearBookLoading()
        reason.setButton(MessageDialog.StandardButtons.Close)
        reason.showDialog()
    }

    private fun leave(book: OpenBook) {
        if (current === book) current = null
        leftAt = Utils.uptime()
        model.resetPanelTokens()
        book.close()
        Graphics.purgeResourceCache()
    }

    /** Saves the place of the user. The thread of the engine still has to do it when this returns. */
    fun close() {
        current?.close()
        current = null
        scope.cancel()
    }

    // ---- Asked of the desktop

    /** Asks first: a book can lead anywhere. */
    internal fun openLink(url: String) {
        val dialog = MessageDialog(Res.string.confirmation)
        dialog.setMessage(textOf(Res.string.confirm_following_link__s, url))
        dialog.setButton(MessageDialog.StandardButtons.Cancel)
        dialog.setButton(MessageDialog.StandardButtons.Continue) { browse(url) }
        dialog.showDialog()
    }

    private fun browse(url: String): Boolean = DesktopActions.current.browse(url).also {
        if (!it) program.services.showMessage(textOf(Res.string.error_while_opening, url))
    }

    private fun define(text: String) {
        val query = normalizeDefinitionQuery(text)?.ifEmpty { null } ?: return program.services.showMessage(textOf(Res.string.the_text_is_not_yet_selected))
        if (Dictionary.lookUp(program, settings, query)) {
            program.library.withLibrary { it.saveDefinitionHistoryItem(SearchHistoryItem(Utils.timeStamp(), query)) }
        }
    }

    // ---- Settings

    private val settings get() = main.settings.value

    /** Those for all books. */
    internal fun changeSettings(changes: SRProperties) {
        val manager = main.getSettingsManager()
        // Other parts of the program may have saved something in the meantime
        manager.reloadSettings(false)
        manager.putSettings(changes, true)
    }

    /** From the text settings of the reader, for all books or only for this one. */
    private fun applyTextSettings(changes: SRProperties) {
        val (forThisBook, forAll) = changes.entries.partition { it.key.toString().startsWith("app.per-doc.") }
        fun List<Map.Entry<Any, Any>>.toProperties() = SRProperties().also { props -> forEach { props.setProperty(it.key.toString(), it.value.toString()) } }
        if (forAll.isNotEmpty()) changeSettings(forAll.toProperties())
        if (forThisBook.isNotEmpty()) current?.session?.setSettingsOfBook(forThisBook.toProperties())
    }

    fun toggleFullScreen() = isFullScreen.update { !it }

    // ---- The screen

    @Composable
    fun Content(route: ReaderRoute, screens: AppScreens) {
        val navController = screens.navController
        val entry by navController.currentBackStackEntryAsState()
        val isIncognito by main.incognitoMode.collectAsState()
        val isWindowInFront = LocalWindowInfo.current.isWindowFocused
        val book = remember(route.filePath) {
            val beginning = beginning ?: pausedAloud?.takeIf { it.first == route.filePath }?.second ?: Beginning(null, -1)
            this.beginning = null
            pausedAloud = null
            OpenBook(this, program, route, beginning, main, navController).also { current = it }
        }
        val settings = screens.settings
        LaunchedEffect(settings) { book.useSettings(settings) }
        LaunchedEffect(isWindowInFront) { book.setInFront(isWindowInFront) }
        val statusBar = StatusBarLayout.from(settings::getProperty).takeIf { settings.getInt(PropNames.Engine.PROP_STATUS_LINE, 1) != 0 }
        val pageHasClock = statusBar != null && StatusBarItem.CLOCK in statusBar
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(book, lifecycle, pageHasClock) {
            if (!pageHasClock) return@LaunchedEffect
            // Also while another window is used: this one can still be seen beside it
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    book.session.checkTime()
                    delay(60_000 - System.currentTimeMillis() % 60_000)
                }
            }
        }
        val paper = Color(settings.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF) or 0xFF000000.toInt())
        val session = book.session
        val panels = book.panels
        Surface(Modifier.fillMaxSize()) {
            ReaderScreen(
                route = route,
                readerViewModel = model,
                isFullscreen = isFullScreen.collectAsState().value,
                isBackHandlerEnabled = entry?.destination?.hasRoute<ReaderRoute>() == true,
                library = program.library,
                searchDocView = session.document,
                searchBookInfo = model.searchBookInfo.value,
                incognitoMode = isIncognito,
                onArrivalAnswer = book::answerArrival,
                onSearchResultClick = session::showSearchResult,
                onBookmarkOpen = { session.goTo(it.startPos, isBackPossible = true) },
                onBookmarkEdit = panels::edit,
                onBookmarkDelete = panels::delete,
                onBookmarkEditClose = panels::endEdit,
                onBookmarkEditSave = panels::saveEdited,
                onBookmarkEditDelete = panels::deleteEdited,
                onOpenSettings = { navController.navigate(LibraryRoutes.Settings) },
                onOpenAbout = { navController.navigate(LibraryRoutes.About) },
                onOpenSearch = book::search,
                onOpenBookInfo = book::showDetails,
                onOpenBookmarks = panels::showBookmarks,
                onOpenRecentBooks = { navController.navigate(LibraryRoutes.History) },
                onOpenLibrary = { screens.backOr(LibraryRoutes.Library) },
                onOpenExit = { onExit() },
                onNewBookmark = book::markPage,
                onTtsPlay = book.readAloud::start,
                onTtsPlayPause = book.readAloud::playOrPause,
                onTtsPrev = book.readAloud::previous,
                onTtsNext = book.readAloud::next,
                onTtsSetVolume = book.readAloud::useVolume,
                onTtsSetSpeechRate = book.readAloud::useRate,
                onTtsOpenOptions = {
                    if (book.readAloud.isActive) pausedAloud = route.filePath to Beginning(book.readAloud.place, -1, isReadAloud = true)
                    navController.navigate(LibraryRoutes.Settings)
                },
                onTtsStopAndClose = book.readAloud::stop,
                onRequestTtsState = { book.readAloud.state },
                onShowGoPanel = model::requestGoOpen,
                onStyle = model::requestStyleOpen,
                onStartSelection = { program.services.showMessage(textOf(Res.string.reader_select_with_mouse)) },
                onToggleFullscreen = ::toggleFullScreen,
                onOpenBook = { screens.backOr(LibraryRoutes.Library) },
                onBookmarkGoBack = { session.goThroughHistory(isBack = true) },
                pageColor = paper,
                inkColor = Color(settings.getColor(PropNames.Engine.PROP_FONT_COLOR, 0) or 0xFF000000.toInt()),
                statusBar = statusBar,
                onRequestTocSnapshot = panels::contents,
                onLoadChapters = panels::chapters,
                onLoadPosition = panels::position,
                onRequestGoState = { panels.page to panels.pageCount },
                onRequestStyleSnapshot = { session.settingsOfBook() to (session.book?.language ?: textOf(Res.string.unknown)) },
                onSaveAllImages = panels::saveAllPictures,
                onSavePicture = panels::savePicture,
                onSelectTocPage = book::goToPage,
                onGoPrevChapter = { book.goByChapter(-1) },
                onGoNextChapter = { book.goByChapter(1) },
                onGoPrevPage = { book.turn(-1) },
                onGoNextPage = { book.turn(1) },
                onGoToPage = book::goToPage,
                onSelectionCopyToClipboard = book::copySelection,
                onSelectionNewBookmark = panels::editSelection,
                onSelectionDefine = { session.selection.current?.text?.let(::define) },
                onSelectionOpenDefinitionHistory = model::requestDefinitionHistoryOpen,
                onOpenDefinitionQuery = ::define,
                onSelectionStickToWordBoundary = { model.selectionWholeWords.value = it },
                onSelectionClose = session.selection::clear,
                onSelectionExtensionAction = { button -> session.selection.current?.text?.ifEmpty { null }?.let { button.run(text = it, book = session.bookAtPage()) } },
                onExtensionAction = { button -> button.run(book = session.bookAtPage()) },
                onApplyStyleProps = ::applyTextSettings,
                onLeft = { leave(book) },
                onPagePlaced = { _, accentColor -> book.setAccentColor(accentColor) },
                onPageFree = { book.isPageFree = it },
                onSecondClick = book::onSecondClick,
                onPauseReadingTimer = session.clock::pause,
                onResumeReadingTimer = book::resume,
                onBack = { screens.backOr(LibraryRoutes.Library) },
                onClose = { screens.backOr(LibraryRoutes.Library) },
                page = {
                    Box(
                        Modifier.fillMaxSize()
                            .testTag(PAGE)
                            .focusRequester(book.focus)
                            .onKeyEvent(book::onKey)
                            .focusable()
                            .pointerInput(book) { follow(book) }
                    ) {
                        book.page.Content(paper, Modifier.fillMaxSize(), onMeasured = book::load)
                    }
                }
            )
        }
    }

    companion object {
        /** By which tests find the page. */
        const val PAGE = "page"

        /** Of a cover that isn't on display, in pixels. */
        private const val COVER_WIDTH = 660
        private const val COVER_MILLIS = 250L
        private const val FILE_MILLIS = 8000L
        private const val PAGE_MILLIS = 3000L
    }
}
