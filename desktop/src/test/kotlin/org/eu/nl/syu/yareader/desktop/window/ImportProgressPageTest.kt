/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.util.Locale
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.core.Cancellable
import org.eu.nl.syu.yareader.core.TaskQueue
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.image.encodePng
import org.eu.nl.syu.yareader.library.ImportKind
import org.eu.nl.syu.yareader.library.ImportPlace
import org.eu.nl.syu.yareader.library.ImportProgress
import org.eu.nl.syu.yareader.library.ItemStatus
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.ui.screens.importexport.ImportProgressScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The page of an import that is over before the page was drawn for the first time. */
@OptIn(ExperimentalTestApi::class)
class ImportProgressPageTest {
    private val place = ImportPlace()
    private val progress = ImportProgress()
    private val language = Locale.getDefault()
    private var giveBackQueue = {}
    private var closed = 0

    /** Everything happens on the thread of the test. */
    private val atOnce = object : TaskQueue {
        override fun post(task: () -> Unit) = task()
        override fun postFirst(task: () -> Unit) = task()
        override fun postDelayed(delayMillis: Long, task: () -> Unit) = Cancellable {}
        override val isCurrent = true
    }

    private val looking = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    @Before
    fun start() {
        TestEngine.engine
        Locale.setDefault(Locale.US)
        val main = TaskQueues.main
        giveBackQueue = { TaskQueues.main = main }
        TaskQueues.main = atOnce
    }

    @After
    fun end() {
        giveBackQueue()
        Locale.setDefault(language)
        place.close()
    }

    private fun page(status: ItemStatus = ItemStatus.Ok, moves: Boolean = true, test: DesktopComposeUiTest.() -> Unit) = runDesktopComposeUiTest(420, 760) {
        val services = place.services(JsonFileStore.open(File(place.temporary.parentFile, "suggestions.json")))
        AppServices.current = object : AppServices by services {
            override val areAnimationsOn = moves
        }
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides looking, LocalAppIcon provides AppIcon.MIDNIGHT) {
                ImportProgressScreen(progress, onStart = { import(status) }, onBack = {}, onClose = { closed++ })
            }
        }
        test()
    }

    private fun import(status: ItemStatus) {
        progress.begin(ImportKind.LibraryFolder)
        progress.onFound(BOOKS)
        for (i in 1..BOOKS) {
            progress.onStarted("files/Volume $i.epub")
            progress.onFinished("files/Volume $i.epub", status)
        }
        progress.end()
    }

    private fun DesktopComposeUiTest.shows(text: String) = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun DesktopComposeUiTest.passFrames(millis: Int, eachFrame: () -> Unit = {}) = repeat(millis / 16) {
        mainClock.advanceTimeByFrame()
        eachFrame()
    }

    @Test
    fun `what was added can be followed, and then the result comes`() = page {
        val counts = LinkedHashSet<Int>()
        passFrames(700) { (0..BOOKS).firstOrNull { shows("$it of $BOOKS files") }?.let(counts::add) }
        assertTrue(counts.toString(), counts.size > 5 && counts.last() < BOOKS && counts.sorted() == counts.toList())
        assertTrue(!shows("Import finished") && !shows("Added: $BOOKS"))

        passFrames(1600) { (0..BOOKS).firstOrNull { shows("$it of $BOOKS files") }?.let(counts::add) }
        assertEquals(BOOKS, counts.last())
        assertTrue(shows("Import finished") && shows("Added: $BOOKS"))
        assertTrue(!shows("$BOOKS of $BOOKS files"))
        assertEquals(0, closed)
    }

    @Test
    fun `the page of the result comes to rest`() = page {
        // The pictures of the banner are made elsewhere
        repeat(5) { passFrames(100).also { Thread.sleep(100) } }
        passFrames(6000)
        mainClock.autoAdvance = true
        // It would never end if something still moved
        waitForIdle()
        assertTrue(shows("Import finished"))
    }

    @Test
    fun `nobody has to wait for that`() = page {
        passFrames(100)
        assertTrue(!shows("Stop") && !shows("Import finished"))
        onNode(hasText("Done")).performClick()
        passFrames(50)
        assertEquals(1, closed)
    }

    @Test
    fun `if nothing is new, that is said at once`() = page(ItemStatus.SkippedCopy) {
        passFrames(600)
        assertTrue(shows("Nothing new to import") && shows("Already in your library: $BOOKS"))
    }

    @Test
    fun `without animations the result is there at once`() = page(moves = false) {
        passFrames(600)
        assertTrue(shows("Import finished") && shows("Added: $BOOKS"))
    }

    /** With RUINA_PICTURES: pictures of it, for a look at it by hand. */
    @Test
    fun `it can be looked at`() = page {
        val folder = File(System.getenv("RUINA_PICTURES") ?: return@page).apply { mkdirs() }
        for (i in 0..45) {
            File(folder, "%04d.png".format(i * 64)).writeBytes(onRoot().captureToImage().encodePng()!!)
            passFrames(64)
            // The pictures of the banner are made elsewhere
            if (i < 3) Thread.sleep(150)
        }
    }

    private companion object {
        const val BOOKS = 15
    }
}
