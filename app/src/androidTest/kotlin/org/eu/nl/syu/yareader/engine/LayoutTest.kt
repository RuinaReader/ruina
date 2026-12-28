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

import android.graphics.Bitmap
import androidx.core.graphics.Insets
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Properties
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.AssetFiles
import org.eu.nl.syu.yareader.core.AssetResources
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.settings.ReadingDefaults
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Do pages still begin and end where they did? The expected ones were made on 28 December 2026 on a phone, and are the
 * same on Linux: `ruina-phase0/layout/REPORT.md`. Only the fonts of the app are used, so they don't depend on the device.
 *
 * If a change of the layout is wanted, the files in `assets/layout` have to be made anew.
 */
@RunWith(Parameterized::class)
class LayoutTest(private val name: String, private val options: Map<String, String>) {

    @Test
    fun pagesAreAsBefore() = runBlocking {
        val expected = asset("layout/$name.txt").decodeToString().trimEnd().lines()
        val actual = BackgroundThread.await { if ("pixels" in options) pixels() else layout() }
        // The first difference says more than thousands of lines
        expected.zip(actual).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> assertEquals(a, b) }
        assertEquals(expected.size, actual.size)
    }

    private fun layout(): List<String> = open().use { book ->
        val whole = MessageDigest.getInstance("SHA-256")
        val step = book.document.getPositionProps(null)!!.pageMode.coerceAtLeast(1)
        val lines = (0 until book.document.getPositionProps(null)!!.pageCount step step).map { page ->
            book.goTo(page)
            val text = book.document.getPageText(1_000_000).orEmpty().toByteArray()
            whole.update(text)
            whole.update(0)
            val position = book.document.getPositionProps(null, true)!!
            val start = book.document.getCurrentPageBookmark()?.startPos
            "$page $start ${position.y} ${position.charCount} ${position.imageCount} ${sha256(text).take(16)}"
        }
        val position = book.document.getPositionProps(null)!!
        val contents = book.contents().joinToString("\n") { "${it.level}|${it.page}|${it.percent}|${it.path}|${it.name}" }
        listOf("pages ${position.pageCount} height ${position.fullHeight} text ${whole.digest().toHexString()} toc ${sha256(contents.toByteArray())}") + lines
    }

    private fun pixels(): List<String> = open().use { book ->
        val bitmap = Bitmap.createBitmap(book.width, book.height, Bitmap.Config.ARGB_8888)
        options.getValue("pixels").split(",").map { page ->
            book.goTo(page.toInt())
            check(book.document.renderPageBitmap(bitmap, 32))
            val bytes = ByteArray(bitmap.byteCount).also { bitmap.copyPixelsToBuffer(ByteBuffer.wrap(it)) }
            "page $page ${sha256(bytes)}"
        }
    }

    private fun open(): Book {
        val (width, height) = options.getValue("size").split("x").map { it.toInt() }
        return Book(File(books, "test.${options["book"]}"), width, height)
    }

    /** Does what the reader does, in the same order. */
    private inner class Book(file: File, val width: Int, val height: Int) : AutoCloseable {
        val document = ReaderEngines.active.createDocument()

        init {
            document.createDocView()
            document.createDefaultDocument("", "")
            document.applySettings(settings(null))
            document.applyPageInsets(Insets.NONE, false)
            document.setDocViewCallback(callback)
            document.processCommand(ReaderCommand.DCMD_CLOSE_BOOK, 0)
            document.resize(width, height)
            document.processCommand(ReaderCommand.DCMD_SET_INTERNAL_STYLES, options["styles"]?.toInt() ?: 1)
            document.processCommand(ReaderCommand.DCMD_SET_DOC_FONTS, 1)
            document.processCommand(ReaderCommand.DCMD_SET_TEXT_FORMAT, 1)
            val mode = ReaderEngines.active.defaultRenderingMode
            document.processCommand(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION, options["dom"]?.toInt() ?: mode.domVersion)
            document.processCommand(ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS, options["flags"]?.toInt() ?: mode.blockRenderingFlags)
            check(document.loadDocument(file.path))
            val info = BookInfo(file.path)
            document.updateBookInfo(info, true)
            document.applySettings(settings(info.language))
            document.requestRender()
        }

        fun goTo(page: Int) = document.processCommand(ReaderCommand.DCMD_GO_PAGE_DONT_SAVE_HISTORY, page)

        fun contents(): List<DocumentTOCItem> {
            fun all(item: DocumentTOCItem): List<DocumentTOCItem> = item.children.orEmpty().flatMap { listOf(it) + all(it) }
            return document.getTOC()?.let(::all).orEmpty()
        }

        override fun close() = document.recycle()
    }

    /** What a new device starts with, see ReadingDefaults and StatusBarLayout. */
    private fun settings(language: String?) = Properties().apply {
        val density = options["density"]?.toFloat() ?: 1f
        val font = options["font"]?.replace('_', ' ') ?: ReadingDefaults.FONT
        val side = ReadingDefaults.nearestMargin(((if (options["wide"] == "1") 40 else 20) * density).roundToInt())
        fun set(key: String, value: Any) = setProperty(key, value.toString())
        set("font.face.default", font)
        options["fontsize"]?.let { set("crengine.font.size", it) }
        set("crengine.page.header.font.face", "Literata")
        set("crengine.page.header.font.size", (13 * density).roundToInt())
        for (edge in listOf("left", "right")) set("crengine.page.margin.$edge", side)
        for (edge in listOf("top", "bottom")) set("crengine.page.margin.$edge", ReadingDefaults.verticalMargin(side))
        set("crengine.textlang.embedded.langs.enabled", 1)
        set("crengine.style.space.condensing.percent", 75)
        set("crengine.style.max.added.letter.spacing.percent", 3)
        // A picture must not show the time
        set("window.status.items.left", if ("pixels" in options) "" else "clock,battery")
        set("window.status.items.center", "title")
        set("window.status.items.right", "page")
        set("window.status.chapter.left.format", "%d left")
        set("window.landscape.pages", options["pages"] ?: 2)
        set("crengine.page.view.mode", 1)
        set("crengine.footnotes", 1)
        set("crengine.highlight.bookmarks", 1)
        set("crengine.font.fallback.faces", "Noto Color Emoji; Droid Sans Fallback; Noto Sans CJK SC; Noto Sans Arabic UI; Noto Sans Devanagari UI; FreeSans; FreeSerif; Noto Serif; Noto Sans; Arial Unicode MS")
        set("crengine.generic.serif.font.face", font)
        language?.let { set("crengine.textlang.main.lang", it) }
    }

    companion object {
        private val instrumentation = InstrumentationRegistry.getInstrumentation()
        private val books = File(instrumentation.targetContext.filesDir, "testbooks")
        private val callback = Callback()

        private fun asset(name: String) = instrumentation.context.assets.open(name).use { it.readBytes() }
        private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = asset("layout/cases.txt").decodeToString().trim().lines().map { line ->
            val words = line.split(" ")
            arrayOf(words[0], words.drop(1).associate { it.substringBefore("=") to it.substringAfter("=") })
        }

        init {
            val context = instrumentation.targetContext
            books.mkdirs()
            for (name in listOf("test.epub", "test.fb2")) File(books, name).writeBytes(asset("books/$name"))
            AssetFiles.install(context, "fonts", "fonts")
            File(context.cacheDir, "engineCache").deleteRecursively()
            CREngineNGBinding.systemFontDir = null
            runBlocking {
                BackgroundThread.await { ReaderEngines.active.createEngine().setupEngineData(context, emptyList()) }
            }
        }
    }

    /** A class with a name, as in the app: Android's checks refuse calls from C++ to generated ones. */
    private class Callback : DocViewCallback {
        private val resources = AssetResources(InstrumentationRegistry.getInstrumentation().targetContext)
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
