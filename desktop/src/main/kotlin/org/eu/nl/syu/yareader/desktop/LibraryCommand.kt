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

package org.eu.nl.syu.yareader.desktop

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.backup.BackupContents
import org.eu.nl.syu.yareader.backup.BackupFile
import org.eu.nl.syu.yareader.backup.keepFurther
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitLoadAllReadingInfo
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.desktop.engine.DesktopEngine
import org.eu.nl.syu.yareader.library.ImportError
import org.eu.nl.syu.yareader.library.ImportItem
import org.eu.nl.syu.yareader.library.ImportJob
import org.eu.nl.syu.yareader.library.ImportListener
import org.eu.nl.syu.yareader.library.ItemStatus
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.PropNames

/** Works with the library without a window. For trying things out: what it prints may change. */
class LibraryCommand(private val program: DesktopProgram, private val print: (String) -> Unit) {

    /** @return the status that the program ends with: 0 if it worked, 1 if not, 2 if the command isn't known */
    fun run(arguments: List<String>): Int = runBlocking(Dispatchers.IO) {
        BackgroundThread.await { DesktopEngine.setUp(program.files, program.folders) }
        val names = arguments.drop(1)
        try {
            when (arguments.firstOrNull()) {
                "folder" -> useFolder(File(names.single()).absoluteFile)
                "import" -> import { if (names.isEmpty()) searchLibraryFolder("${program.libraryFolder}") else copyBooks(names.map(::itemOf)) }
                "list" -> list { true }
                "find" -> names.joinToString(" ").let { text -> list { text.lowercase() in "${it.title} ${it.authors.orEmpty()} ${it.series}".lowercase() } }
                "delete" -> delete(names.map(String::toLong).toSet())
                "sync" -> exchange()
                "export" -> export(File(names.single()))
                "restore" -> restore(File(names.single()))
                else -> 2.also { print(HELP) }
            }
        } catch (e: IOException) {
            1.also { print("failed: ${e.message}") }
        } catch (_: NoSuchElementException) {
            2.also { print(HELP) }
        } catch (_: IllegalArgumentException) {
            2.also { print(HELP) }
        }
    }

    private suspend fun books(): List<BookInfo> = program.library.awaitBookList(BooksSorting(), BookFilters()).sortedBy { it.id }

    private fun useFolder(folder: File): Int {
        if (!File(folder, "files").run { isDirectory || mkdirs() }) throw IOException("'$folder' can't be used")
        program.rememberLibraryFolder()
        return if (program.settings.change(PropNames.App.SYNC_DIR to folder.path)) 0 else 1
    }

    private fun itemOf(name: String) = File(name).absoluteFile.let { ImportItem(BookAddress(BookAddress.Place.OnDevice(it.path)), it.path, it.name) }

    private suspend fun import(work: suspend ImportJob.() -> Unit): Int {
        var hasFailed = false
        program.importJob(object : ImportListener {
            override fun isStopRequested() = false
            override fun onFound(count: Int) = Unit
            override fun onStarted(item: String) = Unit
            override fun onEncrypted(item: String, encryption: BookEncryption) = Unit
            override fun onFinished(item: String, status: ItemStatus) = print("$status\t$item")
            override fun onError(error: ImportError) {
                hasFailed = true
                print("failed: $error")
            }
        }).work()
        program.backup.addPendingIcons()
        return if (hasFailed) 1 else 0
    }

    private suspend fun list(isWanted: (BookInfo) -> Boolean): Int {
        for (book in books().filter(isWanted)) {
            val place = book.lastPosition?.let { "%.2f%%".format(it.percent / 100f) }
            print(listOf(book.id, book.title, book.authors?.joinToString(), book.series, place, if (book.isFileMissing) "missing" else null)
                .joinToString("\t") { it?.toString().orEmpty() })
        }
        return 0
    }

    private suspend fun delete(ids: Set<Long>): Int {
        val books = books().filter { it.id in ids }
        withContext(TaskQueues.main.asDispatcher()) { program.sync.holdingAll { program.library.awaitRemoveMultipleBookInfo(books) } }
        program.sync.onBooksRemoved(books)
        for (book in books) print("${book.title}: ${book.fileInfo.address?.let(program.storage::delete)}")
        return if (books.size == ids.size) 0 else 1
    }

    private suspend fun exchange(): Int {
        val sync = program.sync
        sync.setEnabled(true)
        sync.state.first { it.isEnabled }
        sync.runAndWait()
        val state = sync.state.value
        state.devices.forEach { print("device\t${it.name}") }
        state.questions.forEach { print("question\t${it.title}\t${it.fields.joinToString()}") }
        state.problem?.let { print("failed: $it") }
        return if (state.problem == null) 0 else 1
    }

    private suspend fun export(file: File): Int {
        val contents = program.backup.make()
        file.outputStream().use { BackupFile.write(it, contents) }
        print("${contents.books.size} books")
        return 0
    }

    private suspend fun restore(file: File): Int {
        val contents = file.inputStream().use { BackupFile.read(it) }
        val books = keepFurther(contents.books, program.library.awaitLoadAllReadingInfo())
        books.unknown.forEach { print("skipped\t${it.title}") }
        books.kept.forEach { (book, fields) -> print("kept\t${book.title}\t${fields.joinToString()}") }
        val isDone = program.backup.restore(BackupContents(books.books, contents.sessions, contents.settings, contents.seriesIcons), mergeMode = true)
        print(if (isDone) "${books.books.size} books" else "failed")
        return if (isDone) 0 else 1
    }

    companion object {
        const val NAME = "library"

        private val HELP = """
            library folder <folder>     uses this folder, with the books in <folder>/files
            library import [<file>…]    copies books into the library, or searches its folder
            library list
            library find <text>
            library delete <number>…    also deletes the files
            library sync
            library export <file>
            library restore <file>
        """.trimIndent()
    }
}
