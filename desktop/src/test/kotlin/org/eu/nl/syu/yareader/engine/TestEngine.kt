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

package org.eu.nl.syu.yareader.engine

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.AppResources
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.image.BufferTarget
import org.eu.nl.syu.yareader.desktop.engine.DesktopEngine
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.desktop.platform.emptyFolder
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.junit.Assume.assumeTrue

/** The program's engine with the app's fonts only, for tests. There can be only one in a process. */
object TestEngine {
    val files = ProgramFiles.find()
    private val home: File = Files.createTempDirectory("ruina-engine-test").toFile()
    val folders = XdgFolders(mapOf("HOME" to home.path))

    val engine: ReaderEngine by lazy {
        assumeTrue("build the engine first: tools/engine-build/build-desktop.sh", files.engineLibrary.exists())
        Runtime.getRuntime().addShutdownHook(Thread { emptyFolder(home); home.delete() })
        folders.create()
        TaskQueues.main = ThreadTaskQueue("main queue")
        TaskQueues.engine = ThreadTaskQueue("engine")
        TaskQueues.finder = ThreadTaskQueue::current
        DesktopEngine.install(files)
        runBlocking { BackgroundThread.await { DesktopEngine.setUp(files, folders, withSystemFonts = false) } }
        ReaderEngineObjectsAccessor.peekEngineObjects()!!.engine!!
    }

    /** On the engine's queue, after the engine was set up. */
    fun <T> run(block: () -> T): T {
        engine
        return runBlocking { BackgroundThread.await(block) }
    }

    val resources: AppResources = files
    val allocator: PixelAllocator = BufferTarget.ALLOCATOR

    fun pixels(picture: PixelTarget): ByteArray =
        (picture as BufferTarget).pixels.duplicate().rewind().let { pixels -> ByteArray(pixels.remaining()).also(pixels::get) }

    fun asset(name: String): ByteArray = javaClass.getResourceAsStream("/$name")!!.use { it.readBytes() }

    /** One of assets/books as a file. */
    fun book(name: String) = File(home, name).apply { if (!exists()) writeBytes(asset("books/$name")) }

    /** A new file for a test. */
    fun file(name: String, content: ByteArray) = File(home, name).apply { writeBytes(content) }

    open class Callback : DocViewCallback {
        override fun onLoadFileStart(filename: String?) = Unit
        override fun onLoadFileFormatDetected(fileFormat: DocumentFormat?) =
            fileFormat?.let { files.read("css/${it.cssName}")?.decodeToString() }
        override fun onLoadFileEnd() = Unit
        override fun onLoadFileFirstPagesReady() = Unit
        override fun onLoadFileProgress(percent: Int) = Unit
        override fun onFormatStart() = Unit
        override fun onFormatEnd() = Unit
        override fun onFormatProgress(percent: Int) = Unit
        override fun onExportProgress(percent: Int) = Unit
        override fun onLoadFileError(message: String?) = Unit
        override fun onExternalLink(url: String?, nodeXPath: String?) = Unit
        override fun onImageCacheClear() = Unit
        override fun onRequestReload() = false
    }
}
