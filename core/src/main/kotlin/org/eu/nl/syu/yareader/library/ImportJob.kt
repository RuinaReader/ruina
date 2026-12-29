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

import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitLoadBookPaths
import org.eu.nl.syu.yareader.db.awaitRecordMissingBooks
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.extensions.BookExtensions
import org.eu.nl.syu.yareader.extensions.ExtensionFulfillResult
import org.eu.nl.syu.yareader.library.BookImporter.Way
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.isEncrypted

/**
 * One import of many files. What was imported before it is stopped stays in the library.
 *
 * As [BookImporter], it must not run on one of the queues.
 *
 * @param temporary a folder for files that are only needed for a moment
 */
class ImportJob(
    private val storage: BookStorage,
    private val library: LibraryAccess,
    private val extensions: BookExtensions,
    private val decryption: BookDecryption,
    private val sources: DecryptedSources,
    private val temporary: File,
    private val isPdfSupported: Boolean,
    private val listener: ImportListener,
) {
    /**
     * What a search of the library folder has found.
     *
     * @property isComplete false if some folder could not be read, or none is chosen
     * @property missingChanged how many books have lost their file, or got it back
     * @property signature see [LibraryScan.signature]; empty if it must be searched again anyway
     */
    class LibraryResult(val isComplete: Boolean, val isCanceled: Boolean, val missingChanged: Int = 0, val signature: String = "")

    private val importer = BookImporter(storage, library, decryption, isPdfSupported)
    private var waitingSince = TimeSource.Monotonic.markNow()

    /** The app gets copies of its own. A download ticket is redeemed, and the book it stands for is imported in its place. */
    suspend fun copyBooks(items: List<ImportItem>) {
        listener.onFound(items.size)
        extensions.awaitLoaded()
        val kinds = extensions.fulfillableKinds()
        forEach(items) { item ->
            val kind = item.name.substringAfterLast('.', "").lowercase()
            if (kind in kinds) copyBookOfTicket(item, kind) else importer.read(item, Way.COPY)
        }
    }

    /** The books stay in this [folder], which is not the library folder. Each book of an archive is one of its own. */
    suspend fun linkBooks(folder: File) {
        val files = PlainFolder(folder).let { access ->
            val found = access.allFiles(listener::isStopRequested)
            if (!found.isComplete) listener.onError(ImportError.NoPermissions)
            found.files.mapNotNull { access.localFile(it.path)?.absoluteFile }
        }
        val items = files.flatMap { file -> booksOfArchive(file).ifEmpty { listOf(ImportItem(storage.addressOf(file), file.path, file.name)) } }
        listener.onFound(items.size)
        val known = library.awaitLoadBookPaths().mapTo(HashSet(), BookAddress::parse)
        forEach(items) { item -> if (item.address in known) ImportResult(ItemStatus.SkippedCopy) else importer.read(item, Way.LINK) }
    }

    private suspend fun booksOfArchive(file: File): List<ImportItem> {
        if (!file.name.endsWith(".zip", ignoreCase = true)) return emptyList()
        return BackgroundThread.await { ReaderEngines.active.getArchiveItems(file.path) }.map {
            val address = BookAddress(BookAddress.Place.OnDevice(file.path), it.name)
            ImportItem(address, address.toText(), it.name.substringAfterLast('/'))
        }
    }

    /**
     * Adds new books of the library folder, and finds out which have lost their file.
     *
     * @param folderId tells it from other folders
     * @param isForced reads the books again that are already in the library
     * @param isBeingWritten whether another program hasn't finished this file. It is a book when it is searched the next time
     */
    suspend fun searchLibraryFolder(folderId: String, isForced: Boolean = false, isBeingWritten: (FolderEntry) -> Boolean = { false }): LibraryResult {
        val scan = storage.scan(listener::isStopRequested)
        if (scan == null || !scan.isComplete) listener.onError(ImportError.NoPermissions)
        if (scan == null) return LibraryResult(isComplete = false, isCanceled = false)
        val files = scan.books.associateBy { BookAddress.inLibrary(it.path) }
        log.info("${files.size} books found in the library folder, complete=${scan.isComplete}, stopped=${scan.isStopped}")
        listener.onFound(files.size)

        // For a book inside an archive, the library stores the path of the archive and of the book in it
        val libraryPaths = library.awaitLoadBookPaths()
        val known = libraryPaths.mapTo(HashSet()) { BookAddress.parse(it).file }
        // Encrypted files whose decrypted book is in the library already. Reading one again would only decrypt it again, or
        // add the encrypted book beside the decrypted one. Not even when asked to read everything again.
        val decrypted = sources.stillInLibrary(libraryPaths)
        // Looking for each file would be slow. But what is in a folder that can't be read is not gone
        val isInPlace = { book: BookInfo ->
            val address = book.fileInfo.address
            address != null && (address.file in files || !(address.isInLibrary && scan.isComplete) && storage.hasFileOf(book))
        }
        var isUnfinished = false
        val items = files.map { (address, file) -> ImportItem(address, address.toText(), file.name, file.size) }
        val isStopped = !forEach(items) { item ->
            val isDecryptedSource = item.address.toNormalText() in decrypted
            val isKnown = item.address in known
            when {
                isDecryptedSource || isKnown && !isForced -> ImportResult(ItemStatus.SkippedCopy)
                isBeingWritten(files.getValue(item.address)) -> ImportResult(ItemStatus.Unprocessed).also { isUnfinished = true }
                else -> importer.read(item, Way.LINK, isKnown, isInPlace)
            }
        }
        if (scan.isStopped && !isStopped) listener.onError(ImportError.Canceled)
        if (isStopped || scan.isStopped) return LibraryResult(scan.isComplete, isCanceled = true)
        val missingChanged = if (scan.isConclusive) updateMissingBooks(files.keys) else 0
        if (missingChanged > 0) log.info("$missingChanged books have lost their file or have it again")
        return LibraryResult(scan.isComplete, false, missingChanged, if (isUnfinished) "" else scan.signature(folderId))
    }

    private suspend fun updateMissingBooks(found: Set<BookAddress>): Int =
        library.awaitRecordMissingBooks(findMissingChanges(storage, library.awaitBookList(BooksSorting(), BookFilters()), found))

    /** @return false if it was stopped */
    private suspend fun forEach(items: List<ImportItem>, read: suspend (ImportItem) -> ImportResult?): Boolean {
        try {
            for (item in items) {
                currentCoroutineContext().ensureActive()
                if (listener.isStopRequested()) {
                    save()
                    listener.onError(ImportError.Canceled)
                    return false
                }
                listener.onStarted(item.label)
                if (importer.waitingCount == 0) waitingSince = TimeSource.Monotonic.markNow()
                read(item)?.let { finish(item, it) }
                // The covers of a group are in memory, and the user wants to see that something happens
                if (importer.waitingCount >= GROUP_SIZE || importer.waitingCount > 0 && waitingSince.elapsedNow() > GROUP_TIME) save()
            }
            save()
            return true
        } finally {
            importer.close()
        }
    }

    private suspend fun save() {
        if (importer.waitingCount > 0) for ((item, result) in importer.save()) finish(item, result)
    }

    private fun finish(item: ImportItem, result: ImportResult) {
        result.encryption?.takeIf { it.isEncrypted }?.let { listener.onEncrypted(item.label, it) }
        listener.onFinished(item.label, result.status)
    }

    /**
     * The app knows nothing of any kind of ticket: a file is a ticket when the extension of its name is a kind that an
     * installed extension declares in "fulfills".
     */
    private suspend fun copyBookOfTicket(item: ImportItem, kind: String): ImportResult? {
        val folder = File(temporary, "ticket-${System.nanoTime()}").apply { mkdirs() }
        try {
            val book = redeem(item, kind, folder) ?: return ImportResult(ItemStatus.TicketFailed)
            return importer.read(ImportItem(BookAddress(BookAddress.Place.OnDevice(book.absolutePath)), item.label, book.name), Way.COPY)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error("cannot redeem the ticket '${item.label}'", e)
            return ImportResult(ItemStatus.TicketFailed)
        } finally {
            folder.deleteRecursively()
        }
    }

    /** @return the book the ticket stood for, in [folder], or null if no extension could get it. */
    private suspend fun redeem(item: ImportItem, kind: String, folder: File): File? {
        val ticket = File(folder, "ticket")
        val output = File(folder, "book")
        storage.read(item.address) { file -> file.stream().use { source -> ticket.outputStream().use { source.copyTo(it) } } } ?: return null
        when (val result = extensions.fulfillBook(kind, ticket, output)) {
            is ExtensionFulfillResult.Success -> {
                // The engine goes by the extension of the name, so the book is given a proper one
                val book = File(folder, bookFileName(result.suggestedName, output, item))
                if (!output.renameTo(book)) throw IOException("cannot rename $output")
                return book
            }
            is ExtensionFulfillResult.Failed -> log.info("${result.extensionId} could not redeem '${item.label}': ${result.reason}")
            ExtensionFulfillResult.NotHandled -> log.info("no extension took the ticket '${item.label}'")
        }
        return null
    }

    /** What a redeemed book is called: the extension's suggestion if it makes sense, else the ticket's name. */
    private fun bookFileName(suggested: String?, book: File, ticket: ImportItem): String {
        val clean = suggested?.trim()?.takeIf { it.isNotEmpty() && '/' !in it && '\\' !in it && it != "." && it != ".." }
        if (clean != null && (DocumentFormat.byExtension(clean) ?: DocumentFormat.NONE) != DocumentFormat.NONE) return clean
        val base = (clean ?: ticket.name).substringBeforeLast('.').ifEmpty { "book" }
        return if (shapeOf(book) == BookShape.Mobipocket) "$base.mobi" else "$base.epub"
    }

    private companion object {
        val log = SRLog.create("import")
        const val GROUP_SIZE = 10
        val GROUP_TIME = 1.seconds
    }
}
