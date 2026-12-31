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

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.navigation.NavController
import java.text.DecimalFormatSymbols
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.image.pictureAllocator
import org.eu.nl.syu.yareader.image.toImageBitmap
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.NoFileException
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.reader.ReaderProgress
import org.eu.nl.syu.yareader.reader.ReaderSession
import org.eu.nl.syu.yareader.reader.ReaderStyleLimits
import org.eu.nl.syu.yareader.reader.Selection
import org.eu.nl.syu.yareader.reader.TextSelection
import org.eu.nl.syu.yareader.reader.quoteFrom
import org.eu.nl.syu.yareader.settings.PageAnimationType
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.BookInfoRoute
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewChapterUi
import org.eu.nl.syu.yareader.ui.screens.reader.OpenPicture
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderPanels
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.MainViewModel
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

/** One book in the window, from the moment when its page is there until it is left. */
internal class OpenBook(
    private val reader: DesktopReader,
    private val program: DesktopProgram,
    private val route: ReaderRoute,
    private val beginning: DesktopReader.Beginning,
    private val main: MainViewModel,
    private val navController: NavController,
) : PageMouse {
    private val model: ReaderViewModel = reader.model
    private val scope = CoroutineScope(SupervisorJob() + TaskQueues.main.asDispatcher())
    val focus = FocusRequester()
    val page = BookPage(animation = { if (program.services.areAnimationsOn) animation else PageAnimationType.None })
    val session = ReaderSession(
        program.library, program.storage, program.files, program.services.pageBackgrounds, Texts, page, page.allocator, page::release,
        isIncognito = { main.incognitoMode.value },
        onNotCopied = { program.services.showMessage(textOf(Res.string.failed_to_save_memory_stream)) }
    ).also { page.session = it }
    val panels = ReaderPanels(model, session)
    val readAloud = ReadAloud(program, session, model, scope, reader::changeSettings)
    private var settings = SRProperties(main.settings.value)
    private var hold: DeviceSync.Hold? = null
    private var isClosed = false

    private val animation get() = PageAnimationType.byOrdinal(settings.getInt(PropNames.App.PAGE_ANIM_TYPE, PageAnimationType.Slide.ordinal))

    /** What the engine writes on pages. */
    private object Texts : ReaderSession.Texts {
        override val noBookTitle get() = textOf(Res.string.there_is_no_open_book)
        override val noBookText get() = textOf(Res.string.app_welcome_message)
        override val errorTitle get() = textOf(Res.string.error)
        override fun errorText(address: String) = textOf(Res.string.error_while_opening, address)
        override val pagesLeftInChapter get() = textOf(Res.string.status_bar_chapter_left_format, "%d")
    }

    init {
        // A mouse can't go on selecting on the next page anyway
        session.selection.isScrolling = false
        session.selection.listener = object : TextSelection.Listener {
            override fun onChanged(selection: Selection?, hasNewText: Boolean, isFinal: Boolean) {
                if (isFinal) showSelectionPanel(selection)
            }

            override fun onCleared() = showSelectionPanel(null)
        }
        scope.launch { session.state.map { it.progress }.distinctUntilChanged().drop(1).collect(::showProgress) }
    }

    // ---- Beginning and end

    fun isOf(path: String) = path == route.filePath || path == session.book?.fileInfo?.pathNameWA

    /** As soon as the page has its size: before that, the book would be laid out for another one. */
    fun load() {
        session.start(page.width, page.height, DecimalFormatSymbols(SettingsManager.activeLang.locale).decimalSeparator)
        isStarted = true
        session.setSettings(settings)
        if (accentColor != 0) session.setAccentColor(accentColor)
        val address = BookAddress.parse(reader.filesFromOutside[route.filePath]?.ifEmpty { null } ?: AppScreens.lookupPathOf(route.filePath))
        model.bookTitle.value = model.bookLoadingState.value.title
        model.updateBookLoading(ReaderViewModel.ReaderLoadingPhase.LoadingMetadata, textOf(Res.string.loading), 50, true, route.filePath)
        scope.launch {
            // If this book was just left, its place is still being saved
            BackgroundThread.await { }
            // Until such a file was read, it could be any book of the library
            val isFromOutside = reader.filesFromOutside[route.filePath] == ""
            val hold = DeviceSync.current.hold(address.takeIf { !isFromOutside }, isReader = true, bookId = route.bookId)
            this@OpenBook.hold = hold
            // Where a chapter begins, or a page that was typed, is only known when the whole book is there
            val isPageKnown = beginning.chapter < 0 && !beginning.isReadAloud && route.bookId?.let(reader.edited::has) != true
            session.load(
                address, route.bookId, isFromOutside, beginning.place, onAnotherBook = hold::becomesUnknown,
                onFirstPage = if (isPageKnown) ::beginAhead else null,
                onDone = { begin(hold) }, onFailed = { fail(address, it) }
            )
        }
    }

    private var isShown = false

    /** The page is there, the rest of the book follows. */
    private fun beginAhead() {
        isShown = true
        model.completeBookLoading()
        scope.launch { takeFocus() }
    }

    private fun begin(hold: DeviceSync.Hold) {
        val book = session.book ?: return
        hold.becomes(book)
        reader.filesFromOutside.computeIfPresent(route.filePath) { _, _ -> book.fileInfo.pathNameWA }
        DeviceSync.current.request()
        model.bookTitle.value = book.title
        scope.launch {
            panels.begin(beginning.chapter, book.id?.let(reader.edited::take))
            if (!isShown) {
                model.completeBookLoading()
                takeFocus()
            }
            if (beginning.isReadAloud) readAloud.start()
            delay(REST_MILLIS)
            if (!main.incognitoMode.value) {
                val chapters = panels.chapters().map { BookOverviewChapterUi(it.page, it.title, it.level) }
                if (chapters.isNotEmpty()) BookOverviewCache.save(program.library, book, chapters)
            }
        }
    }

    private fun fail(address: BookAddress, reason: Exception) {
        val details = when (reason) {
            is NoFileException -> textOf(Res.string.file_not_found, route.filePath.substringAfterLast('/'))
            else -> "${reason::class.java.simpleName}: ${reason.message?.ifBlank { null } ?: textOf(Res.string.error_no_details)}"
        }
        model.failBookLoading(textOf(Res.string.error_while_opening, (address.place as? BookAddress.Place.InLibrary)?.path ?: address.toText()), details)
    }

    /** Can be called twice: the window and the end of the program don't know of each other. */
    fun close() {
        if (isClosed) return
        isClosed = true
        readAloud.close()
        scope.cancel()
        val book = session.book?.takeIf { session.isOpen && !main.incognitoMode.value }?.let(::BookInfo)
        if (book != null) BackgroundThread.postBackground {
            program.lastPage.remember(book, quoteFrom(session.document.getPageText(QUOTE_SOURCE).orEmpty()))
        }
        session.close()
        session.dispose()
        hold?.let(DeviceSync.current::releaseWhenSaved)
        page.clear()
    }

    private fun showProgress(progress: ReaderProgress?) {
        if (progress == null) return model.hideProgress()
        val task = when (progress.step) {
            ReaderProgress.Step.LOADING -> Res.string.progress_task_loading
            ReaderProgress.Step.FORMATTING -> Res.string.progress_task_formatting
        }
        val book = session.book
        model.showProgress(
            textOf(task), progress.percent, isIndeterminate = false, filePath = book?.fileInfo?.pathNameWA.orEmpty(),
            title = book?.title, authors = book?.authors?.joinToString(", "), format = book?.format?.name
        )
    }

    fun setInFront(isInFront: Boolean) {
        page.isInFront = isInFront
        if (isInFront) {
            session.clock.start()
            if (isPageFree) scope.launch { takeFocus() }
        }
        else {
            session.clock.stop()
            session.savePlace()
        }
    }

    /** Whether nothing is on top of the page. Then it has the keys. */
    var isPageFree = true
        set(value) {
            field = value
            if (value) scope.launch { takeFocus() }
        }

    fun resume() {
        if (!main.incognitoMode.value) session.clock.resume()
    }

    private suspend fun takeFocus() {
        // What was on top of the page has to be gone
        delay(FRAME_MILLIS)
        if (isPageFree) focusOnPage()
    }

    private fun focusOnPage() {
        try {
            focus.requestFocus()
        } catch (e: IllegalStateException) {
            log.debug("the page isn't there: $e")
        }
    }

    // ---- Settings

    fun useSettings(all: SRProperties) {
        settings = SRProperties(all)
        if (isStarted) session.setSettings(settings)
        readAloud.useSettings()
    }

    private var accentColor = 0
    private var isStarted = false

    fun setAccentColor(color: Int) {
        if (color == accentColor) return
        accentColor = color
        if (isStarted) session.setAccentColor(color)
    }

    /** @param steps larger with more than 0; 0 for the size that the program has chosen */
    private fun changeTextSize(steps: Int) {
        val key = PropNames.Engine.PROP_FONT_SIZE
        val usual = program.screen.fontSize
        val now = settings.getInt(key, usual)
        fun pixels(points: Float) = Utils.convertUnits(points, Utils.Units.PT, Utils.Units.PX).roundToInt()
        val step = (now * SIZE_STEP).roundToInt().coerceAtLeast(1)
        val wanted = if (steps == 0) usual else (now + steps * step).coerceIn(pixels(ReaderStyleLimits.MIN_FONT_SIZE_PT), pixels(ReaderStyleLimits.MAX_FONT_SIZE_PT))
        reader.changeSettings(SRProperties().apply { setInt(key, wanted) })
    }

    // ---- Moving in the book

    fun turn(direction: Int) {
        if (session.isReadable) page.turnTo(direction)
    }

    /** @param number from 1 on */
    fun goToPage(number: Int) {
        val direction = panels.directionTo(number) ?: return run(ReaderCommand.DCMD_GO_PAGE, number - 1)
        if (direction != 0) turn(direction)
    }

    fun goByChapter(direction: Int) = run(ReaderCommand.DCMD_MOVE_BY_CHAPTER, direction)

    private fun run(command: ReaderCommand, param: Int = 0) {
        if (session.isReadable) session.run(command, param)
    }

    private val isScrolled get() = !session.images.isPageMode

    /** @param part of the height of the page */
    private fun scroll(part: Float) = run(ReaderCommand.DCMD_SCROLL_BY, (page.height * part).roundToInt())

    fun answerArrival(arrival: DeviceSync.Arrival, isWanted: Boolean) {
        if (isWanted) {
            session.goTo(arrival.place.startPos, percent = arrival.place.percent)
            // The new place has to be in the database before the answer, or the old one would look like a change
            session.placeNow(isSaved = true)
        }
        DeviceSync.current.answer(arrival.fingerprint, if (isWanted) arrival.deviceId else "")
    }

    // ---- The mouse

    private val wheel = WheelPages()

    /** What the first of perhaps two clicks does. The second one selects a word instead. */
    private var firstClick: Pair<Job, Offset>? = null

    override fun onPress() {
        if (isPageFree) focusOnPage()
    }

    /** To wait here for a second click would hold up everybody who only wants to turn a page or see the menu. */
    override fun onClick(at: Offset): Boolean {
        firstClick = null
        if (!session.isOpen) {
            // What is below the pointer can't be asked for yet
            if (session.isPageAhead) turn(sideOf(at))
            return true
        }
        if (session.selection.isThere) {
            session.selection.clear()
            return true
        }
        val job = click(at)
        val isTurn = sideOf(at) != 0
        if (!isTurn) firstClick = job to at
        return isTurn
    }

    /** The second click has met the panel that the first one has opened. */
    fun onSecondClick() {
        firstClick?.let { (_, at) -> onDoubleClick(at) }
    }

    private fun click(at: Offset): Job {
        val (x, y) = at.x.roundToInt() to at.y.roundToInt()
        return scope.launch {
            val (link, bookmark) = BackgroundThread.await {
                val link = session.document.checkLink(x, y, (LINK_REACH_DP * program.screen.scale).roundToInt())
                link to if (link == null) session.document.checkBookmark(x, y) else null
            }
            when {
                link != null && link.startsWith("#") -> session.followLink(link) { from -> from?.let { model.focusBookmark(it, returnToPage = true) } }
                link != null && (link.startsWith("http://") || link.startsWith("https://")) -> reader.openLink(link)
                bookmark != null && bookmark.type != Bookmark.TYPE_POSITION -> panels.editFound(bookmark)
                else -> sideOf(at).let { if (it == 0) model.requestMenuOpen() else turn(it) }
            }
        }
    }

    override fun onHold(at: Offset) = onDoubleClick(at)

    override fun onDoubleClick(at: Offset) {
        firstClick?.first?.cancel()
        firstClick = null
        if (!session.isOpen) return
        val (x, y) = at.x.roundToInt() to at.y.roundToInt()
        scope.launch {
            val picture = BackgroundThread.await { session.document.getEmbeddedImage(x, y, pictureAllocator)?.toImageBitmap() }
            if (picture != null) model.openPicture.value = OpenPicture(picture) else session.selection.selectWord(x, y)
        }
    }

    override fun onDrag(from: Offset, to: Offset, isDone: Boolean) {
        if (!session.isOpen) return
        session.selection.drag(from.x.roundToInt(), from.y.roundToInt(), to.x.roundToInt(), to.y.roundToInt(), model.selectionWholeWords.value, isDone)
    }

    fun onMenu() {
        firstClick = null
        model.requestMenuOpen()
    }

    override fun onWheel(lines: Float) {
        if (isScrolled) return scroll(lines * WHEEL_PART)
        val direction = wheel.add(lines)
        if (direction != 0) turn(direction)
    }

    /** What a click at a place does: 1 for the next page, -1 for the one before, 0 for the menu. */
    private fun sideOf(at: Offset): Int = when ((at.x * 3 / page.width.coerceAtLeast(1)).toInt()) {
        0 -> -1
        1 -> 0
        else -> 1
    }

    // ---- Selected text

    private fun showSelectionPanel(selection: Selection?) {
        if (selection == null) {
            model.selectionPanel.value = ReaderViewModel.SelectionPanel.Closed
            return
        }
        val height = session.images.height.coerceAtLeast(1).toFloat()
        model.selectionExtent.value = selection.startHandleWndPos.y / height to selection.endHandleWndPos.y / height
        model.selectionPanel.value = ReaderViewModel.SelectionPanel.Open
    }

    fun copySelection() {
        val text = session.selection.current?.text?.ifEmpty { null } ?: return
        if (!DesktopActions.current.copy(text)) return
        val title = session.book?.run { title ?: fileInfo.fileName } ?: textOf(Res.string.untitled)
        program.services.showMessage(textOf(Res.string.quote_copied_from__, title))
    }

    // ---- Keys and commands

    fun onKey(event: KeyEvent): Boolean {
        val key = PageKey.of(event) ?: return false
        model.openPicture.value?.let { return useKey(it, key) }
        when (key) {
            PageKey.NEXT_PAGE -> turn(1)
            PageKey.PREVIOUS_PAGE -> turn(-1)
            PageKey.DOWN -> if (isScrolled) scroll(KEY_PART) else turn(1)
            PageKey.UP -> if (isScrolled) scroll(-KEY_PART) else turn(-1)
            PageKey.START -> run(ReaderCommand.DCMD_BEGIN)
            PageKey.END -> run(ReaderCommand.DCMD_END)
            PageKey.NEXT_CHAPTER -> goByChapter(1)
            PageKey.PREVIOUS_CHAPTER -> goByChapter(-1)
            PageKey.MENU -> onMenu()
            PageKey.SEARCH -> search()
            PageKey.COPY -> copySelection()
            PageKey.LARGER -> changeTextSize(1)
            PageKey.SMALLER -> changeTextSize(-1)
            PageKey.USUAL_SIZE -> changeTextSize(0)
        }
        return true
    }

    /** The page has the keys also while there is a picture on top of it. */
    private fun useKey(picture: OpenPicture, key: PageKey): Boolean {
        when (key) {
            PageKey.NEXT_PAGE -> picture.look(1, 0)
            PageKey.PREVIOUS_PAGE -> picture.look(-1, 0)
            PageKey.DOWN -> picture.look(0, 1)
            PageKey.UP -> picture.look(0, -1)
            PageKey.LARGER -> picture.zoomIn()
            PageKey.SMALLER -> picture.zoomOut()
            PageKey.USUAL_SIZE -> picture.fit()
            else -> return false
        }
        return true
    }

    fun search() {
        model.searchBookInfo.value = BookInfo(session.book ?: return)
        model.requestSearchOpen()
    }

    fun markPage() {
        session.markPage()
        // As soon as it is there
        BackgroundThread.postBackground { BackgroundThread.postGUI { model.readerBookmarks.value = session.bookmarks() } }
    }

    fun showDetails() {
        val book = session.book?.takeIf { session.isOpen } ?: return
        navController.navigate(BookInfoRoute(filePath = book.fileInfo.pathNameWA ?: route.filePath, fromReader = true, bookId = book.id))
    }

    private companion object {
        val log = SRLog.create("reader")

        /** The book is read, and not only opened by mistake. */
        const val REST_MILLIS = 2000L
        const val FRAME_MILLIS = 50L
        const val QUOTE_SOURCE = 1200
        const val LINK_REACH_DP = 3f
        const val SIZE_STEP = .06f

        // Of the height of the page
        const val WHEEL_PART = .1f
        const val KEY_PART = .1f
    }
}
