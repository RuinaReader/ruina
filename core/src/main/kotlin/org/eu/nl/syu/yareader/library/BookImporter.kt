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

package org.eu.nl.syu.yareader.library

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitFindBooksByFingerprint
import org.eu.nl.syu.yareader.db.awaitFindBooksByPathName
import org.eu.nl.syu.yareader.db.awaitSaveNewBooks
import org.eu.nl.syu.yareader.db.awaitSetCurrentBook
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.EngineInput
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.isEncrypted

/** @property encryption null if it isn't known */
data class ImportResult(val status: ItemStatus, val encryption: BookEncryption? = null)

/**
 * Makes one file after the other a book of the library. Nothing that goes wrong with one of them matters to the others.
 *
 * What it has read is only saved with [save], many books at once. That is much faster than one by one.
 *
 * It waits for the engine, the database and the extensions, so it must not run on one of the queues.
 */
class BookImporter(
    private val storage: BookStorage,
    private val library: LibraryAccess,
    private val decryption: BookDecryption,
    private val isPdfSupported: Boolean,
) {
    enum class Way {
        /** The app gets a copy of its own. */
        COPY,

        /** The file stays where it is. */
        LINK,
    }

    /**
     * A book that isn't in the library yet.
     *
     * @property copy what will be the file of the book, null if that stays where it is
     * @property before books of the same contents that have lost their file
     */
    private class ReadBook(
        val item: ImportItem,
        val info: BookInfo,
        val cover: ByteArray?,
        val copy: PreparedCopy?,
        val isDecrypted: Boolean,
        val isKnown: Boolean,
        val before: List<BookInfo>,
    )

    private class LoadedBook(val info: BookInfo, val cover: ByteArray?)

    private val waiting = ArrayList<ReadBook>()
    private var document: EngineDocument? = null

    /** How many books have been read, but not saved. */
    val waitingCount: Int get() = waiting.size

    /**
     * @param isKnown the library has a book of this address, which is only read again
     * @param isInPlace whether a book of the library still has its file. If not, this file takes its place
     * @return null if the book is good and waits for [save]
     */
    suspend fun read(item: ImportItem, way: Way, isKnown: Boolean = false, isInPlace: (BookInfo) -> Boolean = storage::hasFileOf): ImportResult? {
        SyncFolderRules.whyNotBook(item.name)?.let { return ImportResult(it) }
        if (DocumentFormat.byExtension(item.name) == DocumentFormat.PDF && !isPdfSupported) return ImportResult(ItemStatus.PdfNotSupported)
        return try {
            when (val opened = storage.open(item.address)) {
                is OpenResult.Opened -> opened.book.use { read(item, it, way, isKnown, isInPlace) }
                is OpenResult.Failed -> throw opened.cause
                else -> ImportResult(ItemStatus.ReadFailed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            log.error("cannot read '${item.address}'", e)
            ImportResult(ItemStatus.ReadFailed)
        } catch (e: Exception) {
            log.error("cannot import '${item.address}'", e)
            ImportResult(ItemStatus.Failed)
        } catch (_: OutOfMemoryError) {
            log.error("'${item.address}' is too big for the memory of this device")
            ImportResult(ItemStatus.ReadFailed)
        }
    }

    private suspend fun read(item: ImportItem, file: BookHandle, way: Way, isKnown: Boolean, isInPlace: (BookInfo) -> Boolean): ImportResult? {
        var copy: PreparedCopy? = null
        try {
            // First of all: then another app has to give its file only once, and what is examined is what will be kept
            if (way == Way.COPY) {
                val size = file.parts().size.takeIf { it > 0 }
                copy = file.stream().use { storage.prepareCopy(it, size) }
                if (isDuplicate(copy.fingerprint, isInPlace)) return ImportResult(ItemStatus.SkippedCopy)
            }
            var encryption = copyOr(file, copy) { EncryptionDetector.detect(it.parts(), item.address.entryInArchive) }
            var isDecrypted = false
            if (encryption != null && encryption.isEncrypted) {
                // An extension would get the whole archive, and the book would take its place
                val decrypted = if (item.address.entryInArchive == null && decryption.happensOnImport(encryption)) {
                    // The library has it with an encrypted file. A decrypted copy must not become a second book
                    if (isKnown) return decryptKnown(item, encryption)
                    copyOr(file, copy) { decryption.decryptForImport(encryption!!, it) { plain -> plain.inputStream().use { storage.prepareCopy(it, plain.length()) } } }
                } else null
                if (decrypted != null) {
                    copy?.let(storage::discard)
                    copy = decrypted
                    encryption = BookEncryption.None
                    isDecrypted = true
                    if (isDuplicate(copy.fingerprint, isInPlace)) return ImportResult(ItemStatus.SkippedCopy)
                } else if (decryption.skipsEncrypted()) {
                    // Nothing could take the encryption off, and the user doesn't want it
                    return ImportResult(ItemStatus.Encrypted, encryption)
                }
            }
            val input = copy?.let { EngineInput.OnDisk(it.file) } ?: file.forEngine()
            val book = BackgroundThread.await { load(input, file.name, item.address) }
                ?: return ImportResult(if (encryption.isEncrypted) ItemStatus.Encrypted else ItemStatus.Failed, encryption)
            book.info.encryption = encryption
            // Only now is the fingerprint of a book in an archive known
            val fingerprint = book.info.fileInfo.fingerprint
            if (!isKnown && isDuplicate(fingerprint, isInPlace)) return ImportResult(ItemStatus.SkippedCopy, encryption)
            // If the file was moved, the database recognizes it and keeps the reading data
            val before = if (isKnown || fingerprint.isNullOrEmpty()) emptyList() else library.awaitFindBooksByFingerprint(fingerprint)
            waiting.add(ReadBook(item, book.info, book.cover, copy, isDecrypted, isKnown, before))
            copy = null
            return null
        } finally {
            copy?.let(storage::discard)
        }
    }

    private inline fun <T> copyOr(file: BookHandle, copy: PreparedCopy?, use: (BookHandle) -> T): T =
        if (copy == null) use(file) else PlainFile(copy.file, file.name).use(use)

    /** Whether the library, or what will be saved, has a book of the same contents and its file. */
    private suspend fun isDuplicate(fingerprint: String?, isInPlace: (BookInfo) -> Boolean): Boolean {
        if (fingerprint.isNullOrEmpty()) return false
        return waiting.any { it.info.fileInfo.fingerprint == fingerprint } || library.awaitFindBooksByFingerprint(fingerprint).any(isInPlace)
    }

    private suspend fun decryptKnown(item: ImportItem, encryption: BookEncryption): ImportResult {
        val book = library.awaitFindBooksByPathName(item.address.toText()).firstOrNull() ?: return ImportResult(ItemStatus.Failed, encryption)
        book.encryption = encryption
        val isDone = decryption.decryptLibraryBook(storage, library, book) is BookDecryptOutcome.Success
        return if (isDone) ImportResult(ItemStatus.Updated, BookEncryption.None) else ImportResult(ItemStatus.SkippedCopy, encryption)
    }

    /** On the engine's queue. */
    private fun load(input: EngineInput, name: String, address: BookAddress): LoadedBook? {
        val document = document ?: ReaderEngines.active.createDocument().apply { createDocView() }.also { document = it }
        if (!document.loadDocument(input, name, address.entryToOpen, true)) return null
        val info = BookInfo(address.toText())
        document.updateBookInfo(info, address.file, name, GenresCollection.getInstance())
        if (!SyncFolderRules.isExpectedFormat(info.fileInfo.fileName ?: name, info.format)) {
            log.error("'$address' was opened as ${info.format}, it must be damaged")
            return null
        }
        return LoadedBook(info, document.getBookCoverData())
    }

    /** Saves the books that wait. It is not interrupted: a book would lose its file, or the file its book. */
    suspend fun save(): List<Pair<ImportItem, ImportResult>> = withContext(NonCancellable) {
        val group = waiting.toList()
        waiting.clear()
        val named = group.mapNotNull { book ->
            (if (book.copy == null) book.info else storage.addOwnCopy(book.info, book.copy))?.let { book to it }
        }
        val isSaved = library.awaitSaveNewBooks(named.map { (book, info) -> info to book.cover })
        val saved = HashMap<ReadBook, BookInfo>()
        for ((index, entry) in named.withIndex()) {
            val (book, info) = entry
            if (isSaved[index]) saved[book] = info else if (book.copy != null) info.fileInfo.address?.let(storage::undoAdd)
        }
        group.map { book ->
            val info = saved[book]
            if (info != null) {
                if (book.isDecrypted) decryption.recordSource(book.item.address.toText(), info.fileInfo.pathNameWA.orEmpty())
                if (book.before.isNotEmpty()) followLastBook(book.before, info)
            }
            val status = if (info == null) ItemStatus.SaveFailed else if (book.isKnown || book.before.isNotEmpty()) ItemStatus.Updated else ItemStatus.Ok
            book.item to ImportResult(status, book.info.encryption)
        }
    }

    /** The book that is read now is remembered by its path. */
    private suspend fun followLastBook(before: List<BookInfo>, moved: BookInfo) {
        val lastPath = library.awaitCurrentBook()
        val newPath = moved.fileInfo.pathNameWA ?: return
        if (lastPath.isNotEmpty() && before.any { it.fileInfo.pathNameWA == lastPath }) library.awaitSetCurrentBook(newPath)
    }

    /** What still waits is forgotten. */
    suspend fun close() = withContext(NonCancellable) {
        for (book in waiting) book.copy?.let(storage::discard)
        waiting.clear()
        document?.let { BackgroundThread.await { it.recycle() } }
        document = null
    }

    private companion object {
        val log = SRLog.create("bookimport")
    }
}
