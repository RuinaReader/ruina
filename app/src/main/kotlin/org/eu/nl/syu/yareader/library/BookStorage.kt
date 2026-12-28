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
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookAddress.Place

sealed interface OpenResult {
    class Opened(val book: BookHandle) : OpenResult
    data object NotThere : OpenResult
    data object NoAccess : OpenResult
    class Failed(val cause: Exception) : OpenResult
}

/**
 * Finds and opens the files of books, wherever they are. Not for the main thread: it can take a while.
 *
 * @param ownFolder the copies that belong to the app.
 * @param library the folder of the user, null if none has been chosen.
 * @param outside opens what another app has given, where there is such a thing.
 * @param mayLookAt whether the app is allowed to know which files are there, outside of its own folder.
 */
class BookStorage(
    private val ownFolder: File,
    private val library: () -> FolderAccess?,
    private val outside: ((address: String) -> BookHandle)? = null,
    private val mayLookAt: (File) -> Boolean = { true },
) {
    fun find(address: BookAddress): FileState = when (val place = address.place) {
        is Place.InLibrary -> library()?.let { findInLibrary(it, place.path) } ?: FileState.NO_ACCESS
        is Place.OnDevice -> findOnDevice(File(place.path))
        // It is never known to be gone: another app may only not give it any more
        is Place.FromOutside -> try {
            openFromOutside(place.address).close()
            FileState.FOUND
        } catch (_: IOException) {
            FileState.NO_ACCESS
        }
        is Place.Nowhere -> FileState.NOT_THERE
    }

    fun open(address: BookAddress): OpenResult = try {
        OpenResult.Opened(
            when (val place = address.place) {
                is Place.InLibrary -> openInLibrary(library() ?: return OpenResult.NoAccess, place.path)
                is Place.OnDevice -> PlainFile(File(place.path))
                is Place.FromOutside -> openFromOutside(place.address)
                is Place.Nowhere -> return OpenResult.NotThere
            }
        )
    } catch (e: IOException) {
        // Only now is it worth the time to find out why
        when (find(address)) {
            FileState.NOT_THERE -> OpenResult.NotThere
            FileState.NO_ACCESS -> OpenResult.NoAccess
            FileState.FOUND -> OpenResult.Failed(e)
        }
    }

    /** For those who read once and don't care why that isn't possible. */
    fun <T> read(address: BookAddress, use: (BookHandle) -> T): T? {
        try {
            when (val result = open(address)) {
                is OpenResult.Opened -> return result.book.use(use)
                is OpenResult.Failed -> log.error("cannot open '$address'", result.cause)
                else -> log.warn("cannot open '$address': $result")
            }
        } catch (e: IOException) {
            log.error("cannot read '$address'", e)
        } catch (_: OutOfMemoryError) {
            log.error("'$address' is too big for the memory of this device")
        }
        return null
    }

    private fun findInLibrary(folder: FolderAccess, path: String): FileState {
        for (candidate in candidates(path)) {
            val state = folder.find(candidate)
            if (state != FileState.NOT_THERE) return state
        }
        // Without it, this may be the empty place of a drive that isn't there
        return if (folder.hasFolder(SyncFolder.BOOKS)) FileState.NOT_THERE else FileState.NO_ACCESS
    }

    private fun openInLibrary(folder: FolderAccess, path: String): BookHandle {
        var failure: IOException? = null
        for (candidate in candidates(path)) {
            try {
                return folder.open(candidate)
            } catch (e: IOException) {
                if (failure == null) failure = e
            }
        }
        throw failure!!
    }

    /** A book that is listed below "files" may lie directly in the chosen folder. */
    private fun candidates(path: String) = listOf(path, path.removePrefix("${SyncFolder.BOOKS}/")).distinct()

    private fun findOnDevice(file: File): FileState {
        val state = file.state()
        return when {
            state == FileState.FOUND -> state
            file.path.startsWith(ownFolder.path + File.separator) -> if (file.exists()) FileState.NO_ACCESS else FileState.NOT_THERE
            // To an app without permission, the files of others look as if they were not there
            !mayLookAt(file) -> FileState.NO_ACCESS
            else -> state
        }
    }

    private fun openFromOutside(address: String): BookHandle =
        outside?.invoke(address) ?: throw IOException("there are no other apps that give files")

    private companion object {
        val log = SRLog.create("bookstorage")
    }
}
