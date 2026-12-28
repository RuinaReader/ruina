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

package org.eu.nl.syu.yareader.desktop.platform

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import org.eu.nl.syu.yareader.desktop.platform.LibraryFolderWatcher.Change
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout

class LibraryFolderWatcherTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val timeout: Timeout = Timeout(20, TimeUnit.SECONDS)

    private val changes = LinkedBlockingQueue<Change>()
    private var watcher: LibraryFolderWatcher? = null
    private lateinit var root: File

    private object Rules : WatchedFiles {
        override fun isBookFolder(name: String, isTopLevel: Boolean) = !name.startsWith(".") && !(isTopLevel && name == "removed")
        override fun isBook(name: String) = name.endsWith(".epub")
        override val statusFolder = ".yareader"
    }

    @Before
    fun makeFolders() {
        root = File(folder.root, "library")
        listOf("files/sub", ".yareader", "removed").forEach { File(root, it).mkdirs() }
    }

    @After
    fun stop() {
        watcher?.close()
    }

    private fun watch(maxFolders: Int = 100, rescanInterval: Duration = 5.minutes) =
        LibraryFolderWatcher.start(root, Rules, SETTLE, rescanInterval, maxFolders) { changes += it }.also { watcher = it }

    private fun next() = changes.poll(5, TimeUnit.SECONDS)

    private fun assertQuiet() = assertNull(changes.poll(SETTLE.inWholeMilliseconds * 3, TimeUnit.MILLISECONDS))

    /** Several files may have settled one after the other. */
    private fun assertOnly(change: Change) {
        assertEquals(change, next())
        while (true) assertEquals(change, changes.poll(SETTLE.inWholeMilliseconds * 3, TimeUnit.MILLISECONDS) ?: return)
    }

    @Test
    fun `a new book is reported when it is complete`() {
        val watcher = watch()
        val book = File(root, "files/sub/a.epub")
        FileOutputStream(book).use { stream ->
            repeat(10) {
                stream.write(ByteArray(1000))
                Thread.sleep(SETTLE.inWholeMilliseconds / 3)
                assertNull(changes.poll())
            }
        }
        assertTrue(watcher.isBeingWritten(book))
        assertOnly(Change.BOOKS)
        assertFalse(watcher.isBeingWritten(book))
        assertTrue(watcher.isComplete)
    }

    @Test
    fun `status files are told apart from books`() {
        watch()
        File(root, ".yareader/phone.json").writeText("{}")
        assertOnly(Change.STATUS_FILES)
        File(root, "files/a.epub").writeText("a")
        assertOnly(Change.BOOKS)
    }

    @Test
    fun `what isn't a book is not reported`() {
        watch()
        File(root, "files/note.pdf.part").writeText("x")
        File(root, "files/.a.epub").writeText("x")
        File(root, "removed/a.epub").writeText("x")
        File(root, ".yareader/.phone.json.tmp").writeText("x")
        assertQuiet()
    }

    @Test
    fun `deleted, renamed and changed books are reported`() {
        val book = File(root, "files/a.epub").apply { writeText("a") }
        Thread.sleep(SETTLE.inWholeMilliseconds)
        watch()
        assertQuiet()
        book.writeText("changed")
        assertOnly(Change.BOOKS)
        assertTrue(book.renameTo(File(root, "files/b.epub")))
        assertOnly(Change.BOOKS)
        File(root, "files/b.epub").delete()
        assertOnly(Change.BOOKS)
    }

    @Test
    fun `new, moved and deleted folders are followed`() {
        watch()
        // Moved in with everything, its book is old
        val outside = File(folder.root, "outside/deep").apply { mkdirs() }
        File(outside, "old.epub").writeText("a")
        Thread.sleep(SETTLE.inWholeMilliseconds)
        assertTrue(outside.parentFile.renameTo(File(root, "files/in")))
        assertOnly(Change.BOOKS)
        File(root, "files/in/deep/new.epub").writeText("a")
        assertOnly(Change.BOOKS)

        assertTrue(File(root, "files/in").renameTo(File(root, "files/sub/moved")))
        assertOnly(Change.BOOKS)
        File(root, "files/sub/moved/deep/after.epub").writeText("a")
        assertOnly(Change.BOOKS)

        assertTrue(File(root, "files/sub/moved").renameTo(File(folder.root, "out")))
        assertOnly(Change.BOOKS)
        File(folder.root, "out/deep/more.epub").writeText("a")
        assertQuiet()
    }

    @Test
    fun `a folder with a link to itself is watched once`() {
        Files.createSymbolicLink(File(root, "files/sub/loop").toPath(), File(root, "files").toPath())
        assertTrue(watch().isComplete)
        File(root, "files/a.epub").writeText("a")
        assertOnly(Change.BOOKS)
    }

    @Test
    fun `beyond the limit, the folder is to be scanned from time to time`() {
        assertFalse(watch(maxFolders = 2, rescanInterval = 200.milliseconds).isComplete)
        repeat(2) { assertEquals(setOf(Change.BOOKS, Change.STATUS_FILES), setOf(next(), next())) }
    }

    @Test
    fun `lost events lead to a full scan`() {
        val isBlocked = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        val watcher = LibraryFolderWatcher.start(root, Rules, SETTLE) {
            changes += it
            isBlocked.countDown()
            goOn.await()
        }.also { watcher = it }
        File(root, "files/a.epub").writeText("a")
        isBlocked.await()
        // Java keeps 512 events of a folder
        repeat(2_000) { File(root, "files/$it.txt").createNewFile() }
        File(root, "files/late").mkdirs()
        goOn.countDown()

        assertEquals(Change.BOOKS, next())
        // Nobody has touched a status file, so this is the full scan
        assertEquals(setOf(Change.BOOKS, Change.STATUS_FILES), setOf(next(), next()))
        assertTrue(watcher.isComplete)
        while (changes.poll(SETTLE.inWholeMilliseconds * 3, TimeUnit.MILLISECONDS) != null) Unit
        File(root, "files/late/b.epub").writeText("b")
        assertOnly(Change.BOOKS)
    }

    @Test
    fun `a library that vanishes is reported, and found again`() {
        watch(rescanInterval = 300.milliseconds)
        root.deleteRecursively()
        assertEquals(Change.BOOKS, generateSequence { next() }.first { it == Change.BOOKS })
        File(root, "files").mkdirs()
        while (!watcher!!.isComplete) Thread.sleep(50)
        Thread.sleep(500)
        changes.clear()
        File(root, "files/a.epub").writeText("a")
        assertOnly(Change.BOOKS)
    }

    @Test
    fun `nothing is reported after closing`() {
        watch().close()
        File(root, "files/a.epub").writeText("a")
        assertQuiet()
    }

    private companion object {
        /** Shorter than in the app, to save time. */
        val SETTLE = 200.milliseconds
    }
}
