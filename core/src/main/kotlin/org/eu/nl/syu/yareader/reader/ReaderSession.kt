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

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.core.AppResources
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.LibraryDatabase
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitLoadBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.engine.BatteryCharger
import org.eu.nl.syu.yareader.engine.BatteryState
import org.eu.nl.syu.yareader.engine.CacheUpdateResult
import org.eu.nl.syu.yareader.engine.DocViewCallback
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.EngineTask
import org.eu.nl.syu.yareader.engine.PageInsets
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.library.BookHandle
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.FileState
import org.eu.nl.syu.yareader.library.OpenResult
import org.eu.nl.syu.yareader.library.addOwnCopy
import org.eu.nl.syu.yareader.library.hasFileOf
import org.eu.nl.syu.yareader.library.loadDocument
import org.eu.nl.syu.yareader.library.loadForPage
import org.eu.nl.syu.yareader.library.updateBookInfo
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.models.PositionProperties
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager

/**
 * Reads one book at a time: opens it, moves in it, remembers where the user was, and has its pages drawn on a
 * [PageSurface]. The same on all systems.
 *
 * @param release takes the memory of a page back, where that has to be done
 * @param now for the reading time, in milliseconds
 * @param onNotCopied there was no room for the app's own copy of a book, so it isn't opened. On the main thread
 *
 * Functions are for the main thread, unless something else is said. The [document] is only for the thread of the engine.
 */
class ReaderSession(
    private val library: LibraryAccess,
    private val storage: BookStorage,
    private val resources: AppResources,
    private val backgrounds: PageBackgrounds,
    private val texts: Texts,
    private val surface: PageSurface,
    allocator: PixelAllocator,
    release: (PixelTarget) -> Unit = {},
    private val genres: () -> GenresCollection? = { null },
    private val isIncognito: () -> Boolean = { false },
    private val onNotCopied: () -> Unit = {},
    now: () -> Long = Utils::uptime,
) {
    /** What the engine writes on pages in the language of the user. */
    interface Texts {
        val noBookTitle: String
        val noBookText: String
        val errorTitle: String
        fun errorText(address: String): String

        /** With "%d" for the number. */
        val pagesLeftInChapter: String
    }

    val document: EngineDocument = ReaderEngines.active.createDocument()
    val images = PageImages(document, allocator, release) { document.setBatteryState(battery.state, battery.charger, battery.level) }
    val selection = TextSelection(this)
    val clock = ReadingClock(isCounted = { !isIncognito() }, mayBegin = ::isTimeOfInterest, now = now, onRead = ::saveSitting)

    private val _state = MutableStateFlow(ReaderState())
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    /** The open book, or the one that is being opened. Its position is only as new as it was last saved. */
    @Volatile
    var book: BookInfo? = null
        private set

    @Volatile
    var isOpen = false
        private set(value) {
            field = value
            _state.update { it.copy(isOpen = value) }
        }

    /**
     * The page where the user has stopped can be seen, but the rest of the book is still being loaded: a long one takes a
     * while. That page stays until [isOpen], and who turns pages in the meantime gets there then.
     */
    @Volatile
    var isPageAhead = false
        private set

    /** The user can turn pages, even if some of them come a bit later. */
    val isReadable: Boolean get() = isOpen || isPageAhead

    /** What the user wanted while there was only that page. For the main thread. */
    private val waiting = ArrayList<() -> Unit>()

    @Volatile
    private var isReady = false

    @Volatile
    private var settings = SRProperties()

    @Volatile
    private var contents: DocumentTOCItem? = null

    @Volatile
    private var battery = Battery(BatteryState.NoBattery, BatteryCharger.None, 0)
    private var statusBar = StatusBarLayout.from { null }
    private var background: SettingsManager.PageBackgroundInfo? = null
    private var isTimeKeptWhenFinished = true

    private val scope = CoroutineScope(SupervisorJob() + TaskQueues.main.asDispatcher())
    private var loading: Job? = null

    private data class Battery(val state: BatteryState, val charger: BatteryCharger, val level: Int)

    /** The color behind the text, for where no page is. */
    @Volatile
    var backgroundColor = 0xFFFFFF
        private set

    @Volatile
    private var textColor = 0

    @Volatile
    private var accentColor = 0x808080

    /** For [TextSelection.marked]. */
    @Volatile
    var selectionTint = SelectionTint.of(0xFFFFFF, 0, 0x808080)
        private set

    /** The user has chosen to scroll instead of turning pages. */
    val isScrollChosen: Boolean get() = settings.getInt(PropNames.Engine.PROP_PAGE_VIEW_MODE, 1) == 0

    // ---- Beginning and end

    /** Has to be called once, before anything else. */
    fun start(width: Int, height: Int, decimalSeparator: Char) {
        document.setDocViewCallback(Callback())
        BackgroundThread.postBackground {
            document.createDocView()
            document.createDefaultDocument(texts.noBookTitle, texts.noBookText)
            document.setDecimalPointChar(decimalSeparator)
            isReady = true
            setPageSize(width, height)
        }
        requested = width to height
    }

    fun setDecimalSeparator(separator: Char) = BackgroundThread.postBackground { document.setDecimalPointChar(separator) }

    /** Saves the book and closes it. */
    fun close(onClosed: () -> Unit = {}) {
        BackgroundThread.ensureGUI()
        val isLoading = loading?.isActive == true
        loading?.cancel()
        waiting.clear()
        if (!isOpen) {
            // Otherwise the engine would keep a book that nobody reads
            if (isLoading) onEngine(::closeDocument)
            return
        }
        cancelCaching()
        save()
        onEngine({
            if (isOpen) {
                isOpen = false
                closeDocument()
            }
        }, onClosed)
    }

    /** On the thread of the engine. */
    private fun closeDocument() {
        isPageAhead = false
        isLookAhead = false
        contents = null
        _state.update { it.copy(page = 0, pageCount = 0, percent = 0, chapter = null, canGoBack = false) }
        document.processCommand(ReaderCommand.DCMD_CLOSE_BOOK, 0)
    }

    /** Nothing can be used after this. Close the book first. */
    fun dispose() {
        scope.cancel()
        // Pages are drawn on this thread: their memory can't be taken away in the middle of it
        BackgroundThread.postBackground {
            if (isReady) {
                isReady = false
                document.recycle()
            }
            images.clear()
        }
    }

    /** Runs [work] on the thread of the engine, and [then] on the main one unless there was an error. */
    internal fun onEngine(work: () -> Unit, then: () -> Unit = {}) = BackgroundThread.postEngineTask(object : EngineTask() {
        override fun work() = work()
        override fun done() = then()
        override fun fail(e: Exception) = log.error("the engine has failed", e)
    })

    // ---- Opening a book

    /**
     * Opens a book. If another one is being opened, that is given up.
     *
     * @param address where it is, or was when somebody has looked last
     * @param bookId of the library. Then it is found also if its file has been moved in the meantime.
     * @param onAnotherBook the file isn't the one that the library knows, so from now on it could be any book. Until this
     * was called, or everything is done, only the book that was asked for is in use.
     * @param onFailed with a [NoFileException] if there is no file to open
     * @param isFromOutside a file that the library may have at another place. If it doesn't, it gets a copy.
     * @param position where to begin, if that isn't where the user has stopped
     * @param onFirstPage the page can be seen already, but the book is so long that it isn't open yet, see [isPageAhead].
     * After it comes [onDone], or [onFailed]. Null if another page is wanted.
     */
    fun load(
        address: BookAddress,
        bookId: Long? = null,
        isFromOutside: Boolean = false,
        position: String? = null,
        onAnotherBook: () -> Unit = {},
        onFirstPage: (() -> Unit)? = null,
        onDone: () -> Unit = {},
        onFailed: (Exception) -> Unit = {},
    ) {
        BackgroundThread.ensureGUI()
        log.info("load($address, id=$bookId)")
        save()
        loading?.cancel()
        waiting.clear()
        val opening = Opening(position, onAnotherBook, onFirstPage)
        loading = scope.launch {
            try {
                val stored = findStored(address, bookId)
                val place = stored?.fileInfo?.address ?: withContext(Dispatchers.IO) { storage.portable(address) }
                if (isOpen && book?.fileInfo?.address == place) {
                    onDone()
                    draw()
                    return@launch
                }
                val isKnownPlace = open(place, stored ?: library.awaitLoadBookInfo(FileInfo(place.toText())), isFromOutside, opening)
                isOpen = true
                isPageAhead = false
                hideProgress()
                // Without this, nothing counted until something had been in front of the page
                if (surface.isInFront) clock.start()
                draw()
                onDone()
                saveOpened(isKnownPlace)
                waiting.toList().also { waiting.clear() }.forEach { it() }
            } catch (e: Exception) {
                // If it was given up, the session already belongs to another book, or it is over
                ensureActive()
                log.error("cannot open '$address'", e)
                showFailed(address)
                onFailed(e)
            }
        }
    }

    /** What whoever has asked for a book wants, see [load]. */
    private class Opening(val position: String?, val onAnotherBook: () -> Unit, val onFirstPage: (() -> Unit)?)

    private suspend fun findStored(address: BookAddress, bookId: Long?): BookInfo? {
        val stored = bookId?.let { id -> library.awaitFindBooks(BookInfo().apply { this.id = id }).firstOrNull { it.id == id } }
            ?: library.awaitLoadBookInfo(FileInfo(address.toText()))
        // Nobody knows yet which book that file is: the library may have it from another place, with what was read in it
        return stored?.takeUnless { it.isOnlyListed && address.isInLibrary }
    }

    /** Runs on the thread of the engine. After it, this is still the book that is to be opened. */
    private suspend fun <T> withEngine(block: () -> T): T = BackgroundThread.await(block).also { currentCoroutineContext().ensureActive() }

    /**
     * Opens the file and finds out which book it is. That one is [book] afterwards.
     *
     * @return whether it is known where the user has stopped reading. Then the page is there.
     */
    private suspend fun open(address: BookAddress, stored: BookInfo?, isFromOutside: Boolean, opening: Opening): Boolean {
        val asked = stored?.let(::BookInfo) ?: newBook(address)
        if (asked.notReadingYet) BookStyles.useDefaults(asked, areStylesWanted, areFontsWanted)
        // Between opening the file and the "try" nothing may interrupt this, or it would never be closed
        val file = BackgroundThread.await {
            val result = storage.open(address)
            // The book that was open has been saved, and nothing is to be saved before it is known which one this is
            isOpen = false
            book = asked
            lastSaved = null
            closeDocument()
            when (result) {
                is OpenResult.Opened -> result.book
                is OpenResult.NotThere -> throw NoFileException(address, FileState.NOT_THERE)
                is OpenResult.NoAccess -> throw NoFileException(address, FileState.NO_ACCESS)
                is OpenResult.Failed -> throw result.cause
            }
        }
        try {
            currentCoroutineContext().ensureActive()
            val read = newBook(address)
            withEngine {
                // What another app gives can't always be read twice, and it can be any book
                val isPageWanted = opening.onFirstPage != null && !isFromOutside && address.place !is BookAddress.Place.FromOutside
                if (!isPageWanted || !loadForPage(file, address, asked, opening)) loadFile(file, address, asked)
                document.updateBookInfo(read, address, file.name, genres())
            }
            val found: BookInfo
            if (OpenedBook.isToBeFound(address, stored, read, isFromOutside)) {
                opening.onAnotherBook()
                val candidates = library.awaitFindBooks(read)
                val known = withContext(Dispatchers.IO) { OpenedBook.choose(candidates, storage::hasFileOf) }
                found = when {
                    known != null -> known
                    // Nobody has scanned the library folder since it was put there
                    stored == null && address.isInLibrary -> read
                    else -> addCopy(file, read)
                }
                log.info("'$address' is '${found.fileInfo.pathNameWA}'")
                OpenedBook.fillIn(found, read)
                if (!OpenedBook.isShownAlike(found, asked)) withEngine {
                    // What another app gives can't always be read twice
                    if (address.place is BookAddress.Place.FromOutside) useStyles(BookStyles.changes(asked, found))
                    else loadFile(file, address, found)
                }
            } else {
                found = asked
                withEngine { fillIn(found, address, file.name) }
                if (address.isInLibrary) OpenedBook.fillIn(found, read)
            }
            return withEngine {
                book = found
                placeOfUser = null
                isEstimatedPlace = false
                clock.reset(found.lastPosition?.readingTime ?: 0L)
                document.setBookmarks(found)
                showDetails(found)
                // Some of them depend on the book, such as the language of its text. Usually that was known before
                useSettings()
                document.requestRender()
                contents = document.getTOC()
                val place = opening.position ?: found.lastPosition?.startPos
                if (place != null) moveTo(place, if (opening.position == null) found.lastPosition?.percent else null)
                updateState()
                place != null
            }
        } finally {
            file.close()
        }
    }

    /**
     * Shows the page where the user has stopped, before the rest of a long book is loaded.
     *
     * @return whether the whole book is there already
     */
    private fun loadForPage(file: BookHandle, address: BookAddress, look: BookInfo, opening: Opening): Boolean {
        prepareLoading(look)
        val place = opening.position ?: look.lastPosition?.startPos
        when (load { document.loadForPage(file, address, place) }) {
            EngineDocument.Loaded.NOTHING -> throw IOException("Cannot read document")
            EngineDocument.Loaded.WHOLE -> {
                // Usually it is laid out as well. Otherwise that takes as long as loading it
                document.setBookmarks(look)
                showDetails(look)
                images.invalidate()
                if (place != null && images.prepareAhead(place)) showFirstPage(opening)
                return true
            }
            EngineDocument.Loaded.PART -> Unit
        }
        document.setBookmarks(look)
        showDetails(look)
        if (place != null) moveTo(place)
        images.invalidate()
        if (images.prepare(0) != null) showFirstPage(opening)
        return false
    }

    private fun showFirstPage(opening: Opening) {
        hideProgress()
        isPageAhead = true
        surface.show(images)
        opening.onFirstPage?.let { tell -> BackgroundThread.postGUI { if (isPageAhead || isOpen) tell() } }
    }

    @Throws(IOException::class)
    private fun loadFile(file: BookHandle, address: BookAddress, look: BookInfo) {
        prepareLoading(look)
        if (!load { document.loadDocument(file, address) }) throw IOException("Cannot read document")
    }

    /** All that changes the layout comes before it is made: a long book takes a while to be laid out again. */
    private fun prepareLoading(look: BookInfo) {
        BackgroundThread.ensureBackground()
        resizeBeforeLoading()
        showProgress(ReaderProgress.Step.LOADING, 0)
        applied = null
        applySettings(look.language)
        useStyles(BookStyles.commands(look))
    }

    private fun <T> load(work: () -> T): T = try {
        work()
    } catch (e: OutOfMemoryError) {
        throw IOException("The book is too big for the memory of this device", e)
    }

    private fun useStyles(commands: Map<ReaderCommand, Int>) = commands.forEach { (command, value) -> document.processCommand(command, value) }

    private val areStylesWanted: Boolean
        get() = BookStyles.areStylesWanted(settings)

    private val areFontsWanted: Boolean
        get() = BookStyles.areFontsWanted(settings)

    private fun newBook(address: BookAddress) = BookInfo(address.toText()).apply {
        domVersion = ReaderEngines.active.defaultRenderingMode.domVersion
        blockRenderingFlags = ReaderEngines.active.defaultRenderingMode.blockRenderingFlags
        BookStyles.useDefaults(this, areStylesWanted, areFontsWanted)
    }

    /**
     * Fills in what the engine knows about the open book.
     *
     * For a book of the library that is only what belongs to the file: its title and so on may have been edited since
     * they were read from there.
     */
    private fun fillIn(book: BookInfo, address: BookAddress, fileName: String) {
        val stored = BookInfo(book)
        document.updateBookInfo(book, address, fileName, genres())
        if (stored.id == null) return
        // Without a title the details were never read from the file, but the series may have been changed anyway
        if (!stored.title.isNullOrBlank()) book.copyDetailsFrom(stored) else book.keepEditsOf(stored)
    }

    /** The library knows a copy as soon as there is one, or there is none. */
    private suspend fun addCopy(file: BookHandle, read: BookInfo): BookInfo = withContext(NonCancellable) {
        val copy = withContext(Dispatchers.IO) { storage.addOwnCopy(read, file.stream(), file.parts().size.takeIf { it > 0 }) }
        if (copy != null) {
            copy.updateAccess()
            if (library.awaitSaveBookInfo(copy)) return@withContext copy
            withContext(Dispatchers.IO) { copy.fileInfo.address?.let(storage::undoAdd) }
        }
        onNotCopied()
        throw IOException("Failed to save a copy of the book")
    }

    private fun saveOpened(isKnownPlace: Boolean) = BackgroundThread.postBackground {
        val opened = book?.let(::BookInfo) ?: return@postBackground
        opened.updateAccess()
        library.withLibrary { database ->
            if (isIncognito()) return@withLibrary
            if (opened.id != null) database.saveBookInfo(opened)
            else database.saveBookInfo(opened) { isSaved -> if (isSaved) adoptStored(database, opened, !isKnownPlace) }
            opened.fileInfo.pathNameWA?.let { database.setCurrentBook(it, Utils.timeStamp()) }
        }
    }

    /**
     * Takes over the record of a book that has just been saved for the first time.
     *
     * Until the open book has the id of its record, each save looks like the first one, and the database
     * then keeps what it has stored. A bookmark deleted by the user would come back.
     *
     * @param isPlaceWanted go to the stored position, if this book is already known under another path
     */
    private fun adoptStored(database: LibraryDatabase, saved: BookInfo, isPlaceWanted: Boolean) = database.findBooks(saved) { books ->
        val path = saved.fileInfo.pathNameWA
        val stored = books?.firstOrNull { it.fileInfo.pathNameWA == path } ?: return@findBooks
        val current = book ?: return@findBooks
        // Done already, or another book is open now
        if (current.id != null || current.fileInfo.pathNameWA != path) return@findBooks
        current.id = stored.id
        // The library may have known the file under another path, with a title or series that was edited there
        current.copyDetailsFrom(stored)
        for (i in 0 until stored.bookmarkCount) current.addBookmark(Bookmark(stored.getBookmark(i)))
        val place = stored.lastPosition
        BackgroundThread.postBackground {
            showDetails(current)
            if (stored.bookmarkCount > 0) {
                document.setBookmarks(current)
                redraw()
            }
            if (isPlaceWanted && place != null) {
                current.setLastPosition(Bookmark(place))
                place.startPos?.let(::moveTo)
                draw()
            }
        }
    }

    private fun showFailed(address: BookAddress) {
        isOpen = false
        isPageAhead = false
        waiting.clear()
        book = null
        _state.value = ReaderState()
        BackgroundThread.executeBackground {
            document.createDefaultDocument(texts.errorTitle, texts.errorText(address.toText()))
            document.requestRender()
            redraw()
        }
    }

    private fun showProgress(step: ReaderProgress.Step, percent: Int) {
        // Who can read already isn't waiting
        if (!isPageAhead && !isLookAhead) _state.update { it.copy(progress = ReaderProgress(step, percent)) }
    }

    private fun hideProgress() = _state.update { it.copy(progress = null) }

    /** What the engine tells while it loads and lays out a book. All on its thread. */
    private inner class Callback : DocViewCallback {
        override fun onLoadFileStart(filename: String?) {
            cancelCaching()
            showProgress(ReaderProgress.Step.LOADING, 10)
        }

        override fun onLoadFileFormatDetected(fileFormat: DocumentFormat?): String? =
            fileFormat?.let { resources.read("css/${it.cssName}")?.decodeToString() }

        override fun onLoadFileEnd() = Unit
        override fun onLoadFileFirstPagesReady() = Unit
        override fun onLoadFileProgress(percent: Int) = showProgress(ReaderProgress.Step.LOADING, percent * 4 / 10 + 10)
        override fun onFormatStart() = showProgress(ReaderProgress.Step.FORMATTING, 50)
        override fun onFormatProgress(percent: Int) = showProgress(ReaderProgress.Step.FORMATTING, percent / 2 + 50)

        override fun onFormatEnd() {
            hideProgress()
            // While a book is loaded, its page is drawn at the end of that
            if (isOpen) draw()
            keepInCache()
            contents = document.getTOC()
        }

        override fun onExportProgress(percent: Int) = Unit
        override fun onLoadFileError(message: String?) = log.debug("loading: $message")
        override fun onExternalLink(url: String?, nodeXPath: String?) = Unit
        override fun onImageCacheClear() = images.invalidate()
        override fun onRequestReload() = false
    }

    // ---- The size and the look of pages

    @Volatile
    private var requested = 0 to 0

    /**
     * Where the user was before the size has changed, until they move. A page of another size begins earlier, so
     * without this the book would go back a bit with each change. On the thread of the engine.
     */
    @Volatile
    private var placeOfUser: String? = null

    /** True while showing an approximate page from a percent fallback; don't overwrite the saved place until the user moves. */
    @Volatile
    private var isEstimatedPlace = false

    /**
     * The surface has another size. The place in the book stays.
     *
     * @param onDrawn the first page of that size was drawn
     */
    fun resize(width: Int, height: Int, onDrawn: () -> Unit = {}) {
        val size = width.coerceAtLeast(MIN_SIZE) to height.coerceAtLeast(MIN_SIZE)
        requested = size
        if (size == images.width to images.height) return redrawIfSteady()
        onEngine({
            // Only the last size counts
            if (size != requested || size == images.width to images.height) return@onEngine
            val place = placeOfUser ?: document.getCurrentPageBookmark()?.startPos?.takeIf { isOpen }
            val wasEstimated = isEstimatedPlace
            setPageSize(size.first, size.second)
            place?.let(::moveTo)
            placeOfUser = place
            isEstimatedPlace = wasEstimated
        }) { draw(onDrawn) }
    }

    /**
     * Gives the document the size of the surface before it is loaded.
     *
     * Resize requests are delayed, so without this the document is laid out for the initial size first
     * and then again for the real one. The engine also stores the first layout in its cache, where it is
     * useless: the book would be laid out twice every time it is opened.
     */
    private fun resizeBeforeLoading() {
        val size = surface.width to surface.height
        if (size.first < MIN_SIZE || size.second < MIN_SIZE || size == images.width to images.height) return
        requested = size
        setPageSize(size.first, size.second)
    }

    /** On the thread of the engine. */
    private fun setPageSize(width: Int, height: Int) {
        images.resize(width, height)
        keepClearOfCamera()
    }

    private var shape = ScreenShape.PLAIN
    private var insets = PageInsets.NONE

    /** The status bar goes around a camera by itself, but the text of a page has to begin below it. On the thread of the engine. */
    private fun keepClearOfCamera() {
        val isAllowed = settings.getBool(PropNames.App.READER_FULLSCREEN_CUTOUT_OVERLAP, false)
        val now = if (isAllowed) PageInsets.NONE else shape.insets(images.width, images.height)
        if (now == insets) return
        insets = now
        document.applyPageInsets(now, allowPageHeaderOverlap = true)
    }

    /** The colour of the ribbon in the status bar, which marks the open page. */
    fun setAccentColor(color: Int) {
        accentColor = color
        tintSelection()
        change { document.setStatusAccentColor(color) }
    }

    private fun tintSelection() {
        selectionTint = SelectionTint.of(backgroundColor, textColor, accentColor)
    }

    /** @param isDrawn false if the page is about to get another size, and is drawn then */
    fun setScreenShape(shape: ScreenShape, isDrawn: Boolean) = BackgroundThread.executeBackground {
        val place = placeOfUser ?: document.getCurrentPageBookmark()?.startPos?.takeIf { isOpen }
        val wasEstimated = isEstimatedPlace
        val before = insets
        this.shape = shape
        document.setScreenShape(shape)
        keepClearOfCamera()
        if (insets != before) place?.let(::moveTo)
        placeOfUser = place
        isEstimatedPlace = wasEstimated
        images.invalidate()
        if (isDrawn) draw()
    }

    /** Changes how the page looks, and draws it again. */
    private fun change(work: () -> Unit) = BackgroundThread.executeBackground {
        work()
        redraw()
    }

    fun setBattery(state: BatteryState, charger: BatteryCharger, level: Int) {
        val now = Battery(state, charger, level)
        if (now == battery) return
        battery = now
        if (StatusBarItem.BATTERY in statusBar || StatusBarItem.BATTERY_PERCENT in statusBar) redrawIfSteady()
    }

    /** To be called now and then: the page may show the time. */
    fun checkTime() {
        if (StatusBarItem.CLOCK !in statusBar) return
        BackgroundThread.postBackground { if (document.isTimeChanged()) redrawIfSteady() }
    }

    private fun redrawIfSteady() {
        if (surface.isSteady) redraw()
    }

    /** All settings of the app, whether or not they are for the engine. */
    fun setSettings(all: SRProperties) {
        settings = SRProperties(all)
        isTimeKeptWhenFinished = all.getBool(PropNames.App.IGNORE_READING_TIME_WHEN_FINISHED, true)
        changeLook {
            applied = null
            useSettings()
        }
    }

    private fun useSettings() {
        applySettings(book?.language)
        keepClearOfCamera()
        showLookAhead()
        redraw()
    }

    /** How many changes of the look are waiting for the engine. */
    private val changesOfLook = AtomicInteger()

    /** Runs [work] on the thread of the engine. What it is laying out now is of no use any more. */
    private fun changeLook(work: () -> Unit) {
        changesOfLook.incrementAndGet()
        document.stopLayout()
        BackgroundThread.postBackground {
            changesOfLook.decrementAndGet()
            work()
        }
    }

    /**
     * The page is shown in its new look, but where all others begin isn't known yet. Unlike while [isPageAhead], the user
     * can do everything: it is done as soon as the book is laid out. On the thread of the engine.
     */
    @Volatile
    private var isLookAhead = false

    /** Shows what a change looks like before all of a long book is laid out again. On the thread of the engine. */
    private fun showLookAhead() {
        isLookAhead = false
        images.invalidate()
        // The places of what is selected are only known after that
        if (!isOpen || changesOfLook.get() > 0 || selection.current?.isNotEmpty == true) return
        surface.unlessTurning {
            if (!images.prepareAhead()) return@unlessTurning
            isLookAhead = true
            surface.show(images)
        }
    }

    /**
     * Without this, drawing would do it too, but nothing could end that.
     *
     * @return false if the look has changed again. Then the page is drawn after that change.
     */
    private fun layOut(): Boolean = !isOpen || changesOfLook.get() == 0 && document.layOut()

    /** What the engine has got for the book that is being opened, else null. On its thread. */
    private var applied: SRProperties? = null

    /** @param language of the text, null if it isn't known */
    private fun applySettings(language: String?) {
        BackgroundThread.ensureBackground()
        val props = SRProperties(settings)
        // Those that each book has for itself, see BookStyles
        for (key in OF_EACH_BOOK) props.remove(key)
        statusBar = StatusBarLayout.from(props::getProperty)
        // Not saved: it changes with the language of the app
        props.setProperty(PropNames.Engine.PROP_STATUS_CHAPTER_LEFT_FORMAT, texts.pagesLeftInChapter)
        // Without it, everything that a book measures in pixels, points or centimetres is tiny on the narrow pixels of a phone
        props.setInt(PropNames.Engine.PROP_RENDER_DPI, Utils.DPI_OF_BOOKS)
        useBackground(props.getProperty(PropNames.App.BACKGROUND_IMAGE, ""))
        backgroundColor = props.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF)
        textColor = props.getColor(PropNames.Engine.PROP_FONT_COLOR, 0)
        tintSelection()
        props.setColor(PropNames.Engine.PROP_HIGHLIGHT_SELECTION_COLOR, SelectionTint.plain(backgroundColor, textColor))
        // Has no effect when using legacy rendering
        if (!language.isNullOrEmpty() && props.getBool(PropNames.App.TEXTLANG_FALLBACK_MAIN_LANG_AUTOSET, true)) {
            props.setProperty(PropNames.Engine.PROP_TEXTLANG_MAIN_LANG, language)
        }
        // Many books ask for a font nobody has "or any serif". That is the font chosen for reading,
        // and not the one of the system, unless another one was set for it.
        val serif = PropNames.Engine.PROP_GENERIC_SERIF_FONT_FACE
        val readingFont = props.getProperty(PropNames.Engine.PROP_FONT_FACE, "")
        if (readingFont.isNotEmpty() && props.getProperty(serif, "") == SettingsManager.Defaults.GFF[serif].orEmpty()) {
            props.setProperty(serif, readingFont)
        }
        if (props == applied) return
        document.applySettings(props)
        applied = props
    }

    private fun useBackground(id: String) {
        val wanted = backgrounds.find(id)
        if (wanted == background) return
        background = wanted
        document.setPageBackgroundTexture(backgrounds.read(wanted), wanted.tiled)
    }

    /** The settings of the app together with those that only the open book has. */
    fun settingsOfBook(): SRProperties = SRProperties(settings).also { props -> book?.let { BookStyles.write(it, props) } }

    /** Changes those that only the open book has; others in [props] are ignored. */
    fun setSettingsOfBook(props: SRProperties) {
        val current = book?.takeIf { isOpen } ?: return redraw()
        val before = BookInfo(current)
        BookStyles.read(props, current, ReaderEngines.active.defaultRenderingMode)
        val changes = BookStyles.changes(before, current)
        if (changes.isEmpty()) return
        changeLook {
            useStyles(changes)
            showLookAhead()
            redraw()
        }
        if (!OpenedBook.isShownAlike(before, current)) save()
    }

    /** Whether the book looks as its publisher wanted it. */
    fun toggleStylesOfBook() {
        val current = book?.takeIf { isOpen } ?: return
        val areUsed = !current.isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG)
        setSettingsOfBook(SRProperties().apply { setBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, !areUsed) })
    }

    private var isScrolled = false

    /** How far the book was moved when it began to scroll. On the thread of the engine. */
    private var shift = 0

    /** Scrolls the book for a while, whatever is set: what is selected, or read aloud, can go on below the page. */
    fun setScrolled(value: Boolean) {
        BackgroundThread.ensureGUI()
        if (isScrolled == value) return
        isScrolled = value
        BackgroundThread.postBackground {
            // A page has a status bar and a scrolled book has none, but what is selected stays below the finger
            fun heightOfSelection() = selection.current?.takeIf { it.isNotEmpty }?.startHandleDocPos?.let { (x, y) -> document.docToWindowPoint(x, y)?.y }
            if (value) {
                val before = heightOfSelection()
                document.setForceScrollViewMode(true)
                val after = heightOfSelection()
                shift = if (before != null && after != null) after - before else 0
                if (shift != 0) document.processCommand(ReaderCommand.DCMD_SCROLL_BY, shift)
            } else {
                // Otherwise it would be the page before
                if (shift != 0) document.processCommand(ReaderCommand.DCMD_SCROLL_BY, -shift)
                shift = 0
                document.setForceScrollViewMode(false)
            }
            images.invalidate()
            draw { if (value) selection.current?.takeIf { it.isNotEmpty }?.let(::makeVisible) }
        }
    }

    // ---- Drawing

    @Volatile
    private var lastDraw = 0L

    /** Draws the current page as soon as the engine has time. Can be called from any thread. */
    fun draw(onDrawn: () -> Unit = {}) {
        if (!isReady) return
        if (isPageAhead) {
            // The engine is busy for a while, but the picture is there
            surface.show(images)
            BackgroundThread.postBackground(onDrawn)
            return
        }
        if (surface.isTurning) {
            // The page is drawn when the turn is over
            BackgroundThread.postBackground(onDrawn)
            return
        }
        if (isOpen) savePlaceSoon()
        val id = synchronized(images) { ++lastDraw }
        onEngine({
            if (id == lastDraw && layOut()) surface.unlessTurning(::drawPage)
        }, onDrawn)
    }

    /** The page is the same, only what is marked on it has changed. On the thread of the engine. */
    internal fun showSelection() {
        surface.unlessTurning(surface::showSelection)
    }

    /** The page doesn't look as it did. Can be called from any thread. */
    fun redraw() {
        images.invalidate()
        draw()
    }

    private fun drawPage() {
        // Somewhere in a book that is only being opened
        if (isPageAhead) return
        if (!isOpen && images.width == MIN_SIZE && images.height == MIN_SIZE) {
            // Nothing to show yet: the surface gets its real size soon, and it is drawn then
            return
        }
        if (images.prepare(0) == null) {
            log.error("there is no picture of the page")
            hideProgress()
            return
        }
        isLookAhead = false
        selection.followPage()
        surface.show(images)
        updateState()
    }

    private fun updateState() {
        val position = document.getPositionProps(null)
        val page = position?.pageNo?.plus(1) ?: 0
        val chapter = ReadingPlace.chapterAt(page.takeIf { it > 0 }, contents, book)
        val canGoBack = document.canGoBack()
        _state.update {
            it.copy(page = page, pageCount = position?.pageCount ?: 0, percent = position?.percent ?: 0, chapter = chapter, canGoBack = canGoBack)
        }
    }

    /** Of the page that is shown. Null as long as nobody knows its number, see [isPageAhead]. */
    val shownPosition: PositionProperties? get() = images.current?.position?.takeIf { isOpen }

    // ---- Moving in the book

    /**
     * Lets the engine do something, and draws the page after that. Can be called from any thread.
     *
     * @param isDrawn false if nothing can be seen of it
     * @param onDone only if the engine could do it
     */
    fun run(command: ReaderCommand, param: Int = 0, isDrawn: Boolean = true, onDone: () -> Unit = {}) {
        if (isPageAhead) {
            if (command in MOVES) BackgroundThread.executeGUI { if (isPageAhead) waiting += { run(command, param, isDrawn, onDone) } else run(command, param, isDrawn, onDone) }
            return
        }
        var isDone = false
        onEngine({
            isDone = document.processCommand(command, param)
            if (isDone && command in MOVES && isOpen) {
                placeOfUser = null
                isEstimatedPlace = false
                surface.stopTurning()
                if (isDrawn) images.invalidate()
            }
        }) {
            if (!isDone) return@onEngine
            if (isDrawn && surface.isSteady) draw(onDone)
            else {
                if (command in MOVES) BackgroundThread.postBackground(::updateState)
                if (command in MOVES && isOpen) savePlaceSoon()
                onDone()
            }
        }
    }

    /** Back to where a link was, or forward again. */
    fun goThroughHistory(isBack: Boolean) = run(if (isBack) ReaderCommand.DCMD_LINK_BACK else ReaderCommand.DCMD_LINK_FORWARD)

    /**
     * @param place as in [Bookmark.startPos]
     * @param percent fallback in hundredths of a percent when [place] isn't found in this version of the book.
     */
    fun goTo(place: String?, isBackPossible: Boolean = false, percent: Int? = null) {
        if (place.isNullOrEmpty() && (percent == null || percent <= 0)) return
        BackgroundThread.postBackground {
            placeOfUser = null
            val moved = !place.isNullOrEmpty() && document.goToPosition(place, isBackPossible)
            if (moved) {
                isEstimatedPlace = false
            } else if (percent != null && percent > 0) {
                moveToPercent(percent, isBackPossible)
                isEstimatedPlace = true
            }
            draw()
        }
    }

    private fun moveTo(place: String, percent: Int? = null) {
        if (document.goToPosition(place, false)) {
            isEstimatedPlace = false
        } else if (percent != null && percent > 0) {
            moveToPercent(percent, false)
            isEstimatedPlace = true
        }
        images.invalidate()
    }

    private fun moveToPercent(percent: Int, saveToHistory: Boolean) {
        val count = document.getPositionProps(null)?.pageCount ?: return
        if (count <= 1) return
        val page = ((percent.coerceIn(0, 10000).toLong() * (count - 1)) / 10000L).toInt()
        document.processCommand(if (saveToHistory) ReaderCommand.DCMD_GO_PAGE else ReaderCommand.DCMD_GO_PAGE_DONT_SAVE_HISTORY, page)
    }

    /**
     * Follows a link inside of the book.
     *
     * @param onFollowed with the place where the user was
     */
    fun followLink(link: String, onFollowed: (from: Bookmark?) -> Unit) {
        var isFollowed = false
        var from: Bookmark? = null
        onEngine({
            from = makePlace()
            placeOfUser = null
            isFollowed = document.goLink(link)
            if (isFollowed) isEstimatedPlace = false
        }) {
            if (!isFollowed) return@onEngine
            draw()
            onFollowed(from)
        }
    }

    fun showSearchResult(result: SearchResultItem) = onEngine({
        placeOfUser = null
        isEstimatedPlace = false
        document.selectSearchResult(result)
    }, ::redraw)

    /** Moves the page so that the text can be seen, a bit below the top. */
    fun goTo(selection: Selection) = run(ReaderCommand.DCMD_GO_POS, topFor(selection))

    /** Where the page has to begin for that. */
    fun topFor(selection: Selection): Int = selection.startHandleDocPos.y - images.height / 10

    private fun makeVisible(selection: Selection) {
        val page = images.position ?: return
        val visible = page.y until page.y + page.pageHeight
        if (selection.startHandleDocPos.y !in visible && selection.endHandleDocPos.y !in visible) goTo(selection)
    }

    /** Null as long as no book is open. */
    suspend fun contents(): DocumentTOCItem? = BackgroundThread.await { document.getTOC() }

    // ---- What is remembered

    private var lastSaved: Bookmark? = null

    @Volatile
    private var lastSaveRequest = 0L

    /** Where the engine is now. On its thread. */
    fun makePlace(): Bookmark? {
        BackgroundThread.ensureBackground()
        if (!isOpen) return null
        val place = document.getCurrentPageBookmark() ?: return null
        val position = document.getPositionProps(null)
        position?.let(::showToClock)
        clock.update()
        ReadingPlace.describe(place, position, contents, book, clock.total, Utils.timeStamp())
        return place
    }

    private fun showToClock(position: PositionProperties) {
        val page = PageOnScreen(position.pageNo, position.pageMode, position.pageCount, position.y, position.pageHeight)
        clock.show(page, if (clock.knows(page)) null else document.getPageText(MOST_TEXT)?.let(Words::count))
    }

    /** The same, for those who can't wait for it in another way. Can take as long as the engine is busy. */
    fun placeNow(isSaved: Boolean = false): String? {
        BackgroundThread.ensureGUI()
        if (!isOpen) return book?.lastPosition?.startPos
        var place: Bookmark? = null
        waitForEngine {
            place = makePlace()
            if (isSaved) place?.let(::savePlace)
        }
        return place?.startPos ?: book?.lastPosition?.startPos
    }

    /** Null as long as no book is open. */
    fun contentsNow(): DocumentTOCItem? {
        // The engine can be busy for a while
        if (!isOpen) return null
        var result: DocumentTOCItem? = null
        waitForEngine { result = document.getTOC() }
        return result
    }

    private fun waitForEngine(work: () -> Unit) {
        val isDone = CountDownLatch(1)
        BackgroundThread.postBackground {
            try {
                work()
            } finally {
                isDone.countDown()
            }
        }
        isDone.await()
    }

    /** A moment after the last page turn: who turns many pages needs only the last one. */
    private fun savePlaceSoon() {
        clock.turn()
        val id = synchronized(this) { ++lastSaveRequest }
        BackgroundThread.postBackground({ if (id == lastSaveRequest) makePlace()?.let(::savePlace) }, SAVE_DELAY)
    }

    /** At once, such as before the program goes to the background. */
    fun savePlace() = BackgroundThread.postBackground { makePlace()?.let(::savePlace) }

    private fun savePlace(place: Bookmark) {
        val current = book ?: return
        if (isIncognito() || isEstimatedPlace || lastSaved?.isSamePlaceAs(place) == true) return
        lastSaved = place
        current.setLastPosition(place)
        library.withLibrary { it.saveBookInfo(current) }
    }

    /** So that [book] has the time until now. */
    fun updateReadingTime() {
        if (!isOpen) return
        clock.update()
        book?.updateReadingTime(clock.total)
    }

    /** Saves everything that is known about the open book, with the place where the user is now. */
    fun save() {
        if (!isOpen || isIncognito()) return
        updateReadingTime()
        BackgroundThread.postBackground {
            val current = book ?: return@postBackground
            if (!isEstimatedPlace) makePlace()?.let {
                current.setLastPosition(it)
                lastSaved = it
            }
            current.updateAccess()
            library.withLibrary { if (!isIncognito()) it.saveBookInfo(current) }
        }
    }

    /** A copy of the book as it is read now. The book itself only gets its position from time to time, or never in incognito mode. */
    fun bookAtPage(): BookInfo? {
        val copy = BookInfo(book ?: return null)
        val position = shownPosition ?: return copy
        val isAtEnd = position.pageCount > 0 && position.pageNo + 1 >= position.pageCount
        copy.setLastPosition((copy.lastPosition ?: Bookmark().apply { type = Bookmark.TYPE_LAST_POSITION }).apply {
            percent = if (isAtEnd) 10000 else position.percent
        })
        return copy
    }

    /** Copies of those that the user has made. */
    fun bookmarks(): List<Bookmark> =
        book?.run { (0 until bookmarkCount).map(::getBookmark) }.orEmpty().filter { it.type != Bookmark.TYPE_LAST_POSITION }.map(::Bookmark)

    fun setBookmarks(bookmarks: List<Bookmark>) {
        val current = book ?: return
        val place = current.lastPosition
        current.setBookmarks(ArrayList(bookmarks.map(::Bookmark)))
        place?.let(current::addBookmark)
        bookmarksHaveChanged()
    }

    /** @return false if there is one already */
    fun addBookmark(bookmark: Bookmark): Boolean = (book?.addBookmark(bookmark) == true).also { if (it) bookmarksHaveChanged() }

    fun removeBookmark(bookmark: Bookmark) {
        if (book?.removeBookmark(bookmark) != null) bookmarksHaveChanged()
    }

    fun replaceBookmark(old: Bookmark, new: Bookmark) {
        val current = book ?: return
        current.removeBookmark(old)
        current.addBookmark(new)
        bookmarksHaveChanged()
    }

    private fun bookmarksHaveChanged() {
        val current = book ?: return
        save()
        change { document.setBookmarks(current) }
    }

    /** Marks the current page. */
    fun markPage() = BackgroundThread.postBackground {
        val place = makePlace() ?: return@postBackground
        place.type = Bookmark.TYPE_POSITION
        if (book?.addBookmark(place) == true) BackgroundThread.postGUI(::save)
    }

    /** For what the user has selected now. Null if that is nothing. */
    fun bookmarkOfSelection(): Bookmark? {
        val selected = selection.current ?: return null
        val text = selected.text?.ifEmpty { null } ?: return null
        val page = shownPosition?.pageNo?.plus(1)
        return Bookmark().apply {
            type = Bookmark.TYPE_COMMENT
            startPos = selected.startXPtr
            endPos = selected.endXPtr
            titleText = ReadingPlace.chapterOf(selected.chapter, page, contents, book)
            posText = text
            snippetText = ReadingPlace.snippet(text)
            percent = selected.percent
            readingTime = clock.total
        }
    }

    /** What the user has selected now, for others to read. Null if that is nothing. */
    suspend fun quoteOfSelection(): Quote? {
        val about = bookmarkOfSelection() ?: return null
        val page = shownPosition?.pageNo?.plus(1)
        val current = book
        val text = BackgroundThread.await { document.getSelectionText(MOST_QUOTED) } ?: return null
        val paragraphs = Quote.parse(text).ifEmpty { return null }
        return Quote(
            paragraphs,
            title = current?.title?.ifBlank { null },
            authors = current?.authors.orEmpty().filter { it.isNotBlank() }.joinToString(", ").ifEmpty { null },
            chapter = about.titleText?.ifBlank { null },
            page = page
        )
    }

    // ---- What others know about the book

    /**
     * Tells the session that a book has been edited. If it is the open one, the session has its own copy of all details
     * and would save the old ones over the new ones.
     *
     * @param before the book as it was when the editing began. Its reading time goes on counting here, so it is only
     *   taken over if the user has changed it. The edit page knows it in whole seconds.
     */
    fun onBookEdited(before: BookInfo?, after: BookInfo) {
        val current = book?.takeIf { it.id != null && it.id == after.id } ?: return
        val time = after.lastPosition?.readingTime ?: 0L
        if (abs(time - (before?.lastPosition?.readingTime ?: 0L)) >= 1000L) {
            clock.setTotal(time)
            current.updateReadingTime(time)
        }
        current.copyDetailsFrom(after)
        current.readingStatus = after.readingStatus
        current.rating = after.rating
        change { showDetails(current) }
    }

    /** Tells the session what the library says about the series of the open book now. It would save the old one again. */
    fun onSeriesChanged(stored: BookInfo) {
        val current = book?.takeIf { it.id != null && it.id == stored.id } ?: return
        current.series = stored.series
        current.seriesNumber = stored.seriesNumber
    }

    /** The status bar shows what the library says about the book, which can differ from what is in the file. */
    private fun showDetails(book: BookInfo) = document.setShownDetails(book.title.orEmpty(), BookInfo.formatAuthors(book.authors?.sorted()))

    private fun isTimeOfInterest() = !isTimeKeptWhenFinished || book?.readingStatus != BookInfo.ReadingStatus.DONE

    private fun saveSitting(sitting: ReadingSession) {
        // Without an id it comes again when it has grown
        val id = book?.id?.takeIf { it > 0 } ?: return log.warn("the book has no id yet, its reading time isn't in the history")
        library.withLibrary { it.saveReadingSession(sitting.copy(bookId = id)) }
    }

    // ---- The cache of the engine

    @Volatile
    private var caching: Any? = null

    /** Writes the layout of the book to the cache in small steps, so that it opens at once the next time. */
    private fun keepInCache() {
        val id = Any()
        caching = id
        continueCaching(id, FIRST_CACHE_STEP)
    }

    private fun continueCaching(id: Any, millis: Long): Unit = BackgroundThread.postBackground({
        if (caching !== id) return@postBackground
        val result = document.updateCache(millis)
        // Longer each time, or a large book would never be done
        if (result == CacheUpdateResult.TIMEOUT) continueCaching(id, millis * 2) else log.info("caching: $result")
    }, CACHE_DELAY)

    private fun cancelCaching() {
        if (caching == null) return
        caching = null
        BackgroundThread.executeBackground { document.cancelLongCachingOperation() }
    }

    companion object {
        private val log = SRLog.create("reader")

        /** In pixels, for each side of a page. */
        const val MIN_SIZE = 100

        /** Of one page, in characters. */
        private const val MOST_TEXT = 50_000

        /** As much as [Selection.text] has. */
        private const val MOST_QUOTED = 8192

        /** In milliseconds. */
        private const val SAVE_DELAY = 2_000L
        private const val CACHE_DELAY = 2_000L
        private const val FIRST_CACHE_STEP = 500L

        private val OF_EACH_BOOK = with(PropNames.Engine) {
            listOf(PROP_TXT_OPTION_PREFORMATTED, PROP_EMBEDDED_STYLES, PROP_EMBEDDED_FONTS, PROP_REQUESTED_DOM_VERSION, PROP_RENDER_BLOCK_RENDERING_FLAGS)
        } + with(PropNames.Document) {
            listOf(PROP_PER_DOC_TXT_OPTION_PREFORMATTED, PROP_PER_DOC_EMBEDDED_STYLES, PROP_PER_DOC_EMBEDDED_FONTS,
                PROP_PER_DOC_REQUESTED_DOM_VERSION, PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS)
        }

        private val MOVES = setOf(
            ReaderCommand.DCMD_BEGIN, ReaderCommand.DCMD_END,
            ReaderCommand.DCMD_LINEUP, ReaderCommand.DCMD_LINEDOWN,
            ReaderCommand.DCMD_PAGEUP, ReaderCommand.DCMD_PAGEDOWN,
            ReaderCommand.DCMD_LINK_FORWARD, ReaderCommand.DCMD_LINK_BACK,
            ReaderCommand.DCMD_LINK_FIRST, ReaderCommand.DCMD_LINK_NEXT, ReaderCommand.DCMD_LINK_PREV, ReaderCommand.DCMD_LINK_GO,
            ReaderCommand.DCMD_GO_POS, ReaderCommand.DCMD_GO_PAGE, ReaderCommand.DCMD_GO_SCROLL_POS,
            ReaderCommand.DCMD_MOVE_BY_CHAPTER, ReaderCommand.DCMD_SCROLL_BY,
        )
    }
}
