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
package org.eu.nl.syu.yareader.sync

import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitSetCurrentBook
import org.eu.nl.syu.yareader.db.awaitUpdateBookPath
import org.eu.nl.syu.yareader.library.BookHandle
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.DeleteResult
import org.eu.nl.syu.yareader.library.FileState
import org.eu.nl.syu.yareader.library.OpenResult
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.ObjectInputStream
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Books that were opened from another app, copied into the library or decrypted are kept where only this app can see
 * them. To reach the other devices they have to be in the shared folder.
 */
object PrivateBooks {
    private val log = SRLog.create("privatebooks")

    /**
     * The original is only deleted when its copy is the same to the last byte and the library knows about it.
     *
     * @param isOpen whether somebody uses the book. It is asked on the main thread, where books are opened.
     * @param onMoved from one address to the other, before the original is deleted
     */
    suspend fun move(
        storage: BookStorage,
        database: LibraryAccess,
        isOpen: (BookInfo) -> Boolean,
        onMoved: (BookAddress, BookAddress) -> Unit,
        allBooks: List<BookInfo>? = null
    ): Boolean {
        val books = (allBooks ?: database.awaitBookList(BooksSorting(), BookFilters())).filter { book -> book.fileInfo.address?.let(storage::isOwn) == true }
        if (books.isEmpty()) return false
        val fpCounts = HashMap<String, Int>(books.size)
        val fileCounts = HashMap<BookAddress, Int>(books.size)
        for (book in books) {
            book.fileInfo.fingerprint?.ifEmpty { null }?.let { fpCounts[it] = (fpCounts[it] ?: 0) + 1 }
            book.fileInfo.address?.file?.let { fileCounts[it] = (fileCounts[it] ?: 0) + 1 }
        }
        var moved = false
        for (book in books) {
            val address = book.fileInfo.address ?: continue
            val fingerprint = book.fileInfo.fingerprint?.ifEmpty { null } ?: continue
            if (isOpen(book) || storage.find(address) != FileState.FOUND) continue
            // Several records of one file would get the same path, and those of one archive would lose it
            if ((fpCounts[fingerprint] ?: 0) > 1 || (fileCounts[address.file] ?: 0) > 1) continue
            try {
                // Being stopped halfway would leave two files
                if (withContext(NonCancellable) { moveBook(storage, database, book, address, fingerprint, isOpen, onMoved) }) moved = true
            } catch (e: IOException) {
                log.error("cannot move '$address' to the shared folder", e)
            }
        }
        return moved
    }

    @Throws(IOException::class)
    private suspend fun moveBook(
        storage: BookStorage, database: LibraryAccess, book: BookInfo, address: BookAddress, fingerprint: String,
        isOpen: (BookInfo) -> Boolean, onMoved: (BookAddress, BookAddress) -> Unit,
    ): Boolean {
        val copy = storage.use(address) { storage.add(it.stream(), nameFor(book, it.name), BookStorage.Target.Library(), it.parts().size) }
        val new = address.entryInArchive?.let(copy::withEntry) ?: copy
        var isMoved = false
        try {
            val isSame = contentsOf(storage, copy).let { it.isNotEmpty() && it == contentsOf(storage, address) }
            // Copying takes a while, and the book may have been opened since. Nobody can do that between the question and
            // the change: both are on the main thread, and whoever opens it then finds it at the new place.
            isMoved = isSame && withContext(TaskQueues.main.asDispatcher()) {
                !isOpen(book) && database.awaitUpdateBookPath(
                    fingerprint, new.toText(), copy.toText().substringBeforeLast('/'),
                    if (address.entryInArchive == null) copy.toText().substringAfterLast('/') else book.fileInfo.fileName,
                )
            }
        } finally {
            if (!isMoved) {
                log.warn("'$address' stays where it is")
                storage.undoAdd(copy)
            }
        }
        if (!isMoved) return false
        if (database.awaitCurrentBook() == address.toText()) database.awaitSetCurrentBook(new.toText())
        onMoved(address, new)
        if (storage.delete(address) != DeleteResult.DONE) log.warn("cannot delete '$address'")
        log.info("'$address' is in the shared folder now, as '$new'")
        return true
    }

    @Throws(IOException::class)
    private fun contentsOf(storage: BookStorage, address: BookAddress): String =
        storage.use(address) { book -> book.stream().use { Utils.calcSHA256(it) } }

    @Throws(IOException::class)
    private fun <T> BookStorage.use(address: BookAddress, use: (BookHandle) -> T): T = when (val result = open(address)) {
        is OpenResult.Opened -> result.book.use(use)
        is OpenResult.Failed -> throw result.cause
        else -> throw IOException("cannot open '$address'")
    }

    /** The name the file had, or one made from the book: inside the app it is only called by its fingerprint. */
    private fun nameFor(book: BookInfo, privateName: String): String =
        fileName(originalName(book), book.title, book.authors.orEmpty(), privateName)

    internal fun fileName(original: String?, title: String?, authors: Collection<String>, privateName: String): String {
        val ending = if (privateName.contains('.')) privateName.substring(privateName.indexOf('.')) else ""
        val stem = original?.substringAfterLast('/')?.let { if (it.endsWith(ending, ignoreCase = true)) it.dropLast(ending.length) else it.substringBeforeLast('.') }
            // Some apps hand over a book under a name that says nothing
            ?.takeIf { name -> name.any(Char::isLetter) && !HASH.matches(name) }
            ?: listOfNotNull(title?.ifBlank { null }, authors.firstOrNull()?.ifBlank { null }).joinToString(" - ").ifEmpty { null }
            ?: privateName.removeSuffix(ending)
        val clean = stem.replace(FORBIDDEN, " ").replace(Regex("\\s+"), " ").trim(' ', '.')
        // Names may have 255 bytes, and other programs add something to them
        var short = clean
        while (short.toByteArray().size > MAX_NAME_BYTES) {
            val drop = if (short.length >= 2 && short.last().isLowSurrogate() && short[short.length - 2].isHighSurrogate()) 2 else 1
            short = short.dropLast(drop)
        }
        return short.trimEnd().ifEmpty { "book" } + ending
    }

    private fun originalName(book: BookInfo): String? = try {
        book.extraData?.let { data ->
            ObjectInputStream(ByteArrayInputStream(data)).use { (it.readObject() as? HashMap<*, *>)?.get(BookInfo.EXTRA_ORIGINAL_FILENAME) as? String }
        }
    } catch (_: Exception) {
        null
    }

    private const val MAX_NAME_BYTES = 180
    private val HASH = Regex("[0-9a-fA-F-]{16,}")
    private val FORBIDDEN = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
}
