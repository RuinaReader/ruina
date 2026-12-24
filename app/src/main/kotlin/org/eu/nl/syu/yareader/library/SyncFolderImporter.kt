/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.library

import android.content.Context
import android.net.Uri
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitFindBooksByFingerprint
import org.eu.nl.syu.yareader.db.awaitLoadBookPaths
import org.eu.nl.syu.yareader.db.awaitSaveBookCoverData
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.engine.LVDocViewWrapper
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder.ItemStatus
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.FileInfo
import kotlin.coroutines.suspendCoroutine

/**
 * Adds the books from the sync folder to the library.
 *
 * Must run on a thread without a looper (for example Dispatchers.IO), otherwise
 * the database would deliver its answers to the thread that is waiting for them.
 */
class SyncFolderImporter(
    private val context: Context,
    private val dbServiceAccessor: DBServiceAccessor,
    private val isPdfSupported: Boolean
) {

    interface Listener {
        fun isStopRequested(): Boolean
        fun onBooksFound(count: Int)
        fun onBookStarted(path: String)
        fun onBookFinished(path: String, status: ItemStatus)
    }

    /**
     * @param isComplete false if some folder could not be read
     */
    class Result(val isComplete: Boolean, val isCanceled: Boolean)

    private class LoadedBook(val info: BookInfo, val cover: ByteArray?)

    /**
     * @param forceImport read again the books that are already in the library
     */
    suspend fun import(treeUri: Uri, forceImport: Boolean, listener: Listener): Result {
        val scan = SyncFolderScanner(context.contentResolver).scan(treeUri)
        val files = scan.books.associateBy { STREAM_PREFIX + it.relativePath }
        log.info("${files.size} books found in the sync folder, complete=${scan.isComplete}")
        listener.onBooksFound(files.size)

        // For a book inside an archive, the library stores the path of the archive and of the book in it
        val knownPaths = dbServiceAccessor.awaitLoadBookPaths()
            .mapTo(HashSet()) { it.substringBefore(FileInfo.ARC_SEPARATOR) }
        var docView: LVDocViewWrapper? = null
        try {
            for ((path, file) in files) {
                if (listener.isStopRequested())
                    return Result(scan.isComplete, true)
                listener.onBookStarted(path)
                val isKnown = path in knownPaths
                val status = if (isKnown && !forceImport) {
                    ItemStatus.SkippedCopy
                } else if (DocumentFormat.PDF == DocumentFormat.byExtension(file.name) && !isPdfSupported) {
                    ItemStatus.PdfNotSupported
                } else {
                    val view = docView ?: onEngineThread {
                        LVDocViewWrapper().apply { createDocView() }
                    }.also { docView = it }
                    try {
                        importBook(view, file, path, isKnown, files.keys)
                    } catch (e: Exception) {
                        log.error("cannot import '$path'", e)
                        ItemStatus.Failed
                    }
                }
                listener.onBookFinished(path, status)
            }
        } finally {
            docView?.let { onEngineThread { it.recycle() } }
        }
        return Result(scan.isComplete, false)
    }

    private suspend fun importBook(
        docView: LVDocViewWrapper,
        file: SyncFile,
        path: String,
        isKnown: Boolean,
        foundPaths: Set<String>
    ): ItemStatus {
        val data = Utils.readFromUri(context.contentResolver, file.uri, file.size.toInt())
            ?: return ItemStatus.ReadFailed
        val book = onEngineThread { loadBook(docView, data, path) }
            ?: return ItemStatus.Failed
        val sameBooks = if (isKnown) emptyList() else findSameBooks(book.info)
        if (sameBooks.any { isFileInPlace(it, foundPaths) })
            return ItemStatus.SkippedCopy
        // If the file was moved, the database recognizes it and keeps the reading data
        if (!dbServiceAccessor.awaitSaveBookInfo(book.info))
            return ItemStatus.SaveFailed
        book.cover?.let { dbServiceAccessor.awaitSaveBookCoverData(book.info, it) }
        return if (isKnown || sameBooks.isNotEmpty()) ItemStatus.Updated else ItemStatus.Ok
    }

    private fun loadBook(docView: LVDocViewWrapper, data: ByteArray, path: String): LoadedBook? {
        if (!docView.loadDocument(data, path, true))
            return null
        val info = BookInfo(path)
        docView.updateBookInfo(info, true, GenresCollection.getInstance(context))
        if (!SyncFolderRules.isExpectedFormat(info.fileInfo.fileName ?: path, info.format)) {
            log.error("'$path' was opened as ${info.format}, it must be damaged")
            return null
        }
        return LoadedBook(info, docView.getBookCoverData())
    }

    /**
     * @return books in the library made from an identical file
     */
    private suspend fun findSameBooks(book: BookInfo): List<BookInfo> {
        val fingerprint = book.fileInfo.fingerprint
        if (fingerprint.isNullOrEmpty())
            return emptyList()
        return dbServiceAccessor.awaitFindBooksByFingerprint(fingerprint)
    }

    private fun isFileInPlace(book: BookInfo, foundPaths: Set<String>): Boolean {
        val path = book.fileInfo.pathNameWA.orEmpty()
        return if (path.startsWith(STREAM_PREFIX))
            path.substringBefore(FileInfo.ARC_SEPARATOR) in foundPaths
        else
            book.isBookFileExists(context)
    }

    private suspend fun <T> onEngineThread(block: () -> T): T = suspendCoroutine { continuation ->
        BackgroundThread.postBackground { continuation.resumeWith(runCatching(block)) }
    }

    companion object {
        private val log = SRLog.create("syncimport")
        private const val STREAM_PREFIX = "stream:/"
    }
}
