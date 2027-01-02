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

import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.db.awaitBookReadingHistory
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.engine.PixelTarget
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.library.ImportPlace
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Reads a book as the reader does, without a screen. This file is a part of the tests of both `:app` and `:desktop`. */
class ReaderSessionTest {

    /** Remembers the last page that it got. */
    private class Screen(override var width: Int = 600, override var height: Int = 800) : PageSurface {
        override val isInFront = true
        override var isSteady = true
        @Volatile
        override var isTurning = false
        @Volatile
        var shown = 0

        override fun unlessTurning(work: () -> Unit) = !isTurning.also { if (!it) work() }
        override fun stopTurning() { isTurning = false }
        override fun show(images: PageImages) {
            shown++
            onShow?.invoke(images)
        }

        /** On any thread. */
        @Volatile
        var onShow: ((PageImages) -> Unit)? = null

        @Volatile
        var marked = 0
        override fun showSelection() { marked++ }
    }

    private object EnglishTexts : ReaderSession.Texts {
        override val noBookTitle = "Nothing"
        override val noBookText = "is open"
        override val errorTitle = "Error"
        override fun errorText(address: String) = address
        override val pagesLeftInChapter = "%d left"
    }

    private lateinit var place: ImportPlace
    private lateinit var address: String
    private val screen = Screen()
    private var isIncognito = false
    private val sessions = mutableListOf<ReaderSession>()
    private var allocated = 0
    private var released = 0

    /** Goes by when a test wants it. */
    @Volatile
    private var clockTime = 0L

    @Before
    fun prepare() {
        TestEngine.engine
        place = ImportPlace()
        await { place.database.awaitRemoveMultipleBookInfo(books()) }
        place.folder.write("files/story.epub", TestEngine.asset("books/test.epub"))
        address = "stream:/files/story.epub"
    }

    @After
    fun cleanUp() {
        onMain { sessions.forEach { it.close(); it.dispose() } }
        settle()
        place.close()
    }

    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { withTimeout(60_000) { block() } }

    private fun <T> onMain(block: () -> T): T = await { withContext(TaskQueues.main.asDispatcher()) { block() } }

    /** Until nobody has anything left to do, except for what is done later on purpose. */
    private fun settle() = await {
        repeat(4) {
            BackgroundThread.await { }
            withContext(TaskQueues.main.asDispatcher()) { }
            place.database.awaitCurrentBook()
        }
    }

    private fun books(): List<BookInfo> = await { place.database.awaitBookList(BooksSorting(), BookFilters()) }.toList()

    /** As the library has it. */
    private fun stored(): BookInfo = await { place.database.awaitFindBooks(BookInfo().apply { id = books().single().id }) }.single()

    private fun session(): ReaderSession = onMain {
        ReaderSession(
            library = place.database,
            storage = place.storage,
            resources = TestEngine.resources,
            backgrounds = PageBackgrounds(File(place.temporary, "backgrounds"), TestEngine.resources),
            texts = EnglishTexts,
            surface = screen,
            allocator = { width, height -> TestEngine.allocator.allocate(width, height)?.also { allocated++ } },
            release = { _: PixelTarget -> released++ },
            isIncognito = { isIncognito },
            now = { clockTime },
        ).also {
            sessions += it
            it.start(ReaderSession.MIN_SIZE, ReaderSession.MIN_SIZE, '.')
            it.setSettings(settings())
        }
    }

    private fun settings(change: SRProperties.() -> Unit = {}) = SRProperties().apply {
        setProperty(PropNames.Engine.PROP_FONT_FACE, "Literata")
        setInt("crengine.font.size", 24)
        setInt("window.landscape.pages", 1)
        setInt(PropNames.Engine.PROP_PAGE_VIEW_MODE, 1)
        setInt("crengine.highlight.bookmarks", 1)
        change()
    }

    private fun ReaderSession.open(id: Long? = null): ReaderSession = apply {
        await {
            withContext(TaskQueues.main.asDispatcher()) {
                suspendCancellableCoroutine { waiting ->
                    load(BookAddress.parse(address), id, onDone = { waiting.resume(Unit) }, onFailed = { waiting.resumeWithException(it) })
                }
            }
        }
        settle()
    }

    private fun ReaderSession.goToPage(page: Int) {
        onMain { run(ReaderCommand.DCMD_GO_PAGE, page - 1) }
        settle()
        assertEquals(page, state.value.page)
    }

    private fun ReaderSession.goToPageWithMostText(): Int = await {
        BackgroundThread.await {
            (1..30).maxBy { page ->
                document.processCommand(ReaderCommand.DCMD_GO_PAGE_DONT_SAVE_HISTORY, page - 1)
                document.getPositionProps(null, true)!!.charCount
            }
        }
    }.also { goToPage(it) }

    @Test
    fun chaptersKeepTheirPagesWhenABookIsOpenedAgain() {
        fun ReaderSession.pages(): List<Int> = await {
            fun all(item: DocumentTOCItem): List<Int> = item.children.orEmpty().flatMap { listOf(it.page) + all(it) }
            contents()?.let(::all).orEmpty()
        }

        val first = session().open()
        val pages = first.pages()
        assertTrue("$pages", pages.distinct().size > 3)
        await { delay(1500) }
        first.end()
        repeat(2) {
            val again = session().open()
            assertEquals(pages, again.pages())
            again.end()
        }
    }

    @Test
    fun wordsOfPagesThatWereReadAreInTheHistory() {
        val session = session().open()
        onMain { session.clock.start() }
        val first = session.goToPageWithMostText()
        fun look() {
            onMain { session.savePlace() }
            settle()
        }
        look()
        val words = await { BackgroundThread.await { Words.count(session.document.getPageText(50_000).orEmpty()) } }
        assertTrue("$words words", words > 20)
        // The first one may have been begun before, so it is the second that tells how fast the user reads
        session.goToPage(first - 1)
        look()
        clockTime += 60_000
        session.goToPage(first)
        look()
        clockTime += 40_000
        session.goToPage(first + 1)
        look()
        // Drawn again, such as for the time in the status bar
        onMain { session.redraw() }
        look()
        session.end()
        val sitting = await { place.database.awaitBookReadingHistory(books().single().id!!) }.single()
        assertEquals(listOf(100_000L, words.toLong(), 40_000L), listOf(sitting.duration, sitting.words.toLong(), sitting.wordsTime))
        assertEquals(100_000L, stored().lastPosition?.readingTime)
    }

    /** So long that its first page comes before the rest. Another one each time, or the engine would have it in its cache. */
    private fun writeLongBook(chapters: Int = 120, style: String = "") {
        val id = System.nanoTime()
        val file = ByteArrayOutputStream()
        ZipOutputStream(file).use { zip ->
            fun add(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
            add("mimetype", "application/epub+zip")
            add("META-INF/container.xml", """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            add("book.opf", """<package version="3.0" xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>A long book $id</dc:title><dc:language>en</dc:language></metadata><manifest>""" +
                (1..chapters).joinToString("") { """<item id="c$it" href="c$it.xhtml" media-type="application/xhtml+xml"/>""" } + "</manifest><spine>" +
                (1..chapters).joinToString("") { """<itemref idref="c$it"/>""" } + "</spine></package>")
            for (chapter in 1..chapters) add("c$chapter.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><style>$style</style></head><body><h1>Chapter $chapter</h1>""" +
                (1..20).joinToString("") { "<p>" + "Paragraph $it of chapter $chapter goes on and on, as they do in long books. ".repeat(6) + "</p>" } + "</body></html>")
        }
        place.folder.write("files/long.epub", file.toByteArray())
        address = "stream:/files/long.epub"
    }

    /** What could be seen of the book: the page before all of it was loaded, if there was one, and then the page at the end. */
    private fun ReaderSession.openWatched(id: Long? = null, position: String? = null, onFirstPage: ReaderSession.() -> Unit = {}): List<String?> {
        val seen = mutableListOf<String?>()
        await {
            withContext(TaskQueues.main.asDispatcher()) {
                suspendCancellableCoroutine { waiting ->
                    load(BookAddress.parse(address), id, position = position, onFirstPage = {
                        assertTrue(isPageAhead)
                        assertFalse(isOpen)
                        assertNull(state.value.progress)
                        assertNull(shownPosition)
                        seen += images.current?.let { "${it.position.pageHeight} ${it.position.y}" }
                        onFirstPage()
                    }, onDone = { waiting.resume(Unit) }, onFailed = { waiting.resumeWithException(it) })
                }
            }
        }
        settle()
        assertTrue(isOpen)
        assertFalse(isPageAhead)
        return seen
    }

    @Test
    fun theFirstPageOfALongBookComesBeforeTheRest() {
        writeLongBook()
        val first = session()
        assertEquals(1, first.openWatched().size)
        assertEquals(1, first.state.value.page)
        val pages = first.state.value.pageCount
        assertTrue("$pages", pages > 100)
        val chapters = await { first.contents() }!!.children.orEmpty().size
        first.goToPage(pages / 2)
        val place = onMain { first.placeNow() }
        first.end()

        // The engine may have it in its cache now. Another file with the same text is new for it
        val kept = stored()
        assertEquals("${pages / 2}/$pages", kept.lastPosition!!.posText)
        val second = session()
        second.openWatched(kept.id)
        assertEquals(pages / 2, second.state.value.page)
        assertEquals(place, onMain { second.placeNow() })
        assertEquals(chapters, await { second.contents() }!!.children.orEmpty().size)
    }

    @Test
    fun aPageThatIsTurnedWhileALongBookIsLoadedIsTurnedAfterThat() {
        writeLongBook()
        val session = session()
        val seen = session.openWatched {
            run(ReaderCommand.DCMD_PAGEDOWN, 1)
            run(ReaderCommand.DCMD_PAGEDOWN, 1)
            // The page that is there doesn't need the engine
            val before = screen.shown
            draw()
            assertEquals(before + 1, screen.shown)
        }
        assertEquals(1, seen.size)
        assertEquals(3, session.state.value.page)
    }

    @Test
    fun aLongBookCanBeLeftBeforeItIsLoaded() {
        writeLongBook()
        val session = session()
        val hasPage = CompletableDeferred<Unit>()
        var isDone = false
        onMain { session.load(BookAddress.parse(address), onFirstPage = { hasPage.complete(Unit) }, onDone = { isDone = true }, onFailed = { hasPage.completeExceptionally(it) }) }
        await { hasPage.await() }
        onMain { session.close() }
        settle()
        assertFalse(isDone)
        assertFalse(session.isOpen)
        assertFalse(session.isPageAhead)
        assertNull("The engine still has the book", await { session.contents() }?.children?.ifEmpty { null })
        address = "stream:/files/story.epub"
        session.open()
        assertEquals(1, session.state.value.page)
    }

    @Test
    fun aBookCanBeginAtABookmark() {
        writeLongBook()
        val first = session().open()
        first.goToPage(50)
        val place = onMain { first.placeNow() }
        first.goToPage(2)
        first.end()
        val second = session()
        second.openWatched(books().first { it.fileInfo.pathNameWA == address }.id, position = place)
        assertEquals(50, second.state.value.page)
    }

    /** What was on the screen since then, one after the other. */
    private fun watch(): List<String> = java.util.Collections.synchronizedList(ArrayList<String>()).also { seen ->
        screen.onShow = { images -> images.current?.let { seen += TestEngine.pixels(it.pixels).contentHashCode().toString() } }
    }

    /** Without the status bar: the number of the page in it is only known when everything is laid out. */
    private fun sized(size: Int, change: SRProperties.() -> Unit = {}) = settings {
        setInt("crengine.font.size", size)
        setInt("window.status.line", 0)
        change()
    }

    /** In a long book, at a page in the middle of a chapter in the middle of the book. */
    private fun sessionInLongBook(): ReaderSession = session().apply {
        onMain { setSettings(sized(24)) }
        writeLongBook()
        open()
        goToPage(state.value.pageCount / 2 + 1)
    }

    @Test
    fun aLongBookShowsItsPageInANewLookBeforeTheRest() {
        val session = sessionInLongBook()
        val (page, pages) = session.state.value.run { page to pageCount }
        val place = onMain { session.placeNow() }
        val looks = listOf(sized(30), sized(30) { setInt("crengine.interline.space", 130) }, sized(20), sized(24))
        for (look in looks) {
            val seen = watch()
            onMain { session.setSettings(look) }
            settle()
            assertTrue("$seen", seen.size >= 2)
            assertEquals("the page that came first is the one that stays", 1, seen.distinct().size)
            assertNull(session.state.value.progress)
        }
        assertEquals(page to pages, session.state.value.run { this.page to pageCount })
        assertEquals(place, onMain { session.placeNow() })
    }

    /** As with a slider. What is laid out for a look that nobody wants any more is in vain. */
    @Test
    fun manyLooksInARowEndWithTheLastOne() {
        val session = sessionInLongBook()
        val place = onMain { session.placeNow() }
        onMain { session.setSettings(sized(33)) }
        settle()
        val expected = session.state.value.run { page to pageCount }
        val picture = TestEngine.pixels(session.images.current!!.pixels)
        for (pause in listOf(0L, 5, 40)) {
            for (size in listOf(24, 25, 26, 27, 28, 29, 30, 31, 32, 33)) {
                onMain { session.setSettings(sized(size)) }
                await { delay(pause) }
            }
            settle()
            assertEquals(expected, session.state.value.run { page to pageCount })
            assertTrue(picture.contentEquals(TestEngine.pixels(session.images.current!!.pixels)))
        }
        onMain { session.setSettings(sized(24)) }
        settle()
        assertEquals(place, onMain { session.placeNow() })
    }

    @Test
    fun aPageCanBeTurnedRightAfterANewLook() {
        val session = sessionInLongBook()
        onMain { session.setSettings(sized(30)) }
        settle()
        val page = session.state.value.page
        onMain { session.setSettings(sized(24)) }
        settle()
        onMain {
            session.setSettings(sized(30))
            session.run(ReaderCommand.DCMD_PAGEDOWN, 1)
        }
        settle()
        assertEquals(page + 1, session.state.value.page)
        // Closed while it is laid out
        onMain {
            session.setSettings(sized(20))
            session.close()
        }
        settle()
        assertFalse(session.isOpen)
    }

    /** The engine has it in its cache as it was before. */
    @Test
    fun aKnownLongBookInANewLookIsShownAtItsPlaceBeforeTheRest() {
        val first = sessionInLongBook()
        val page = first.state.value.page
        val place = onMain { first.placeNow() }
        await { delay(1500) }
        first.end()
        val second = session()
        onMain { second.setSettings(sized(32)) }
        val seen = watch()
        assertEquals(1, second.openWatched().size)
        assertEquals("$seen", 1, seen.distinct().size)
        assertTrue(second.state.value.page > page)
        onMain { second.setSettings(sized(24)) }
        settle()
        assertEquals(page, second.state.value.page)
        assertEquals(place, onMain { second.placeNow() })
    }

    private fun ReaderSession.end() {
        onMain { close() }
        settle()
    }

    /** A function of its own, because Android keeps whatever a running function has had in its variables. */
    private fun forget(use: (ReaderSession) -> Unit): WeakReference<ReaderSession> {
        val session = session()
        use(session)
        onMain { session.close(); session.dispose() }
        sessions -= session
        return WeakReference(session)
    }

    /** Of its own as well: who asks in a loop holds the first one that is still there. */
    private fun areForgotten(references: List<WeakReference<*>>) = references.all { it.get() == null }

    /** What still holds a session after its book is closed, also holds the window it was in, for as long as the app runs. */
    @Test
    fun aClosedSessionIsForgotten() {
        val read = List(3) { forget { it.open() } }
        writeLongBook()
        val leftEarly = forget { session ->
            val hasPage = CompletableDeferred<Unit>()
            onMain { session.load(BookAddress.parse(address), onFirstPage = { hasPage.complete(Unit) }, onFailed = { hasPage.completeExceptionally(it) }) }
            await { hasPage.await() }
        }
        for (i in 1..40) {
            // Each thread still knows what it has done last
            settle()
            Runtime.getRuntime().gc()
            if (areForgotten(read + leftEarly)) break
            await { delay(50) }
        }
        assertEquals("read", List(3) { false }, read.map { it.get() != null })
        assertNull("left early", leftEarly.get())
        assertEquals("pictures", allocated, released)
    }

    private suspend fun waitUntil(what: String, condition: suspend () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "never: $what" }
            delay(100)
        }
    }

    @Test
    fun aBookGoesOnWhereItWasLeft() {
        val first = session().open()
        assertEquals(1, first.state.value.page)
        assertTrue(first.state.value.isOpen)
        assertNull(first.state.value.progress)
        assertTrue(screen.shown > 0)
        assertEquals(screen.width to screen.height, first.images.width to first.images.height)
        first.goToPage(7)
        val pages = first.state.value.pageCount
        first.end()
        assertFalse(first.state.value.isOpen)
        val kept = stored()
        assertEquals("7/$pages", kept.lastPosition!!.posText)
        assertEquals(address, kept.fileInfo.pathNameWA)

        val second = session().open(kept.id)
        assertEquals(7, second.state.value.page)
        assertEquals(kept.id, second.book!!.id)
    }

    @Test
    fun thePlaceIsSavedSoonAfterATurn() {
        val session = session().open()
        // As someone who turns many pages at once
        onMain { repeat(5) { session.run(ReaderCommand.DCMD_PAGEDOWN, 1) } }
        settle()
        assertEquals(6, session.state.value.page)
        await { waitUntil("the sixth page is saved") { stored().lastPosition?.posText?.startsWith("6/") == true } }
    }

    @Test
    fun theLastPageIsTheEndOfTheBook() {
        val session = session().open()
        onMain { session.run(ReaderCommand.DCMD_END) }
        settle()
        assertEquals(session.state.value.pageCount, session.state.value.page)
        assertEquals(10000, onMain { session.bookAtPage() }!!.lastPosition!!.percent)
        session.end()
        assertEquals(10000, stored().lastPosition!!.percent)
    }

    @Test
    fun nothingIsRememberedInIncognitoMode() {
        val before = session().open()
        before.goToPage(3)
        before.end()
        isIncognito = true
        val session = session().open(books().single().id)
        assertEquals(3, session.state.value.page)
        session.goToPage(9)
        session.end()
        assertEquals("3", stored().lastPosition!!.posText!!.substringBefore('/'))
    }

    @Test
    fun anotherSizeKeepsThePlace() {
        val session = session().open()
        session.goToPage(9)
        val text = onMain { session.placeNow() }
        for ((width, height) in listOf(1000 to 500, 400 to 700, 600 to 800)) {
            var isDrawn = false
            onMain { session.resize(width, height) { isDrawn = true } }
            settle()
            assertTrue(isDrawn)
            assertEquals(width to height, session.images.current!!.pixels.run { this.width to this.height })
        }
        assertEquals(9, session.state.value.page)
        assertEquals(text, onMain { session.placeNow() })
    }

    @Test
    fun manySizesInARowDoNotMoveThePlace() {
        val session = session().open()
        session.goToPage(9)
        val place = onMain { session.placeNow() }
        // As when the edge of a window is dragged: each size begins its pages somewhere else
        for (step in 1..12) {
            onMain { session.resize(600 - step * 17, 800 - step * 23) }
            settle()
        }
        onMain { session.resize(600, 800) }
        settle()
        assertEquals(place, onMain { session.placeNow() })
        session.goToPage(4)
        onMain { session.resize(500, 700) }
        settle()
        onMain { session.resize(600, 800) }
        settle()
        assertEquals("The place of before the last command came back", 4, session.state.value.page)
    }

    @Test
    fun anotherSizeOfTheFontKeepsThePlace() {
        val session = session().open()
        session.goToPage(9)
        val pages = session.state.value.pageCount
        onMain { session.setSettings(settings { setInt("crengine.font.size", 48) }) }
        settle()
        assertTrue(session.state.value.pageCount > pages)
        assertTrue(session.state.value.page > 9)
        onMain { session.setSettings(settings()) }
        settle()
        assertEquals(9 to pages, session.state.value.run { page to pageCount })
    }

    @Test
    fun aChangedBookmarkReplacesTheOldOne() {
        val session = session().open()
        session.goToPage(4)
        onMain { session.markPage() }
        settle()
        val old = onMain { session.bookmarks() }.single()
        val new = Bookmark(old).apply {
            type = Bookmark.TYPE_COMMENT
            setCommentText("A thought")
        }
        onMain { session.replaceBookmark(old, new) }
        settle()
        assertEquals(listOf(Bookmark.TYPE_COMMENT to "A thought"), onMain { session.bookmarks() }.map { it.type to it.commentText })
        val kept = stored().run { (0 until bookmarkCount).map(::getBookmark) }.filter { it.type != Bookmark.TYPE_LAST_POSITION }
        assertEquals(listOf("A thought"), kept.map { it.commentText })
    }

    @Test
    fun bookmarks() {
        val session = session().open()
        session.goToPage(4)
        onMain { session.markPage() }
        settle()
        val mark = onMain { session.bookmarks() }.single()
        assertEquals(Bookmark.TYPE_POSITION, mark.type)
        assertEquals(listOf("4"), stored().run { (0 until bookmarkCount).map(::getBookmark) }.filter { it.type == Bookmark.TYPE_POSITION }.map { it.posText!!.substringBefore('/') })
        session.goToPage(1)
        onMain { session.goTo(mark.startPos, isBackPossible = true) }
        settle()
        assertEquals(4, session.state.value.page)
        assertTrue(session.state.value.canGoBack)
        onMain { session.goThroughHistory(isBack = true) }
        settle()
        assertEquals(1, session.state.value.page)
        onMain { session.removeBookmark(mark) }
        session.end()
        assertEquals(0, stored().run { (0 until bookmarkCount).map(::getBookmark) }.count { it.type == Bookmark.TYPE_POSITION })
    }

    @Test
    fun selectedText() {
        val session = session().open()
        session.goToPageWithMostText()
        val events = mutableListOf<String>()
        onMain {
            session.selection.listener = object : TextSelection.Listener {
                override fun onChanged(selection: Selection?, hasNewText: Boolean, isFinal: Boolean) { events += "changed $isFinal" }
                override fun onCleared() { events += "cleared" }
            }
            session.selection.selectWord(300, 400)
        }
        settle()
        assertEquals(listOf("changed true"), events)
        val word = session.selection.current!!.text!!
        assertTrue(word, word.isNotBlank() && word.trim().split(Regex("\\s+")).size <= 2)
        onMain {
            session.selection.drag(100, 200, 500, 600, isWholeWords = true, isFinal = true)
        }
        settle()
        val text = session.selection.current!!.text!!
        assertTrue(text, ' ' in text.trim())
        val bookmark = onMain { session.bookmarkOfSelection() }!!
        assertEquals(text, bookmark.posText)
        assertTrue(onMain { session.addBookmark(bookmark) })
        onMain { session.selection.clear() }
        settle()
        assertNull(session.selection.current)
        assertEquals("cleared", events.last())
        session.end()
        assertEquals(text, stored().run { (0 until bookmarkCount).map(::getBookmark) }.single { it.type == Bookmark.TYPE_COMMENT }.posText)
    }

    @Test
    fun oneEndOfTheSelectionStays() {
        val session = session().open()
        session.goToPageWithMostText()
        onMain { session.selection.selectWord(300, 400, isFinal = false) }
        settle()
        val word = session.selection.current!!
        val drawn = screen.shown
        // Over the word and back to it, as a finger does
        for (y in listOf(200, 600, 210, 590, 400)) {
            onMain { session.selection.extendTo(300, y, isWholeWords = true, isFinal = false) }
            settle()
            assertTrue(session.selection.current!!.text!!.contains(word.text!!.trim()))
        }
        assertEquals(word.text, session.selection.current!!.text)
        // The end is held, and goes over the beginning
        onMain {
            session.selection.hold(isStart = false)
            session.selection.extendTo(300, 200, isWholeWords = false, isFinal = false)
        }
        settle()
        assertEquals(word.startXPtr, session.selection.current!!.endXPtr)
        onMain { session.selection.extendTo(500, 600, isWholeWords = false, isFinal = true) }
        settle()
        assertEquals(word.startXPtr, session.selection.current!!.startXPtr)
        assertEquals("the page itself is not drawn for it", drawn, screen.shown)
        assertTrue(screen.marked > 5)
        val marked = session.selection.marked!!
        assertTrue("${marked.lines.size / 4} lines", marked.lines.size / 4 > 3)
        marked.forEachLine { left, top, right, bottom -> assertTrue(left < right && top < bottom && top >= 0 && right <= 600 && bottom <= 800) }
        val quote = await { withContext(TaskQueues.main.asDispatcher()) { session.quoteOfSelection() } }!!
        val (selected, quoted) = listOf(session.selection.current!!.text!!, quote.text).map { text -> text.filterNot { it.isWhitespace() } }
        assertTrue("$selected in $quoted", selected in quoted && quoted.length < selected.length + 40)
        session.end()
    }

    @Test
    fun aQuoteKnowsWhereParagraphsBegin() {
        writeLongBook(chapters = 2, style = "p { text-indent: 1.5em; margin: 0 }")
        val session = session().open()
        session.goToPageWithMostText()
        val seen = mutableSetOf<Boolean>()
        for (y in 60..400 step 20) {
            onMain { session.selection.drag(60, y, 400, y + 300, isWholeWords = true, isFinal = false) }
            settle()
            val quote = await { withContext(TaskQueues.main.asDispatcher()) { session.quoteOfSelection() } } ?: continue
            if (quote.paragraphs.size < 2) continue
            val first = quote.paragraphs[0].text
            val isWhole = first.startsWith("Paragraph") && first.split("Paragraph ").size == 7
            assertEquals(first, isWhole, quote.isIndented(0))
            assertTrue(quote.isIndented(1))
            seen += isWhole
        }
        assertEquals("from the beginning and from the middle", setOf(true, false), seen)
        session.end()
    }

    @Test
    fun aSpaceDoesNotSelectTheWordBehindIt() {
        val session = session().open()
        session.goToPageWithMostText()
        fun words(select: TextSelection.() -> Unit): Pair<String, IntArray> {
            onMain { session.selection.select() }
            settle()
            return session.selection.current!!.text!! to session.selection.marked!!.lines
        }
        val y = 400
        val (word, place) = words { selectWord(200, y) }
        // From the word to the right, until there is more than it
        val x = (place[2] - 1..place[2] + 60).first { x -> words { drag(place[0] + 1, y, x, y, isWholeWords = true, isFinal = false) }.first != word }
        val (next, nextPlace) = words { selectWord(x + 2, y) }
        assertNotEquals(word, next)
        assertTrue("$next is at ${nextPlace[0]}, and was selected at $x", x >= nextPlace[0])
        // And from there to the left
        val back = (nextPlace[0] + 1 downTo nextPlace[0] - 60).first { left -> words { drag(nextPlace[2] - 1, y, left, y, isWholeWords = true, isFinal = false) }.first != next }
        assertTrue("$word ends at ${place[2]}, and was selected at $back", back <= place[2])
        // A space alone is the word next to it
        val gap = (place[2] + nextPlace[0]) / 2
        assertTrue(words { selectWord(gap, y) }.first in listOf(word, next))
        session.end()
    }

    @Test
    fun aWordAtTheEdgeDoesNotMoveThePage() {
        val session = session().open()
        val page = session.goToPageWithMostText()
        onMain { session.selection.selectWord(300, 760) }
        settle()
        assertTrue(session.selection.isThere)
        // The handles hang from the last line, also where nothing is left of the page below it
        val word = session.selection.current!!
        for (handle in listOf(word.startHandleWndPos, word.endHandleWndPos))
            assertTrue("handle at ${handle.x}, ${handle.y}", handle.y in 1..session.images.height && handle.x in 0..session.images.width)
        assertTrue(session.images.isPageMode)
        assertEquals(page, session.state.value.page)
        session.end()
    }

    @Test
    fun aSelectionDrawnToTheEdgeScrollsTheBook() {
        val session = session().open()
        val page = session.goToPageWithMostText()
        assertTrue(session.images.isPageMode)
        onMain {
            session.selection.begin()
        }
        settle()
        assertTrue(session.selection.isBeginning)
        onMain {
            session.selection.drag(100, 300, 500, 400, isWholeWords = true, isFinal = false)
        }
        settle()
        assertTrue(session.images.isPageMode)
        val height = session.selection.current!!.startHandleWndPos.y
        onMain {
            session.selection.drag(100, 300, 500, 760, isWholeWords = true, isFinal = false)
        }
        settle()
        settle()
        assertTrue(session.selection.isThere)
        assertFalse(session.images.isPageMode)
        // What is selected stays below the finger
        assertEquals(height, session.selection.current!!.startHandleWndPos.y)
        onMain { session.selection.clear() }
        settle()
        settle()
        assertTrue(session.images.isPageMode)
        assertEquals(page, session.state.value.page)
    }

    @Test
    fun search() {
        val session = session().open()
        val word = await { BackgroundThread.await { session.document.run { processCommand(ReaderCommand.DCMD_GO_PAGE_DONT_SAVE_HISTORY, 9); getPageText(200) } } }!!
            .split(Regex("\\W+")).maxBy { it.length }
        val found = await { BackgroundThread.await { session.document.findTextAll(word, false, 1000) } }!!
        session.goToPage(1)
        onMain { session.showSearchResult(found.last()) }
        settle()
        assertTrue(await { BackgroundThread.await { session.document.getPageText(100_000) } }!!.contains(word, ignoreCase = true))
    }

    @Test
    fun theStyleOfOneBook() {
        val session = session().open()
        assertTrue(onMain { session.settingsOfBook() }.getBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, false))
        onMain { session.toggleStylesOfBook() }
        settle()
        assertFalse(onMain { session.settingsOfBook() }.getBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, true))
        session.end()
        assertTrue(stored().isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG))
        val again = session().open(books().single().id)
        assertFalse(onMain { again.settingsOfBook() }.getBool(PropNames.Document.PROP_PER_DOC_EMBEDDED_STYLES, true))
    }

    @Test
    fun editsWhileTheBookIsOpenAreKept() {
        val session = session().open()
        val before = stored()
        val after = BookInfo(before).apply { title = "Another title" }
        onMain { session.onBookEdited(before, after) }
        onMain { session.onSeriesChanged(BookInfo(after).apply { series = "Series"; seriesNumber = 3 }) }
        session.end()
        assertEquals(listOf("Another title", "Series", "3"), stored().run { listOf(title, series, seriesNumber.toString()) })
    }

    @Test
    fun aFileThatIsNoBook() {
        place.folder.write("files/none.epub", ByteArray(500) { it.toByte() })
        val session = session()
        address = "stream:/files/none.epub"
        assertTrue(runCatching { session.open() }.isFailure)
        assertFalse(session.state.value.isOpen)
        assertNull(session.state.value.progress)
        assertNull(session.book)
        address = "stream:/files/story.epub"
        session.open()
        assertTrue(session.state.value.isOpen)
    }

    @Test
    fun nothingIsDrawnWhileAPageIsTurned() {
        val session = session().open()
        val page = session.images.current
        screen.isTurning = true
        val shown = screen.shown
        onMain { session.redraw() }
        settle()
        assertEquals(shown, screen.shown)
        assertFalse(page!!.isReleased)
        screen.isTurning = false
        onMain { session.draw() }
        settle()
        assertNotEquals(shown, screen.shown)
    }

    @Test
    fun allMemoryIsGivenBack() {
        val session = session().open()
        for (page in 2..8) session.goToPage(page)
        session.end()
        onMain { session.dispose() }
        settle()
        assertEquals(allocated, released)
        sessions.clear()
    }

    @Test
    fun unknownPlaceFallsBackToPercentWithoutOverwritingSavedPlace() {
        val first = session().open()
        val pageCount = first.state.value.pageCount
        assertTrue("need a multi-page book, got $pageCount", pageCount >= 6)
        first.goToPage(3)
        first.end()
        val exactStartPos = stored().lastPosition!!.startPos!!

        // 1. A known place opens exactly there even if percent says something else
        val withKnown = BookInfo(stored()).apply {
            setLastPosition(Bookmark().apply {
                type = Bookmark.TYPE_LAST_POSITION
                startPos = exactStartPos
                percent = 9000
                timeStamp = 2_000_000L
            })
        }
        await { place.database.awaitSaveBookInfo(withKnown) }
        val second = session().open()
        assertEquals(3, second.state.value.page)
        second.end()

        // 2. An unknown place with percent 5000 opens near the middle and isn't saved until the user moves
        val missingPos = "/nonexistent/section/p[999]/text().0"
        val withUnknown = BookInfo(stored()).apply {
            setLastPosition(Bookmark().apply {
                type = Bookmark.TYPE_LAST_POSITION
                startPos = missingPos
                percent = 5000
                timeStamp = 3_000_000L
            })
        }
        await { place.database.awaitSaveBookInfo(withUnknown) }
        val third = session().open()
        val midPage = third.state.value.page
        assertTrue("expected page near middle of $pageCount, got $midPage", midPage in 2 until pageCount)
        assertTrue("expected percent near 5000, got ${third.state.value.percent}", kotlin.math.abs(third.state.value.percent - 5000) <= 1500)
        onMain { third.savePlace() }
        third.end()
        assertEquals("estimated page must not overwrite stored startPos", missingPos, stored().lastPosition?.startPos)
        assertEquals("estimated page must not overwrite stored percent", 5000, stored().lastPosition?.percent)

        // 3. Once the user actually turns a page, saving resumes normally
        val fourth = session().open()
        val movedTo = (fourth.state.value.page + 1).coerceAtMost(pageCount)
        fourth.goToPage(movedTo)
        fourth.end()
        assertNotEquals(missingPos, stored().lastPosition?.startPos)
    }
}
