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

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.ObjectOutputStream
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo

private val log = SRLog.create("owncopies")

/**
 * Copies a book into the folder of the app.
 *
 * @param book what the engine has found in [source]
 * @param size of the [source], if it is known
 * @return the same book with the address of the copy, not saved yet; null if that failed, and then there is no copy either
 */
fun BookStorage.addOwnCopy(book: BookInfo, source: InputStream, size: Long? = null): BookInfo? = addOwnCopy(book) { prepareCopy(source, size) }

/** As above, with a copy that is there already. It is used up in any case. */
fun BookStorage.addOwnCopy(book: BookInfo, copy: PreparedCopy): BookInfo? = addOwnCopy(book) { copy }

private inline fun BookStorage.addOwnCopy(book: BookInfo, prepare: () -> PreparedCopy): BookInfo? = try {
    val copy = prepare()
    if (copy.file.length() > 0) {
        val address = add(copy, nameOfOwnCopy(book))
        copyOf(book, File(address.toText()), address, copy.fingerprint)
    } else {
        log.error("the file of '$book' is empty")
        discard(copy)
        null
    }
} catch (e: Exception) {
    log.error("cannot copy '$book'", e) // Also what another app has done wrong while it was read
    null
}

private fun copyOf(book: BookInfo, file: File, place: BookAddress, fingerprint: String): BookInfo {
    val copy = BookInfo(book)
    val info = copy.fileInfo
    val entry = if (info.isArchive) info.pathName else null
    if (entry != null) {
        info.address = place.withEntry(entry)
        info.arcSize = file.length()
    } else {
        info.address = place
        info.fileName = file.name
        info.dirPath = file.parent
        info.modificationTime = file.lastModified()
        info.size = file.length()
    }
    if (info.fingerprint.isNullOrBlank()) info.fingerprint = fingerprint
    // Inside the app it is only called by its fingerprint
    book.fileInfo.fileName?.let { copy.extraData = originalName(it) }
    val mode = ReaderEngines.active.defaultRenderingMode
    copy.domVersion = mode.domVersion
    copy.blockRenderingFlags = mode.blockRenderingFlags
    return copy
}

/** As in "0820651.epub", the beginning of the fingerprint. */
private fun nameOfOwnCopy(book: BookInfo): String {
    val fingerprint = book.fileInfo.fingerprint.orEmpty().substringAfter(':')
    val stem = if (fingerprint.length > 7) fingerprint.take(7) else "ts-${Utils.timeStamp()}"
    // Of an archive only the kind of the book in it is known
    return stem + book.format.extensions.firstOrNull().orEmpty() + if (book.fileInfo.isArchive) ".zip" else ""
}

private fun originalName(name: String): ByteArray = ByteArrayOutputStream().also { bytes ->
    ObjectOutputStream(bytes).use { it.writeObject(hashMapOf(BookInfo.EXTRA_ORIGINAL_FILENAME to name)) }
}.toByteArray()
