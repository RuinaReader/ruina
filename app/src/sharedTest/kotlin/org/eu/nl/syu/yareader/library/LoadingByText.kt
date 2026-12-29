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
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo

// Short ways for tests to open a book without a storage

/** Opens a normal file, or the book in an archive that the [address] names. */
fun EngineDocument.loadDocument(address: String, metadataOnly: Boolean = false): Boolean {
    val book = BookAddress.parse(address)
    val file = File(book.file.toText())
    return loadDocument(EngineInput.OnDisk(file), file.name, book.entryInArchive, metadataOnly)
}

/** Opens what was read from the [address]. If that is an archive, the engine chooses the book in it. */
fun EngineDocument.loadDocument(data: ByteArray, address: String, metadataOnly: Boolean = false): Boolean =
    loadDocument(EngineInput.InMemory(data), address.substringAfterLast('/'), null, metadataOnly)

/** Fills in what the engine has found in the book, and where that is. */
fun EngineDocument.updateBookInfo(info: BookInfo, address: String, genres: GenresCollection? = null) =
    updateBookInfo(info, BookAddress.parse(address), address.substringAfterLast('/'), genres)
