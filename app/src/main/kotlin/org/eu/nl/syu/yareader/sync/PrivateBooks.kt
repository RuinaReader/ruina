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

import android.content.Context
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitSetCurrentBook
import org.eu.nl.syu.yareader.db.awaitUpdateBookPath
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.ObjectInputStream

/**
 * Books that were opened from another app, or copied into the library, are kept where only this app can see
 * them. To reach the other devices they have to be in the shared folder.
 */
internal object PrivateBooks {
    private val log = SRLog.create("privatebooks")

    fun folder(context: Context): File = context.getDir("books", Context.MODE_PRIVATE)

    /** The original is only deleted when its copy is the same to the last byte and the library knows about it. */
    suspend fun move(context: Context, store: SyncStore, database: DBServiceAccessor, isOpen: (BookInfo) -> Boolean) {
        val folder = folder(context)
        if (folder.list().isNullOrEmpty()) return
        val prefix = folder.absolutePath + File.separator
        val books = database.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
            .filter { it.fileInfo.pathNameWA?.startsWith(prefix) == true && !it.fileInfo.fingerprint.isNullOrEmpty() }
        for (book in books) {
            if (isOpen(book)) continue
            val path = book.fileInfo.pathNameWA!!
            val source = File(BookAddress.parse(path).file.toText())
            if (!source.isFile) continue
            // Several records of one file would get the same path
            if (books.count { it.fileInfo.fingerprint == book.fileInfo.fingerprint } > 1) continue
            try {
                moveBook(store, database, book, path, source)
            } catch (e: IOException) {
                log.error("cannot move '${source.name}' to the shared folder", e)
            }
        }
    }

    private suspend fun moveBook(store: SyncStore, database: DBServiceAccessor, book: BookInfo, path: String, source: File) {
        val name = store.addBook(source, nameFor(book, source.name))
        val isSame = store.openBook(name)?.use { Utils.calcSHA256(it) }.let { !it.isNullOrEmpty() && it == Utils.calcSHA256(source) }
        val address = BookAddress.inLibrary("${SyncFolder.BOOKS}/$name")
        val inside = BookAddress.parse(path).entryInArchive
        val newPath = (if (inside == null) address else address.withEntry(inside)).toText()
        if (!isSame || !database.awaitUpdateBookPath(book.fileInfo.fingerprint!!, newPath, BookAddress.inLibrary(SyncFolder.BOOKS).toText(), if (inside == null) name else book.fileInfo.fileName)) {
            log.error("the copy of '${source.name}' can't be used, the original stays")
            store.deleteBook(name)
            return
        }
        if (database.awaitCurrentBook() == path) database.awaitSetCurrentBook(newPath)
        if (!source.delete()) log.warn("cannot delete '${source.name}'")
        log.info("'${source.name}' is in the shared folder now, as '$name'")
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
        while (short.toByteArray().size > MAX_NAME_BYTES) short = short.dropLast(1)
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
