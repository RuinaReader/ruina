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
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo

// Between the addresses of books, which are texts such as "/books/a.zip@/b.fb2", and the engine, which knows files only

private fun archiveOf(address: String) = address.substringBefore(FileInfo.ARC_SEPARATOR)

private fun entryOf(address: String): String? =
    address.substringAfter(FileInfo.ARC_SEPARATOR, "").ifEmpty { null }

private fun nameOf(path: String) = path.substringAfterLast('/')

/** Opens a normal file, or the book in an archive that the [address] names. */
fun EngineDocument.loadDocument(address: String, metadataOnly: Boolean = false): Boolean {
    val file = File(archiveOf(address))
    return loadDocument(EngineInput.OnDisk(file), file.name, entryOf(address), metadataOnly)
}

/** Opens what was read from the [address]. If that is an archive, the engine chooses the book in it. */
fun EngineDocument.loadDocument(data: ByteArray, address: String, metadataOnly: Boolean = false): Boolean =
    loadDocument(EngineInput.InMemory(data), nameOf(address), null, metadataOnly)

/** Fills in what the engine has found in the book, and where that is. */
fun EngineDocument.updateBookInfo(info: BookInfo, address: String, genres: GenresCollection? = null) {
    updateBookInfo(info, genres)
    getLoadedFile()?.let { info.fileInfo.setLoaded(address, it) }
}

fun ReaderEngine.getBookCoverData(address: String): ByteArray? {
    val file = File(archiveOf(address))
    return getBookCoverData(EngineInput.OnDisk(file), file.name, entryOf(address))
}

internal fun FileInfo.setLoaded(address: String, file: LoadedFile) {
    val entry = file.entryInArchive
    isArchive = entry != null
    size = file.size
    packSize = file.packedSize
    arcSize = file.archiveSize
    if (entry != null) {
        archiveName = archiveOf(address)
        pathName = entry
        fileName = entry
        dirPath = ""
    } else {
        archiveName = null
        pathName = address
        fileName = nameOf(address)
        dirPath = address.substringBeforeLast('/', "")
    }
}
