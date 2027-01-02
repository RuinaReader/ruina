/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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
package org.eu.nl.syu.yareader.image

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitBookCoverData
import org.eu.nl.syu.yareader.db.awaitLoadSeriesPicture
import org.eu.nl.syu.yareader.engine.ReaderEngine
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.FileState
import org.eu.nl.syu.yareader.library.getBookCoverData
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.theme.PrintedText
import org.eu.nl.syu.yareader.ui.theme.draw

/** The covers of the books: from memory, from the library, or else from the book itself. */
class BookCovers(
    private val library: LibraryAccess,
    private val storage: BookStorage,
    private val engine: ReaderEngine,
    private val text: PrintedText
) {
    /** The cover fits into this size and keeps its proportions. Several requests for the same are one. */
    suspend fun load(book: BookInfo, width: Int, height: Int): ImageBitmap? {
        val key = key(book, width, height)
        val request = synchronized(requests) {
            ready[key]?.let { return it }
            requests.getOrPut(key) {
                // Goes on if nobody waits any more: the next one gets it from the memory
                loader.async {
                    try {
                        draw(book, width, height)?.also { ready[key] = it }
                    } catch (e: Exception) {
                        log.error("cannot load the cover of $book", e)
                        null
                    } finally {
                        synchronized(requests) { requests.remove(key) }
                    }
                }
            }
        }
        return request.await()
    }

    private suspend fun draw(book: BookInfo, width: Int, height: Int): ImageBitmap? {
        val data = loadData(book, width, height)
        if (data == null) {
            log.error("no cover for $book")
            return null
        }
        return BackgroundThread.await {
            engine.drawBookCover(data, width, height, true, null, null, null, null, 0, coverAllocator)?.toImageBitmap()
        }
    }

    /** Drops a cover from memory, e.g. a placeholder replaced by a cloth binding. */
    fun evict(book: BookInfo, width: Int, height: Int) {
        ready.remove(key(book, width, height))
    }

    /** Loads the covers of the first books before they are needed. */
    fun warmUp(books: Collection<BookInfo>, width: Int, height: Int, count: Int = 24) {
        if (width <= 0 || height <= 0) return
        loader.launch { books.distinctBy { identity(it) }.take(count).forEach { load(it, width, height) } }
    }

    /** The picture that was chosen for a series, null if there is none. */
    suspend fun loadSeriesPicture(seriesName: String): ByteArray? = library.awaitLoadSeriesPicture(seriesName)

    private suspend fun loadData(book: BookInfo, width: Int, height: Int): ByteArray? {
        // The import reads the file in a moment, and the engine has enough to do until then
        if (book.isOnlyListed) return letterCover(book, width, height).run { try { encodePng() } finally { release() } }
        library.awaitBookCoverData(book)?.let { return it }
        val own = BackgroundThread.await { readCover(book, width, height) }
        val data = own ?: letterCover(book, width, height).let { fallback ->
            try {
                fallback.encodePng()
            } finally {
                fallback.release()
            }
        }
        // Its own cover may be found when the card or drive is there again
        val isFinal = own != null || book.fileInfo.address?.let { storage.find(it) } != FileState.NO_ACCESS
        if (data != null && isFinal) library.withLibrary { it.saveBookCoverData(book, data) }
        return data
    }

    private fun readCover(book: BookInfo, width: Int, height: Int): ByteArray? {
        val address = book.fileInfo.address ?: return null
        return storage.read(address) { file ->
            engine.getBookCoverData(file, address) ?: if (file.name.endsWith(".pdf", ignoreCase = true) && engine.isPdfSupportEnabled())
                engine.drawPdfCover(file.forEngine(), file.name, width, height, pictureAllocator)?.toImageBitmap()?.let { pdf ->
                    try {
                        pdf.encodePng()
                    } finally {
                        pdf.release()
                    }
                }
            else null
        }
    }

    /** For a book without a cover: a letter on a plain colour. [org.eu.nl.syu.yareader.ui.components.book.ClothBinding] knows it again. */
    private fun letterCover(book: BookInfo, width: Int, height: Int) = ImageBitmap(width, height).apply {
        val ground = bookCoverFallbackBackgroundArgb(book)
        val letter = text.layout(
            bookCoverFallbackGlyph(book), Color(bookCoverFallbackForegroundArgb(ground)), height * .58f,
            weight = FontWeight.Bold, family = FontFamily.SansSerif
        )
        draw {
            drawRect(Color(ground))
            drawRoundRect(Color(0x24FFFFFF), cornerRadius = CornerRadius(width * .08f, height * .08f))
            drawText(letter, topLeft = Offset((width - letter.size.width) / 2f, (height - letter.size.height) / 2f))
        }
    }

    companion object {
        private val log = SRLog.create("bcover")
        private val loader = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val requests = HashMap<String, Deferred<ImageBitmap?>>()
        private val ready = MemoryCache<String, ImageBitmap>(
            (Runtime.getRuntime().maxMemory() / 16).coerceIn(2L shl 20, 32L shl 20).toInt()
        ) { it.memorySize }

        fun clearMemory() = ready.clear()

        private fun identity(book: BookInfo): String =
            book.fileInfo.pathNameWA ?: book.fileInfo.fingerprint ?: book.fileInfo.fileName ?: book.id?.toString() ?: "unknown"

        private fun key(book: BookInfo, width: Int, height: Int) = "${identity(book)}|${book.fileInfo.modificationTime}|${book.isOnlyListed}|$width|$height"
    }
}
