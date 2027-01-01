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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import java.io.File
import java.nio.file.Files
import java.time.LocalTime
import java.util.Calendar
import java.util.Locale
import javax.imageio.ImageIO
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.db.awaitFindBooksByPathName
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveReadingSession
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ProgramLog
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.desktop.sound.FakeSpeechService
import org.eu.nl.syu.yareader.desktop.sound.assumeMpv
import org.eu.nl.syu.yareader.desktop.sound.picture
import org.eu.nl.syu.yareader.desktop.sound.wav
import org.eu.nl.syu.yareader.desktop.sound.SpeechPrograms
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.image.encodePng
import org.eu.nl.syu.yareader.image.imageOf
import org.eu.nl.syu.yareader.image.pictureAllocator
import org.eu.nl.syu.yareader.playback.MediaCommand
import org.eu.nl.syu.yareader.playback.MediaControls
import org.eu.nl.syu.yareader.playback.NowPlaying
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers
import org.eu.nl.syu.yareader.ui.screens.reader.PICTURE
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Uses the library as somebody would who sits in front of the window. Nothing is shown on the screen. */
@OptIn(ExperimentalTestApi::class)
class LibraryWindowTest {
    private val home = Files.createTempDirectory("ruina-window-test").toFile()
    private val books = File(home, "Books")
    private lateinit var program: DesktopProgram
    private lateinit var window: LibraryWindow
    private var giveBackQueues = {}
    private val language = Locale.getDefault()
    private var copied = ""
    private var copiedPicture: ByteArray? = null
    private val asked = ArrayList<List<String>>()
    private val saved = File(home, "saved/backup.json.gz")
    private val chosenExtension = File(home, "chosen.yarx")

    /** What the desktop shows as its player */
    @Volatile
    private var shown: NowPlaying? = null
    private var mediaKeys: (MediaCommand) -> Unit = {}

    @Before
    fun start() {
        Locale.setDefault(Locale.US)
        val engine = TestEngine.engine
        val (main, own, finder) = Triple(TaskQueues.main, TaskQueues.engine, TaskQueues.finder)
        giveBackQueues = {
            TaskQueues.main = main
            TaskQueues.engine = own
            TaskQueues.finder = finder
        }
        program = DesktopProgram.start(ProgramFiles.find(), XdgFolders(emptyMap(), home), WindowTaskQueue())!!
        DesktopPickers.current = object : DesktopPickers {
            override suspend fun pick(what: DesktopPickers.Choice) = listOf(
                when (what) {
                    DesktopPickers.Choice.BACKUP -> saved.path
                    DesktopPickers.Choice.EXTENSION -> chosenExtension.path
                    else -> books.path
                }
            )
            override suspend fun save(name: String) = saved.path
        }
        write("files/house.fb2", "A Quiet House", "Mara Lind")
        write("files/tower/gate.fb2", "The Lower Gate", "Ivo Brandt", "The Tower", 1)
        write("files/tower/stair.fb2", "The Long Stair", "Ivo Brandt", "The Tower", 2)
        write("files/night.fb2", "A Long Night", "Mara Lind", text = (1..400).joinToString("") { "<p>Paragraph $it says that the night is long and quiet.</p>" })
        DesktopActions.current = object : DesktopActions {
            override fun browse(url: String) = true.also { asked += listOf(url) }
            override fun run(command: List<String>, onFailed: () -> Unit) {
                asked += command
            }
            override fun copy(text: String) = true.also { copied = text }
            override fun copyPicture(png: ByteArray) = true.also { copiedPicture = png }
        }
        program.mediaControls = {
            object : MediaControls {
                override fun show(item: NowPlaying?) = let { shown = item }
                override fun onCommand(listener: (MediaCommand) -> Unit) = let { mediaKeys = listener }
                override fun close() = Unit
            }
        }
        window = LibraryWindow(program, engine)
    }

    @After
    fun end() {
        // In the order of the program
        program.closeReader()
        runBlocking { program.audio.close() }
        runBlocking(Dispatchers.Main) { program.extensions.close() }
        program.scriptHosts.close()
        program.imports.close()
        runBlocking(Dispatchers.Main) { window.close() }
        runBlocking { program.sync.close() }
        program.library.close()
        program.instance.close()
        giveBackQueues()
        Locale.setDefault(language)
        home.deleteRecursively()
    }

    private fun write(path: String, title: String, author: String, series: String? = null, number: Int = 0, text: String = "<p>The text of $title.</p>", picture: ByteArray? = null) {
        val sequence = series?.let { "<sequence name=\"$it\" number=\"$number\"/>" }.orEmpty()
        val file = File(books, path)
        file.parentFile.mkdirs()
        file.writeText(
            """<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink"><description><title-info>
            <genre>sf</genre><author><first-name>${author.substringBefore(' ')}</first-name><last-name>${author.substringAfter(' ')}</last-name></author>
            <book-title>$title</book-title><lang>en</lang>$sequence</title-info></description>
            <body><section><title><p>One</p></title>$text</section></body>${picture?.let { "<binary id=\"map.png\" content-type=\"image/png\">${Base64.encode(it)}</binary>" }.orEmpty()}</FictionBook>"""
        )
    }

    /** By itself, the framework goes on with a coroutine on any thread, and two of them sometimes wait for each other for ever. */
    private fun use(width: Int = 1100, height: Int = 900, steps: DesktopComposeUiTest.() -> Unit) = runDesktopComposeUiTest(width = width, height = height, effectContext = StandardTestDispatcher()) {
        setContent { window.Content() }
        try {
            steps()
        } catch (e: Throwable) {
            // Closing the window in the middle of something fails too, and that would be reported instead
            e.printStackTrace()
            println(onAllNodes(isRoot()).printToString(100))
            throw e
        }
    }

    /** A book also says who has written it. */
    private fun named(name: String): SemanticsMatcher =
        hasText(name) or hasText("$name, ", substring = true) or hasContentDescription(name, substring = true)

    private fun DesktopComposeUiTest.await(what: SemanticsMatcher) =
        waitUntil("$what is shown", 15_000) { onAllNodes(what).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }

    private fun DesktopComposeUiTest.isShown(name: String) = onAllNodes(named(name) and hasClickAction()).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    private fun DesktopComposeUiTest.await(name: String) = await(named(name))

    private fun DesktopComposeUiTest.awaitGone(name: String) =
        waitUntil("$name is gone", 15_000) { onAllNodes(named(name)).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }

    private fun DesktopComposeUiTest.tap(name: String) {
        await(named(name) and hasClickAction())
        // Not with a pointer: the test would press on its own thread, but the way to another page is only for that of the window
        onAllNodes(named(name) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
    }

    /** Where the button is that leads back. While pages change there are two of them. */
    private fun DesktopComposeUiTest.wayBack(): Offset {
        val button = hasContentDescription("Back") and hasClickAction()
        waitUntil("one way back is shown", 5_000) { onAllNodes(button).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1 }
        waitForIdle()
        return onNode(button).fetchSemanticsNode().boundsInRoot.topLeft
    }

    private fun DesktopComposeUiTest.chooseFolder(books: Int = 4) {
        tap("Add books")
        tap("Choose your book folder")
        await("Added: $books")
        tap("Done")
        tap("Back")
        tap("Ebooks")
        await("A Quiet House")
    }

    @Test
    fun chosenFolderBecomesTheLibrary() = use {
        chooseFolder()
        await("The Tower")
        assertEquals(books.canonicalFile, program.libraryFolder)
        // Without being asked
        write("files/new.fb2", "Something New", "Mara Lind")
        await("Something New")
    }

    @Test
    fun allPagesOpen() = use {
        chooseFolder()
        tap("Filters")
        tap("Author")
        await("Ivo Brandt")
        tap("Back")
        tap("Show books")
        tap("By author (ascending)")
        tap("By title (ascending)")
        tap("The Tower")
        await("The Long Stair")
        val corners = mutableListOf(wayBack())
        tap("The Long Stair")
        await("Start reading")
        corners += wayBack()
        tap("Edit")
        await("Edit book")
        corners += wayBack()
        assertEquals("the way back is in the same corner of all pages: $corners", 1, corners.toSet().size)
        for (i in 1..3) tap("Back")
        // The sidebar stays beside all of them
        for ((page, wayBack) in listOf("Bookmarks" to "Back", "Reading stats" to "Back")) {
            tap(page)
            tap(wayBack)
        }
        tap("Settings")
        tap("Appearance")
        await("Size of the interface")
        for (i in 1..2) tap("Back")
        tap("About")
        tap("Open source licenses")
        tap("zlib")
        await("Copyright notice:")
        for (license in program.services.licenses) assertTrue(license.id, program.services.readLicense(license.assetFileName).length > 500)
        tap("Home")
        await("This week")
    }

    @Test
    fun aYearCanBeLookedBackOn() = use {
        chooseFolder()
        val year = Calendar.getInstance().get(Calendar.YEAR) - 1
        val book = runBlocking { program.library.awaitFindBooksByPathName("stream:/files/house.fb2") }.single()
        for ((month, pace) in listOf(Calendar.MARCH to 200, Calendar.MARCH to 220, Calendar.MAY to 260)) {
            val start = Calendar.getInstance().apply { clear(); set(year, month, pace / 20, 20, 0) }.timeInMillis
            runBlocking { program.library.awaitSaveReadingSession(ReadingSession(0, book.id!!, start, 40 * 60_000L, pace * 40, 40 * 60_000L)) }
        }
        tap("Reading stats")
        tap("Earlier")
        await("2 h 0 min")
        await("in $year, on 3 days")
        await("226")
        tap("Your year in books")
        for (page in listOf("2 h 0 min", "The book you spent the most time with", "You read faster", "When you read")) {
            tap("Next page")
            await(page)
        }
        tap("Back")
        await("Longest sitting")
        // The end of the year is also in the first week of the next one
        for (period in listOf("Week", "Month")) tap(period)
        await("in December $year")
    }

    @Test
    fun foldersOfTheComputerCanBeWalkedThrough() = use {
        File(home, "Books/notes.pdf.txt~").writeText("no book")
        File(home, ".hidden").mkdir()
        chooseFolder()
        tap("Add books")
        tap("Browse")
        await("Home folder")
        assertFalse(isShown(".hidden"))
        tap("Books")
        assertFalse(isShown("notes.pdf.txt~"))
        tap("files")
        await("night.fb2")
        tap("Back")
        tap("files")
        tap("night.fb2")
        awaitBook("A Long Night")
    }

    @Test
    fun backupBringsBackWhatWasChanged() = use {
        chooseFolder()
        fun night() = runBlocking { program.library.awaitFindBooksByPathName("stream:/files/night.fb2") }.single()
        fun rate(stars: Int) = runBlocking { program.library.awaitSaveBookInfo(night().also { it.rating = stars }) }
        rate(4)
        tap("Settings")
        tap("Backup & Restore")
        tap("Export reading info")
        tap("Destination")
        await(saved.path)
        tap("Export")
        await("Successfully exported!")
        tap("Done")
        assertTrue(saved.isFile)
        rate(2)
        tap("Import reading info")
        await("A Long Night")
        tap("Apply import")
        await("Import Summary")
        tap("Close")
        assertEquals(4, night().rating)

        program.settings.change(PropNames.App.SYNC_BACKUP_FREQUENCY to "3")
        runBlocking {
            assertTrue(program.autoBackup.makeIfDue())
            assertFalse(program.autoBackup.makeIfDue())
        }
        assertEquals(1, File(books, "autobackup").list()!!.size)
    }

    @Test
    fun wordsAreLookedUpWhereTheUserWantsIt() = use {
        chooseFolder()
        tap("Settings")
        tap("Controls")
        tap("Dictionary")
        tap("Try it")
        tap("Wiktionary")
        tap("Try it")
        tap("A program on this computer")
        await(hasSetTextAction())
        onNode(hasSetTextAction()).performTextInput("words --in 'my books'")
        waitUntil("it is stored", 5_000) { window.settings.value.getProperty(PropNames.App.DICTIONARY_COMMAND) == "words --in 'my books'" }
        tap("Try it")
        val address = "https://en.wiktionary.org/w/index.php?search=ruin"
        assertEquals(listOf(listOf("https://www.google.com/search?q=define%20ruin"), listOf(address), listOf("words", "--in", "my books", "ruin")), asked)
    }

    @Test
    fun theLogCanBeReadAndIsWrittenToFiles() = use {
        chooseFolder()
        program.logBook.keep(ProgramLog.Line(LocalTime.NOON, SRLog.WARN, "test", "something is odd"))
        tap("Settings")
        tap("Troubleshooting")
        tap("Program log")
        await(hasText("12:00:00.000 test: something is odd"))
    }

    private fun DesktopComposeUiTest.read(title: String): OpenBook {
        tap(title)
        waitUntil("$title can be read", 15_000) { READING.any { isShown(it) } }
        tap(READING.first { isShown(it) })
        return awaitBook(title)
    }

    private fun DesktopComposeUiTest.awaitBook(title: String): OpenBook {
        waitUntil("$title is open", 15_000) { window.reader.current?.session?.run { state.value.isOpen && state.value.pageCount > 0 && book?.title == title } == true }
        waitUntil("nothing is in front of the page", 15_000) { !window.reader.model.bookLoadingState.value.visible }
        return window.reader.current!!
    }

    private fun DesktopComposeUiTest.awaitPage(book: OpenBook, what: String, isRight: (Int) -> Boolean) =
        waitUntil("$what is shown", 10_000) { isRight(book.session.state.value.page) }

    private val page get() = SemanticsMatcher("the page") { it.config.getOrNull(SemanticsProperties.TestTag) == DesktopReader.PAGE }

    private fun DesktopComposeUiTest.press(key: Key, isCtrl: Boolean = false) {
        // The page gets the keys as soon as it is in front
        waitUntil("the page has the focus", 5_000) { onAllNodes(page and isFocused()).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        onNode(page).performKeyInput { if (isCtrl) withKeyDown(Key.CtrlLeft) { pressKey(key) } else pressKey(key) }
    }

    /** Somebody has to let go again. */
    private fun DesktopComposeUiTest.hold(at: Offset) {
        onNode(page).performMouseInput {
            moveTo(at)
            press()
        }
    }

    @Test
    fun bookIsReadAndFoundAgainWhereItWasLeft() = use {
        chooseFolder()
        program.sync.setEnabled(true)
        var book = read("A Long Night")
        val pages = book.session.state.value.pageCount
        assertTrue("$pages pages", pages > 5)
        assertEquals(1, book.session.state.value.page)
        // The window is wide enough for two
        press(Key.DirectionRight)
        awaitPage(book, "page 3") { it == 3 }
        press(Key.Spacebar)
        press(Key.PageDown)
        awaitPage(book, "page 7") { it == 7 }
        press(Key.DirectionLeft)
        awaitPage(book, "page 5") { it == 5 }
        press(Key.MoveEnd)
        awaitPage(book, "the end") { it >= pages - 1 }
        press(Key.DirectionRight)
        press(Key.MoveHome)
        awaitPage(book, "the start") { it == 1 }
        onNode(page).performMouseInput {
            moveTo(center)
            scroll(1f)
        }
        awaitPage(book, "page 3 with the wheel") { it == 3 }
        onNode(page).performMouseInput { click(Offset(width * .9f, height * .5f)) }
        awaitPage(book, "page 5 with a click at the side") { it == 5 }
        runOnIdle { book.goToPage(6) }
        runOnIdle { book.goToPage(8) }
        awaitPage(book, "page 7, as 6 was there already") { it == 7 }
        runOnIdle { book.goToPage(5) }
        awaitPage(book, "page 5 again") { it == 5 }
        val size = window.settings.value.getInt(PropNames.Engine.PROP_FONT_SIZE, 0)
        press(Key.Equals, isCtrl = true)
        waitUntil("larger letters need more pages", 10_000) { book.session.state.value.pageCount > pages }
        assertTrue(window.settings.value.getInt(PropNames.Engine.PROP_FONT_SIZE, 0) > size)
        press(Key.Zero, isCtrl = true)
        waitUntil("as before", 10_000) { book.session.state.value.pageCount == pages }
        awaitPage(book, "the same place") { it == 5 }

        press(Key.M)
        await("Exit")
        onNode(page).performKeyInput { pressKey(Key.M) }
        waitUntil("the same key closes it", 5_000) { onAllNodes(named("Exit")).fetchSemanticsNodes().isEmpty() }
        press(Key.M)
        tap("Exit")
        waitUntil("the book is closed", 5_000) { window.reader.current == null }
        waitUntil("the place is known", 10_000) { runBlocking { program.library.awaitFindBooksByPathName("stream:/files/night.fb2") }.single().lastPosition?.posText?.startsWith("5/") == true }
        // From there it gets to a phone, see TwoDevicesTest
        val place = runBlocking { program.library.awaitFindBooksByPathName("stream:/files/night.fb2") }.single().lastPosition!!.startPos!!
        waitUntil("other devices can know it", 15_000) { File(books, "files/.yareader").walk().any { it.isFile && place in it.readText() } }
        book = read("A Long Night")
        assertEquals(5, book.session.state.value.page)
        assertTrue(program.lastPage.readQuote(book.session.book!!).contains("the night is long and quiet"))
    }

    @Test
    fun bookIsReadAloud() = use {
        chooseFolder()
        val service = FakeSpeechService(File(home, "speech").toPath()) { FakeSpeechService.Behaviour.Takes(120) }
        program.speech.programs = SpeechPrograms(mapOf("SPEECHD_ADDRESS" to "unix_socket:$home/speech"))
        File(home, "words.txt").writeText("night knight\n")
        assertTrue(program.speech.importDictionary(File(home, "words.txt")))
        val book = read("A Long Night")
        runOnIdle { book.readAloud.start() }
        await("Start reading")
        assertEquals("nothing is said before that", 0, service.texts.size)
        tap("Start reading")
        waitUntil("the page follows", 30_000) { service.texts.size > 25 && book.session.state.value.percent > 0 }
        assertTrue(service.texts[2], service.texts[2].contains("says that the knight is long and quiet."))
        assertTrue("each sentence once", service.texts.zipWithNext().none { (one, next) -> one == next })
        assertTrue("SET self LANGUAGE en" in service.received)
        assertEquals("A Long Night" to true, shown?.run { title to isPlaying })

        mediaKeys(MediaCommand.Toggle)
        waitUntil("the media key pauses it", 5_000) { shown?.isPlaying == false }
        val said = service.texts.size
        val marked = runBlocking { BackgroundThread.await { book.session.document.getSelection()!!.text!! } }
        mediaKeys(MediaCommand.Next)
        tap("Skip to next")
        waitUntil("two sentences further", 5_000) {
            val now = runBlocking { BackgroundThread.await { book.session.document.getSelection()!!.text!! } }
            Regex("[0-9]+").find(now)!!.value.toInt() == Regex("[0-9]+").find(marked)!!.value.toInt() + 2
        }
        assertEquals("in silence", said, service.texts.size)
        runOnIdle { book.readAloud.useRate(2f) }
        waitUntil("the speed is saved", 5_000) { window.settings.value.getProperty(PropNames.App.TTS_SPEED) == "2.00" }
        fun number(book: OpenBook) = runBlocking { BackgroundThread.await { book.session.document.getSelection()?.text } }?.let { Regex("[0-9]+").find(it)?.value?.toInt() }
        val left = number(book)
        tap("Options")
        waitUntil("the settings are there", 10_000) { window.reader.current == null }
        await("Read Aloud")
        tap("Back")
        await("Start reading")
        waitUntil("it goes on at the same sentence", 10_000) { window.reader.current?.let(::number) == left }
        tap("Stop")
        waitUntil("nothing is shown any more", 5_000) { shown == null }
        waitUntil("the page is a page again", 5_000) { window.reader.current!!.session.images.isPageMode }
        service.close()

        program.speech.engine.close()
    }

    @Test
    fun titlesAndInitialsDoNotEndSentences() = use {
        write("files/visit.fb2", "A Visit", "Mara Lind", text = "<p>Then Mr. Hill met Dr. J. K. Stone. It was I. They left with St. <i>John</i> at noon.</p><p>All was good again.</p>")
        chooseFolder(books = 5)
        val book = read("A Visit")
        val sentences = runBlocking {
            BackgroundThread.await {
                val found = ArrayList<String>()
                var command = ReaderCommand.DCMD_SELECT_FIRST_SENTENCE
                while (book.session.document.processCommand(command, ReaderCommand.DCMD_SELECT_FLAG_DONT_CHANGE_POS) && found.size < 10) {
                    found += book.session.document.getSelection()!!.text!!.trim()
                    command = ReaderCommand.DCMD_SELECT_NEXT_SENTENCE
                }
                found
            }
        }
        assertEquals(listOf("Then Mr. Hill met Dr. J. K. Stone.", "It was I.", "They left with St. John at noon.", "All was good again."), sentences.takeLast(4))
    }

    @Test
    fun audiobookIsHeardAndGoesOnWhereItWasLeft() = use {
        assumeMpv()
        assertEquals("nobody must hear this", "null", System.getProperty("ruina.audio.output"))
        program.mayMove = { false }
        // The first is long enough to be seen before the next one follows
        for ((name, seconds) in listOf("1 The Shore" to 8, "2 The Harbour" to 40, "10 The Sea" to 40)) {
            File(books, "audio/The Voyage - Mara Lind/$name.wav").apply { parentFile.mkdirs() }.writeBytes(wav(seconds, loudness = 0))
        }
        File(books, "audio/The Voyage - Mara Lind/cover.png").writeBytes(picture(300, 300))
        chooseFolder()
        val player = program.audio.player
        fun saved() = runBlocking { program.audio.library.find(player.now.value!!.book.id!!)!!.progress }

        tap("Audiobooks")
        tap("The Voyage")
        tap("Start listening")
        await("The Shore")
        waitUntil("it is heard", 10_000) { player.position.value > 500 }
        waitUntil("the desktop knows it", 5_000) { shown?.isPlaying == true && shown?.cover != null }
        assertEquals("The Shore" to "The Voyage", shown?.run { title to album })
        waitUntil("the next chapter follows", 15_000) { player.now.value?.index == 1 && player.now.value?.isPlaying == true }

        mediaKeys(MediaCommand.Pause)
        waitUntil("the media key pauses it", 5_000) { shown?.isPlaying == false }
        tap("Forward 30 seconds")
        tap("Forward 30 seconds")
        waitUntil("the last chapter", 5_000) { player.now.value?.index == 2 }
        val place = player.position.value
        assertTrue("$place", place in 20_000..25_000)
        waitUntil("the place is saved", 5_000) { saved()?.run { chapterIndex to positionMs } == 2 to place }
        assertEquals(false, player.now.value?.isPlaying)

        // There is also "Back 10 seconds"
        onNode(hasContentDescriptionExactly("Back")).performSemanticsAction(SemanticsActions.OnClick)
        tap("Chapter order")
        await("Drag a chapter by its handle to another place.")
        tap("Back")
        tap("Edit")
        await("Edit audiobook")
        tap("Back")
        tap("Back")
        await("The Voyage")
        tap("Stop listening")
        waitUntil("nothing is shown any more", 5_000) { shown == null }
        runOnIdle { player.open(runBlocking { program.audio.library.find(1) }!!, play = false) }
        assertEquals(2 to place, player.now.value?.index to player.position.value)
    }

    @Test
    fun textIsSelectedWithTheMouse() = use {
        chooseFolder()
        val book = read("A Long Night")
        val middle = Offset(300f, 400f)
        onNode(page).performMouseInput {
            moveTo(middle)
            press()
            moveBy(Offset(-150f, -90f))
            release()
        }
        waitUntil("text is selected", 5_000) { book.session.selection.isThere }
        // From the bottom to the top, and still in the right order
        val upwards = book.session.selection.current!!.text!!
        tap("Copy")
        assertEquals(upwards, copied)
        waitUntil("nothing is selected", 5_000) { !book.session.selection.isThere }
        onNode(page).performMouseInput {
            moveTo(middle + Offset(-150f, -90f))
            press()
            moveBy(Offset(150f, 90f))
            release()
        }
        waitUntil("text is selected again", 5_000) { book.session.selection.isThere }
        press(Key.C, isCtrl = true)
        assertEquals(upwards, copied)
        onNode(page).performMouseInput { click(middle) }
        waitUntil("a click ends it", 5_000) { !book.session.selection.isThere }
        assertEquals(1, book.session.state.value.page)
        hold(middle)
        waitUntil("a word is selected", 5_000) { book.session.selection.isThere }
        onNode(page).performMouseInput { release() }
        assertTrue(copied.contains(book.session.selection.current!!.text!!))
    }

    @Test
    fun aQuoteCanBeShared() = use {
        chooseFolder()
        val book = read("A Long Night")
        onNode(page).performMouseInput {
            moveTo(Offset(150f, 310f))
            press()
            moveBy(Offset(150f, 90f))
            release()
        }
        waitUntil("text is selected", 5_000) { book.session.selection.isThere }
        tap("Share")
        await("Share a quote")
        waitUntil("nothing is selected", 5_000) { !book.session.selection.isThere }
        waitUntil("the picture is there", 5_000) { onAllNodes(hasText("Copy") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        tap("Copy")
        waitUntil("the picture is copied", 5_000) { copiedPicture != null }
        val picture = ImageIO.read(copiedPicture!!.inputStream())
        assertEquals(1080, picture.width)
        assertTrue(picture.height in 600..1600)
        val withLogo = copiedPicture!!
        // The last one: the logo
        onAllNodes(isToggleable()).onLast().performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        waitUntil("the logo is gone", 5_000) {
            tap("Copy")
            waitForIdle()
            !copiedPicture.contentEquals(withLogo)
        }
        tap("Text")
        onNode(hasText("Chapter") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        tap("Copy")
        assertTrue(copied, copied.contains("the night is long and quiet"))
        assertTrue(copied, copied.endsWith("— A Long Night, Mara Lind, One"))
        // The one of the page below it is still there
        onAllNodes(hasContentDescription("Back") and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
        awaitGone("Share a quote")
        waitUntil("the page can be turned again", 5_000) { book.isPageFree }
    }

    /** The menu once took a click for the second one of two if it came right after the mouse had moved into it. */
    @Test
    fun aQuickClickInTheMenuCounts() = use {
        chooseFolder()
        val book = read("A Long Night")
        onNode(page).performMouseInput { rightClick(Offset(200f, 200f)) }
        val pages = hasContentDescription("Go to")
        await(pages)
        // Longer than two clicks are apart, without a movement
        Thread.sleep(400)
        onNode(pages).performMouseInput { click(Offset(width * .6f, height * .5f)) }
        waitUntil("the book is at another page", 5_000) { book.session.state.value.page > 1 }
        await(pages)
        onNode(page).performMouseInput { click(Offset(width * .97f, height * .97f)) }
        waitUntil("a click beside it closes it", 5_000) { onAllNodes(pages).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
    }

    /** Also if the book was opened from its page, or while the window started. */
    @Test
    fun exitInTheMenuLeadsToTheLibrary() = use {
        chooseFolder()
        read("A Long Night")
        onNode(page).performMouseInput { rightClick(Offset(200f, 200f)) }
        await(hasText("Style"))
        for (gone in listOf("Text", "Select text", "Open book", "Recent books", "Library"))
            assertTrue(gone, onAllNodes(hasText(gone)).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty())
        tap("Exit")
        await("A Quiet House")
        waitUntil("the book is closed", 5_000) { window.reader.current == null }
        assertTrue(isShown("A Long Night"))
    }

    /** At the left and right of the page a click turns it. Everything else opens the menu, and nothing else. */
    @Test
    fun aClickTurnsThePageOrOpensTheMenu() = use {
        chooseFolder()
        val book = read("A Long Night")
        val menu = hasContentDescription("Go to")
        fun clickAt(x: Float, y: Float, button: MouseButton = MouseButton.Primary) =
            onNode(page).performMouseInput { click(Offset(width * x, height * y), button) }
        var expected = 1
        for (height in listOf(.1f, .5f, .9f)) {
            clickAt(.9f, height)
            expected += 2
            awaitPage(book, "page $expected") { it == expected }
        }
        for (height in listOf(.1f, .5f, .9f)) {
            clickAt(.1f, height)
            expected -= 2
            awaitPage(book, "page $expected") { it == expected }
        }
        fun closeMenu() {
            await(menu)
            // The left edge is the only place that the menu never covers here
            onNode(page).performMouseInput { click(Offset(width * .03f, height * .97f)) }
            waitUntil("the menu is closed", 5_000) { onAllNodes(menu).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
        }
        for (height in listOf(.1f, .5f, .9f)) {
            clickAt(.5f, height)
            closeMenu()
        }
        for (button in listOf(MouseButton.Secondary, MouseButton.Tertiary)) for (x in listOf(.1f, .9f)) {
            clickAt(x, .5f, button)
            closeMenu()
        }
        assertEquals(1, book.session.state.value.page)
        clickAt(.5f, .5f)
        await(menu)
        assertTrue(onAllNodes(hasText("Tap zones")).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty())
    }

    @Test
    fun anExtensionIsInstalledAndUsed() = use {
        chooseFolder()
        val sample = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "samples/extensions/quotes") }.first { it.isDirectory }
        ZipOutputStream(chosenExtension.outputStream()).use { zip ->
            for (file in sample.listFiles()!!) {
                zip.putNextEntry(ZipEntry(file.name))
                zip.write(file.readBytes())
            }
        }
        tap("Settings")
        tap("Extensions")
        await("No extensions installed")
        tap("Install from file")
        await("Install Quotes?")
        await(hasText("See text you select", substring = true))
        tap("Install")
        await("Quotes")
        tap("Home")
        tap("Ebooks")
        val book = read("A Long Night")
        hold(Offset(300f, 400f))
        waitUntil("a word is selected", 5_000) { book.session.selection.current?.text != null }
        onNode(page).performMouseInput { release() }
        val word = book.session.selection.current!!.text!!.trim()
        tap("Copy quote")
        waitUntil("the quote is copied", 10_000) { copied.startsWith("“") }
        assertEquals("“$word”\n— Mara Lind, A Long Night", copied)
        waitUntil("nothing is selected", 5_000) { !book.session.selection.isThere }
    }

    @Test
    fun aFileFromAnywhereIsRead() = use {
        chooseFolder()
        // One of the library, under another name
        val known = File(books, "files/night.fb2").copyTo(File(home, "download.fb2"))
        runOnIdle { window.open(listOf(known)) }
        var book = awaitBook("A Long Night")
        assertEquals("stream:/files/night.fb2", book.session.book!!.fileInfo.pathNameWA)

        // While that is open: one that is new, with a picture as wide as the page
        val colours = IntArray(300 * 200) { if (it % 300 < 150) 0xFFCC0000.toInt() else 0xFF0000CC.toInt() }
        val picture = imageOf(colours, 300, 200).encodePng()!!
        write("../new.fb2", "Another One", "Mara Lind", text = "<image l:href=\"#map.png\"/><p>Text.</p>", picture = picture)
        val new = File(home, "new.fb2")
        runOnIdle { window.open(listOf(new)) }
        book = awaitBook("Another One")
        val copy = book.session.book!!.fileInfo.pathNameWA!!
        assertTrue(copy, copy.startsWith(program.folders.books.path))
        assertEquals(1, program.folders.books.listFiles()!!.size)

        // The picture is somewhere in the upper half
        val at = runBlocking {
            BackgroundThread.await { (20 until 440 step 20).map { Offset(270f, it.toFloat()) }.firstOrNull { book.session.document.getEmbeddedImage(it.x.toInt(), it.y.toInt(), pictureAllocator) != null } }
        }
        assertNotNull("the picture is on the page", at)
        hold(at!!)
        val shown = SemanticsMatcher("the picture") { it.config.getOrNull(SemanticsProperties.TestTag) == PICTURE }
        await(shown)
        onNode(page).performMouseInput { release() }
        val open = window.reader.model.openPicture.value!!
        assertEquals(300 to 200, open.picture.width to open.picture.height)
        val fitting = open.place!!
        onNode(shown).performMouseInput {
            moveTo(center)
            scroll(-1f)
        }
        waitUntil("the wheel enlarges it", 5_000) { open.place!!.scale > fitting.scale }
        press(Key.Zero, isCtrl = true)
        waitUntil("it fits again", 5_000) { open.place == fitting }
        tap("Save Image")
        val folder = File(books, "images")
        waitUntil("the picture is saved", 10_000) { folder.walk().count { it.isFile && it.extension == "png" } == 1 }
        tap("Close Image")
        awaitGone("Save Image")
        runOnIdle { book.panels.saveAllPictures() }
        waitUntil("the picture of the file is saved", 10_000) { folder.walk().count { it.isFile && it.extension == "png" } == 2 }
        assertTrue(folder.walk().joinToString(), folder.walk().any { it.name == "map.png" && it.readBytes().contentEquals(picture) })

        // It is found again without the file, by the way back from another page
        assertTrue(new.delete())
        runBlocking(Dispatchers.Main) { book.showDetails() }
        waitUntil("the book is closed", 5_000) { window.reader.current == null }
        tap("Back")
        book = awaitBook("Another One")
        assertEquals(copy, book.session.book!!.fileInfo.pathNameWA)
        runOnIdle { window.open(listOf(File(home, "nothing.epub"))) }
        await(hasText("nothing.epub", substring = true))
    }

    @Test
    fun searchFindsAndDeletingRemovesTheFile() = use {
        chooseFolder()
        onAllNodes(hasSetTextAction()).onFirst().run {
            performTextInput("quiet")
            performImeAction()
        }
        awaitGone("The Tower")
        onAllNodes(named("A Quiet House")).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        tap("Delete")
        await("Delete “A Quiet House”?")
        onAllNodes(hasText("Delete") and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
        awaitGone("A Quiet House")
        waitUntil("the file is gone", 5_000) { !File(books, "files/house.fb2").exists() }
        assertTrue(File(books, "files/tower/gate.fb2").exists())
        assertFalse(program.imports.progress.isBusy)
    }

    private companion object {
        val READING = listOf("Start reading", "Continue from page 5")
    }
}
