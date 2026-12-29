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

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.AppResources
import org.eu.nl.syu.yareader.core.AssetFiles
import org.eu.nl.syu.yareader.core.AssetResources
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.image.BitmapAllocator
import org.eu.nl.syu.yareader.image.bitmap
import org.eu.nl.syu.yareader.image.engineFolders
import org.eu.nl.syu.yareader.models.DocumentFormat

/** The app's engine with the app's fonts only, for tests. There can be only one in a process. */
object TestEngine {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val books = File(context.filesDir, "testbooks").apply { mkdirs() }

    val allocator: PixelAllocator = BitmapAllocator()
    val resources: AppResources = AssetResources(context)

    fun pixels(picture: PixelTarget): ByteArray =
        ByteArray(picture.bitmap.byteCount).also { picture.bitmap.copyPixelsToBuffer(ByteBuffer.wrap(it)) }

    fun asset(name: String): ByteArray = instrumentation.context.assets.open(name).use { it.readBytes() }

    /** One of assets/books as a file. */
    fun book(name: String) = File(books, name).apply { if (!exists()) writeBytes(asset("books/$name")) }

    /** A new file for a test. */
    fun file(name: String, content: ByteArray) = File(books, name).apply { writeBytes(content) }

    // Not in init: the engine's thread would wait for the end of init, and init for that thread
    val engine: ReaderEngine by lazy {
        File(context.cacheDir, "engineCache").deleteRecursively()
        CREngineNGBinding.systemFontDir = null
        val fonts = AssetFiles.install(context, "fonts", "test-fonts")
        runBlocking {
            BackgroundThread.await {
                ReaderEngines.active.createEngine().apply { setup(engineFolders(context), AssetResources(context), listOf(fonts)) }
            }
        }
    }

    /** On the engine's queue, after the engine was set up. */
    fun <T> run(block: () -> T): T {
        engine
        return runBlocking { BackgroundThread.await(block) }
    }

    /** A class with a name, as in the app: Android's checks refuse calls from C++ to generated ones. */
    open class Callback : DocViewCallback {
        override fun onLoadFileStart(filename: String?) = Unit
        override fun onLoadFileFormatDetected(fileFormat: DocumentFormat?) =
            fileFormat?.let { resources.read("css/${it.cssName}")?.decodeToString() }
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
