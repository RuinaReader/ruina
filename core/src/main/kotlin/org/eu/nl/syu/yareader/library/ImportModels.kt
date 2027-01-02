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

import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption

/** What has become of a file that was to be imported. */
enum class ItemStatus {
    Ok,

    /** The library knew the book already. */
    Updated,
    Unprocessed,
    UnsupportedType,
    Failed,
    ReadFailed,
    SaveFailed,
    PdfNotSupported,
    SkippedCopy,
    Excluded,

    /** Not added because it is encrypted. */
    Encrypted,

    /** A download ticket that no extension could redeem for its book. */
    TicketFailed;

    val isInLibrary: Boolean get() = this == Ok || this == Updated
}

enum class ImportError {
    None,

    /** Another import is running, so this one has not begun. */
    Busy,
    Canceled,

    /** Some folder can't be read. What can is imported. */
    NoPermissions,
    ReadDataFailed,
}

enum class ImportKind { None, FolderCopy, FileCopy, FolderLink, LibraryFolder, ImportFonts }

/** An import as it is at one moment. */
data class ImportStatus(
    val kind: ImportKind = ImportKind.None,
    val isBusy: Boolean = false,
    val completed: Boolean = false,
    val canceled: Boolean = false,
    val currentItem: String = "",
    val processedItems: Map<String, ItemStatus> = emptyMap(),
    /** The encrypted ones among the [processedItems], whether they were added or not. */
    val encryptedItems: Map<String, BookEncryption> = emptyMap(),
    val percent: Int = 0,
    val addedCount: Int = 0,
    val skippedCount: Int = 0,
    val totalFiles: Int = 0,
    val lastError: ImportError = ImportError.None,
)

/** Whoever shows an import. */
interface ImportObserver {
    fun onStarted() = Unit
    fun onItemProcessing(item: String) = Unit
    fun onItemProcessed(item: String, status: ItemStatus) = Unit
    fun onProgress(percent: Int, addedCount: Int, skippedCount: Int, totalFiles: Int) = Unit
    fun onError(error: ImportError) = Unit
    fun onDone() = Unit
}

/** What an import tells while it runs, on its own thread. */
interface ImportListener {
    fun isStopRequested(): Boolean
    fun onFound(count: Int)

    /** @param item what the user knows the file by */
    fun onStarted(item: String)
    fun onEncrypted(item: String, encryption: BookEncryption)

    /** Can come later than the next [onStarted]: books are saved in groups. */
    fun onFinished(item: String, status: ItemStatus)
    fun onError(error: ImportError)

    /** The library has other books than before, and the import goes on. Not called after each book, and not at the end. */
    fun onLibraryChanged() = Unit
}

/**
 * A file that may become a book.
 *
 * @property address the only thing that says where it is
 * @property label what the user knows it by, different for each file of an import
 */
class ImportItem(val address: BookAddress, val label: String, val name: String, val size: Long? = null)
