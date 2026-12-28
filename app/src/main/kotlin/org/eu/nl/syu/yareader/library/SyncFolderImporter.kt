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

package org.eu.nl.syu.yareader.library

import android.content.Context
import android.net.Uri
import java.io.File
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitFindBooksByFingerprint
import org.eu.nl.syu.yareader.db.awaitLoadBookPaths
import org.eu.nl.syu.yareader.db.awaitRecordMissingBooks
import org.eu.nl.syu.yareader.db.awaitSaveBookCoverData
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitSetCurrentBook
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder.ItemStatus
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.isEncrypted
import kotlinx.coroutines.CancellationException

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
        fun onEncryptedBook(path: String, encryption: BookEncryption)
        fun onBookFinished(path: String, status: ItemStatus)
    }

    /**
     * @param isComplete false if some folder could not be read
     * @param missingChanged how many books have lost their file, or got it back
     * @param signature of the folder, see [SyncFolderScanner.signatureOf]
     */
    class Result(val isComplete: Boolean, val isCanceled: Boolean, val missingChanged: Int = 0, val signature: String = "")

    private class LoadedBook(val info: BookInfo, val cover: ByteArray?)
    private data class ImportResult(val status: ItemStatus, val encryption: BookEncryption? = null)

    /**
     * @param forceImport read again the books that are already in the library
     */
    suspend fun import(treeUri: Uri, forceImport: Boolean, listener: Listener): Result {
        val scan = SyncFolderScanner(context.contentResolver).scan(treeUri, listener::isStopRequested)
        val files = scan.books.associateBy { BookAddress.inLibrary(it.relativePath) }
        log.info("${files.size} books found in the sync folder, complete=${scan.isComplete}")
        listener.onBooksFound(files.size)

        // For a book inside an archive, the library stores the path of the archive and of the book in it
        val libraryPaths = dbServiceAccessor.awaitLoadBookPaths()
        val knownFiles = libraryPaths.mapTo(HashSet()) { BookAddress.parse(it).file }
        // Encrypted files whose decrypted book is in the library already. Reading one again would only
        // decrypt it again, or add the encrypted book beside the decrypted one.
        val decryptedSources = DecryptedSources.stillInLibrary(context, libraryPaths)
        var docView: EngineDocument? = null
        try {
            for ((address, file) in files) {
                val path = address.toText()
                if (listener.isStopRequested())
                    return Result(scan.isComplete, true)
                listener.onBookStarted(path)
                val isDecryptedSource = path in decryptedSources
                val isKnown = address in knownFiles || isDecryptedSource
                // Not even when asked to read everything again: its book is the decrypted copy, and a
                // new one would be a second book without the reading position of the first
                val isRead = !isKnown || (forceImport && !isDecryptedSource)
                val encryption = if (isRead) detectEncryption(context, file.uri) else null
                val result = if (!isRead) {
                    ImportResult(ItemStatus.SkippedCopy)
                } else if (DocumentFormat.PDF == DocumentFormat.byExtension(file.name) && !isPdfSupported) {
                    ImportResult(ItemStatus.PdfNotSupported, encryption)
                } else {
                    val view = docView ?: BackgroundThread.await {
                        ReaderEngines.active.createDocument().apply { createDocView() }
                    }.also { docView = it }
                    try {
                        importBook(view, file, path, isKnown, files.keys, encryption)
                    } catch (e: Exception) {
                        if (e is CancellationException)
                            throw e
                        log.error("cannot import '$path'", e)
                        ImportResult(ItemStatus.Failed, encryption)
                    } catch (e: OutOfMemoryError) {
                        log.error("'$path' is too big for the memory of this device: ${file.size} bytes")
                        ImportResult(ItemStatus.ReadFailed, encryption)
                    }
                }
                result.encryption?.takeIf { it.isEncrypted }?.let { listener.onEncryptedBook(path, it) }
                listener.onBookFinished(path, result.status)
            }
        } finally {
            docView?.let { BackgroundThread.await { it.recycle() } }
        }
        // An empty folder is more likely to be the wrong one than one where everything was deleted
        val missingChanged = if (scan.isComplete && files.isNotEmpty()) updateMissingBooks(files.keys) else 0
        if (missingChanged > 0) log.info("$missingChanged books have lost their file or have it again")
        return Result(scan.isComplete, false, missingChanged, SyncFolderScanner.signatureOf(treeUri, scan.books))
    }

    private suspend fun updateMissingBooks(found: Set<BookAddress>): Int {
        val books = dbServiceAccessor.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
        return dbServiceAccessor.awaitRecordMissingBooks(findMissingChanges(context.bookStorage, books, found))
    }

    private suspend fun importBook(
        docView: EngineDocument,
        file: SyncFile,
        path: String,
        isKnown: Boolean,
        found: Set<BookAddress>,
        encryption: BookEncryption?
    ): ImportResult {
        if (file.size > Int.MAX_VALUE)
            return ImportResult(ItemStatus.ReadFailed, encryption)
        if (encryption != null && encryption.isEncrypted && skipsEncryptedBooks(context) &&
            !canDecryptWithSavedKeys(context, encryption)
        ) {
            // Known to be skipped before a byte of it is read: nothing could decrypt it
            return ImportResult(ItemStatus.Encrypted, encryption)
        }
        val data = AndroidUtils.readFromUri(context.contentResolver, file.uri, file.size.toInt())
            ?: return ImportResult(ItemStatus.ReadFailed, encryption)
        var effectiveEncryption = encryption
        var bookData = data
        if (encryption != null && encryption.isEncrypted) {
            val decrypted = decryptBookWithSavedKeys(context, encryption, data)
            if (decrypted != null) {
                bookData = decrypted
                effectiveEncryption = BookEncryption.None
            }
        }
        if (effectiveEncryption.isEncrypted && skipsEncryptedBooks(context)) {
            // Nothing could take the encryption off, and the user doesn't want it
            return ImportResult(ItemStatus.Encrypted, effectiveEncryption)
        }
        val book = BackgroundThread.await { loadBook(docView, bookData, path) }
            ?: return ImportResult(
                if (effectiveEncryption.isEncrypted) ItemStatus.Encrypted else ItemStatus.Failed,
                effectiveEncryption
            )
        val isDecrypted = bookData !== data
        val sameBooks = if (isKnown) emptyList() else findSameBooks(book.info)
        if (sameBooks.any { isFileInPlace(it, found) })
            return ImportResult(ItemStatus.SkippedCopy, effectiveEncryption)
        // If the file was moved, the database recognizes it and keeps the reading data
        var info = book.info
        info.encryption = effectiveEncryption
        if (isDecrypted) {
            val saved = Utils.saveBookDataToFile(
                context.getDir("books", Context.MODE_PRIVATE),
                info,
                bookData
            ) ?: return ImportResult(ItemStatus.SaveFailed, encryption)
            saved.encryption = BookEncryption.None
            info = saved
        }
        if (!dbServiceAccessor.awaitSaveBookInfo(info)) {
            if (isDecrypted) info.fileInfo.pathNameWA?.let { File(it).delete() }
            return ImportResult(ItemStatus.SaveFailed, info.encryption)
        }
        if (isDecrypted) info.fileInfo.pathNameWA?.let { DecryptedSources.record(context, path, it) }
        if (sameBooks.isNotEmpty()) followLastBook(sameBooks, info)
        book.cover?.let { dbServiceAccessor.awaitSaveBookCoverData(info, it) }
        return ImportResult(
            if (isKnown || sameBooks.isNotEmpty()) ItemStatus.Updated else ItemStatus.Ok,
            info.encryption
        )
    }

    /** The book that is read now is remembered by its path. */
    private suspend fun followLastBook(before: List<BookInfo>, moved: BookInfo) {
        val lastPath = dbServiceAccessor.awaitCurrentBook()
        val newPath = moved.fileInfo.pathNameWA ?: return
        if (lastPath.isNotEmpty() && before.any { it.fileInfo.pathNameWA == lastPath }) dbServiceAccessor.awaitSetCurrentBook(newPath)
    }

    private fun loadBook(docView: EngineDocument, data: ByteArray, path: String): LoadedBook? {
        if (!docView.loadDocument(data, path, true))
            return null
        val info = BookInfo(path)
        docView.updateBookInfo(info, path, GenresCollection.getInstance())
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

    private fun isFileInPlace(book: BookInfo, found: Set<BookAddress>): Boolean {
        val address = book.fileInfo.address ?: return false
        return if (address.isInLibrary) address.file in found else context.bookStorage.find(address) == FileState.FOUND
    }

    companion object {
        private val log = SRLog.create("syncimport")
    }
}
