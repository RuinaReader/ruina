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

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private val models = object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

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
            override suspend fun pick(what: DesktopPickers.Choice) = listOf(books.path)
        }
        write("files/house.fb2", "A Quiet House", "Mara Lind")
        write("files/tower/gate.fb2", "The Lower Gate", "Ivo Brandt", "The Tower", 1)
        write("files/tower/stair.fb2", "The Long Stair", "Ivo Brandt", "The Tower", 2)
        window = LibraryWindow(program, engine)
    }

    @After
    fun end() {
        runBlocking(Dispatchers.Main) { models.viewModelStore.clear() }
        program.imports.close()
        program.library.close()
        program.instance.close()
        giveBackQueues()
        Locale.setDefault(language)
        home.deleteRecursively()
    }

    private fun write(path: String, title: String, author: String, series: String? = null, number: Int = 0) {
        val sequence = series?.let { "<sequence name=\"$it\" number=\"$number\"/>" }.orEmpty()
        val file = File(books, path)
        file.parentFile.mkdirs()
        file.writeText(
            """<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info>
            <genre>sf</genre><author><first-name>${author.substringBefore(' ')}</first-name><last-name>${author.substringAfter(' ')}</last-name></author>
            <book-title>$title</book-title><lang>en</lang>$sequence</title-info></description>
            <body><section><title><p>One</p></title><p>The text of $title.</p></section></body></FictionBook>"""
        )
    }

    private fun use(steps: DesktopComposeUiTest.() -> Unit) = runDesktopComposeUiTest(width = 1100, height = 900) {
        setContent { CompositionLocalProvider(LocalViewModelStoreOwner provides models) { window.Content() } }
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

    private fun DesktopComposeUiTest.await(name: String) = await(named(name))

    private fun DesktopComposeUiTest.awaitGone(name: String) =
        waitUntil("$name is gone", 15_000) { onAllNodes(named(name)).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }

    private fun DesktopComposeUiTest.tap(name: String) {
        await(named(name) and hasClickAction())
        // Not with a pointer: the test would press on its own thread, but the way to another page is only for that of the window
        onAllNodes(named(name) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun DesktopComposeUiTest.chooseFolder() {
        tap("Add books")
        tap("Select sync folder")
        await("Added: 3")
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
        tap("Show the books")
        tap("By author (ascending)")
        tap("By title (ascending)")
        tap("The Tower")
        tap("The Long Stair")
        await("Start reading")
        tap("Edit")
        await("Edit book")
        for (i in 1..3) tap("Back")
        tap("More")
        for ((page, wayBack) in listOf("Bookmarks" to "Close", "Reading History" to "Back")) {
            tap(page)
            tap(wayBack)
        }
        tap("Settings")
        await("This page isn't there for Linux yet")
        tap("Audiobooks")
        tap("Home")
        await("This week")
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
        await("Are you sure want to delete these books?")
        onAllNodes(hasText("Delete") and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
        awaitGone("A Quiet House")
        waitUntil("the file is gone", 5_000) { !File(books, "files/house.fb2").exists() }
        assertTrue(File(books, "files/tower/gate.fb2").exists())
        assertFalse(program.imports.progress.isBusy)
    }
}
