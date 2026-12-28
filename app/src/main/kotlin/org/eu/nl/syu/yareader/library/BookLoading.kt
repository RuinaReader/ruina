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
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.EngineInput
import org.eu.nl.syu.yareader.engine.LoadedFile
import org.eu.nl.syu.yareader.engine.ReaderEngine
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo

// Between the addresses of books and the engine, which knows files only

/** Opens a normal file, or the book in an archive that the [address] names. */
fun EngineDocument.loadDocument(address: String, metadataOnly: Boolean = false): Boolean {
    val book = BookAddress.parse(address)
    val file = File(book.file.toText())
    return loadDocument(EngineInput.OnDisk(file), file.name, book.entryInArchive, metadataOnly)
}

/** Opens what was read from the [address]. If that is an archive, the engine chooses the book in it. */
fun EngineDocument.loadDocument(data: ByteArray, address: String, metadataOnly: Boolean = false): Boolean =
    loadDocument(EngineInput.InMemory(data), address.substringAfterLast('/'), null, metadataOnly)

/** Opens a book of [address] that [BookStorage] has given. */
fun EngineDocument.loadDocument(book: BookHandle, address: BookAddress, metadataOnly: Boolean = false): Boolean =
    loadDocument(book.forEngine(), book.name, address.entryToOpen, metadataOnly)

/** In an archive of the library folder there is only one book for the app: the one that the engine chooses by itself. */
internal val BookAddress.entryToOpen: String? get() = if (isInLibrary) null else entryInArchive

/** Fills in what the engine has found in the book, and where that is. */
fun EngineDocument.updateBookInfo(info: BookInfo, address: String, genres: GenresCollection? = null) =
    updateBookInfo(info, BookAddress.parse(address), address.substringAfterLast('/'), genres)

/** @param name of the file: the address of one from another app doesn't have it */
fun EngineDocument.updateBookInfo(info: BookInfo, address: BookAddress, name: String, genres: GenresCollection? = null) {
    updateBookInfo(info, genres)
    getLoadedFile()?.let { info.fileInfo.setLoaded(address, name, it) }
}

fun ReaderEngine.getBookCoverData(book: BookHandle, address: BookAddress): ByteArray? =
    getBookCoverData(book.forEngine(), book.name, address.entryToOpen)

internal fun FileInfo.setLoaded(address: BookAddress, name: String, file: LoadedFile) {
    val entry = file.entryInArchive
    size = file.size
    packSize = file.packedSize
    arcSize = file.archiveSize
    this.address = if (entry != null) address.withEntry(entry) else address
    fileName = entry ?: name
    dirPath = if (entry != null) "" else address.toText().substringBeforeLast('/', "")
}
