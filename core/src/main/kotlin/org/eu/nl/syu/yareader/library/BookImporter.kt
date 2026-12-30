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

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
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
 * Only [prepare] can be used for many at once.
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
     * The file of a book is ready for [read]: opened, copied if the app gets one of its own, and it is known what is in it.
     *
     * @property result if it is no book, or can't be read
     * @property fingerprint of the file, if that is known already
     */
    class PreparedBook internal constructor(
        internal val item: ImportItem,
        internal val result: ImportResult? = null,
        internal val file: BookHandle? = null,
        internal var copy: PreparedCopy? = null,
        internal val fingerprint: String? = null,
        internal val encryption: BookEncryption? = null,
    )

    /** For a file that is not to be looked at. */
    fun refused(item: ImportItem, status: ItemStatus) = PreparedBook(item, ImportResult(status))

    /**
     * Does what needs no other book, no engine and no library, so many files can be prepared at once, on any threads.
     * What it returns has to be given to [read] or [discard].
     *
     * @param isStopped nobody wants the book any more. It may be a big one
     */
    fun prepare(item: ImportItem, way: Way, isStopped: () -> Boolean = { false }): PreparedBook {
        SyncFolderRules.whyNotBook(item.name)?.let { return refused(item, it) }
        if (DocumentFormat.byExtension(item.name) == DocumentFormat.PDF && !isPdfSupported) return refused(item, ItemStatus.PdfNotSupported)
        var book: PreparedBook? = null
        val failure = attempt(item) {
            when (val opened = storage.open(item.address)) {
                is OpenResult.Opened -> null.also { book = if (way == Way.COPY) prepareCopy(item, opened.book, isStopped) else prepareLink(item, opened.book) }
                is OpenResult.Failed -> throw opened.cause
                else -> ImportResult(ItemStatus.ReadFailed)
            }
        }
        return book ?: PreparedBook(item, failure)
    }

    /** Another app has to give its file only once, and what is examined is what will be kept. */
    private fun prepareCopy(item: ImportItem, file: BookHandle, isStopped: () -> Boolean): PreparedBook = file.use {
        val size = file.parts().size.takeIf { it > 0 }
        val copy = file.stream().use { storage.prepareCopy(StoppableStream(it, isStopped), size) }
        var kept: BookHandle? = null
        var isGood = false
        try {
            kept = PlainFile(copy.file, file.name)
            val encryption = EncryptionDetector.detect(kept.parts(), item.address.entryInArchive)
            PreparedBook(item, null, kept, copy, copy.fingerprint, encryption).also { isGood = true }
        } finally {
            if (!isGood) {
                kept?.close()
                storage.discard(copy)
            }
        }
    }

    private fun prepareLink(item: ImportItem, file: BookHandle): PreparedBook {
        var isGood = false
        try {
            val encryption = EncryptionDetector.detect(file.parts(), item.address.entryInArchive)
            // Of an archive the engine wants the one of the book in it
            val isArchive = item.address.entryInArchive != null || item.name.endsWith(".zip", ignoreCase = true)
            val fingerprint = if (isArchive || file.forEngine() is EngineInput.InMemory) null else file.stream().use(::fingerprintOf)
            return PreparedBook(item, null, file, null, fingerprint, encryption).also { isGood = true }
        } finally {
            if (!isGood) file.close()
        }
    }

    private class StoppableStream(source: InputStream, private val isStopped: () -> Boolean) : FilterInputStream(source) {
        override fun read(b: ByteArray, off: Int, len: Int): Int =
            if (isStopped()) throw IOException("the import was stopped") else super.read(b, off, len)
    }

    /** For a book of [prepare] that isn't wanted any more. */
    fun discard(book: PreparedBook) {
        book.file?.close()
        book.copy?.let(storage::discard)
        book.copy = null
    }

    /** [prepare] and [read] in one. */
    suspend fun read(item: ImportItem, way: Way): ImportResult? = read(prepare(item, way))

    /**
     * @param prepared used up in any case
     * @param isKnown the library has a book of this address, which is only read again
     * @param isInPlace whether a book of the library still has its file. If not, this file takes its place
     * @return null if the book is good and waits for [save]
     */
    suspend fun read(prepared: PreparedBook, isKnown: Boolean = false, isInPlace: (BookInfo) -> Boolean = storage::hasFileOf): ImportResult? = try {
        prepared.result ?: attempt(prepared.item) { readPrepared(prepared, prepared.file!!, isKnown, isInPlace) }
    } finally {
        discard(prepared)
    }

    private inline fun attempt(item: ImportItem, action: () -> ImportResult?): ImportResult? = try {
        action()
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

    private suspend fun readPrepared(book: PreparedBook, file: BookHandle, isKnown: Boolean, isInPlace: (BookInfo) -> Boolean): ImportResult? {
        val item = book.item
        val twins = Twins()
        if (book.copy != null && isDuplicate(twins.of(book.fingerprint), book.fingerprint, isInPlace)) return ImportResult(ItemStatus.SkippedCopy)
        var encryption = book.encryption
        var isDecrypted = false
        if (encryption != null && encryption.isEncrypted) {
            // An extension would get the whole archive, and the book would take its place
            val decrypted = if (item.address.entryInArchive == null && decryption.happensOnImport(encryption)) {
                // The library has it with an encrypted file. A decrypted copy must not become a second book
                if (isKnown) return decryptKnown(item, encryption)
                decryption.decryptForImport(encryption, file) { plain -> plain.inputStream().use { storage.prepareCopy(it, plain.length()) } }
            } else null
            if (decrypted != null) {
                book.copy?.let(storage::discard)
                book.copy = decrypted
                encryption = BookEncryption.None
                isDecrypted = true
                if (isDuplicate(twins.of(decrypted.fingerprint), decrypted.fingerprint, isInPlace)) return ImportResult(ItemStatus.SkippedCopy)
            } else if (decryption.skipsEncrypted()) {
                // Nothing could take the encryption off, and the user doesn't want it
                return ImportResult(ItemStatus.Encrypted, encryption)
            }
        }
        val input = book.copy?.let { EngineInput.OnDisk(it.file, it.fingerprint) } ?: file.forEngine().withFingerprint(book.fingerprint)
        val loaded = BackgroundThread.await { load(input, file.name, item.address) }
            ?: return ImportResult(if (encryption.isEncrypted) ItemStatus.Encrypted else ItemStatus.Failed, encryption)
        loaded.info.encryption = encryption
        // Only now is the fingerprint of a book in an archive known
        val fingerprint = loaded.info.fileInfo.fingerprint
        // If the file was moved, the database recognizes it and keeps the reading data
        val before = if (isKnown) emptyList() else twins.of(fingerprint)
        if (!isKnown && isDuplicate(before, fingerprint, isInPlace)) return ImportResult(ItemStatus.SkippedCopy, encryption)
        waiting.add(ReadBook(item, loaded.info, loaded.cover, book.copy, isDecrypted, isKnown, before))
        book.copy = null
        return null
    }

    private fun EngineInput.withFingerprint(fingerprint: String?) = when (this) {
        is EngineInput.OnDisk -> EngineInput.OnDisk(file, fingerprint)
        is EngineInput.Opened -> EngineInput.Opened(descriptor, fingerprint)
        is EngineInput.InMemory -> this
    }

    /** The books of the library with the same contents. The file and the book in it are mostly the same, so it is only asked once. */
    private inner class Twins {
        private var fingerprint: String? = null
        private var books = emptyList<BookInfo>()

        suspend fun of(fingerprint: String?): List<BookInfo> {
            if (fingerprint.isNullOrEmpty()) return emptyList()
            if (fingerprint != this.fingerprint) books = library.awaitFindBooksByFingerprint(fingerprint)
            this.fingerprint = fingerprint
            return books
        }
    }

    /** Whether the library, or what will be saved, has a book of the same contents and its file. */
    private fun isDuplicate(twins: List<BookInfo>, fingerprint: String?, isInPlace: (BookInfo) -> Boolean): Boolean =
        !fingerprint.isNullOrEmpty() && (waiting.any { it.info.fileInfo.fingerprint == fingerprint } || twins.any(isInPlace))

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
