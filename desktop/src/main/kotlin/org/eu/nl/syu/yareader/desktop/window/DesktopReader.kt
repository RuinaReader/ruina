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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.dictionary.normalizeDefinitionQuery
import org.eu.nl.syu.yareader.db.SearchHistoryItem
import org.eu.nl.syu.yareader.engine.ReaderEngine
import org.eu.nl.syu.yareader.library.BookReadiness
import org.eu.nl.syu.yareader.library.EditedPositions
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReaderActionRegistry
import org.eu.nl.syu.yareader.reader.StatusBarLayout
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.components.message
import org.eu.nl.syu.yareader.ui.platform.LocalSystemIsDark
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderScreen
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.viewmodel.MainViewModel
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

/** Reads books in the window. Everything is for its thread. */
class DesktopReader(
    private val program: DesktopProgram,
    private val engine: ReaderEngine,
    val model: ReaderViewModel,
    private val main: MainViewModel,
    private val library: LibraryViewModel,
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
                    navController.navigate(ReaderRoute(filePath = path, bookId = book.id, startPos = bookmark?.startPos)) { launchSingleTop = true }
                }
            }
        }
    }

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
        val isSystemDark = LocalSystemIsDark.current ?: false
        val book = remember(route.filePath) {
            val beginning = beginning ?: pausedAloud?.takeIf { it.first == route.filePath }?.second ?: Beginning(null, -1)
            this.beginning = null
            pausedAloud = null
            OpenBook(this, program, route, beginning, main, navController).also { current = it }
        }
        val settings = screens.settings
        LaunchedEffect(settings) { book.useSettings(settings) }
        LaunchedEffect(isWindowInFront) { book.setInFront(isWindowInFront) }
        LaunchedEffect(isSystemDark) { book.isSystemDark = isSystemDark }
        LaunchedEffect(book) {
            while (true) {
                delay(60_000 - System.currentTimeMillis() % 60_000)
                book.session.checkTime()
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
                onOpenBookInfo = { book.act(ReaderActionRegistry.BOOK_INFO) },
                onOpenBookmarks = panels::showBookmarks,
                onOpenRecentBooks = { navController.navigate(LibraryRoutes.History) },
                onOpenLibrary = { screens.backOr(LibraryRoutes.Library) },
                onOpenExit = { onExit() },
                onNewBookmark = book::markPage,
                onTtsPlay = { book.act(ReaderActionRegistry.TTS_PLAY) },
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
                statusBar = StatusBarLayout.from(settings::getProperty).takeIf { settings.getInt(PropNames.Engine.PROP_STATUS_LINE, 1) != 0 },
                onRequestTocSnapshot = panels::contents,
                onLoadChapters = panels::chapters,
                onLoadPosition = panels::position,
                onRequestGoState = { panels.page to panels.pageCount },
                onRequestStyleSnapshot = { session.settingsOfBook() to (session.book?.language ?: textOf(Res.string.unknown)) },
                onRequestTapZoneActionNames = book::zoneNames,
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
    }
}
