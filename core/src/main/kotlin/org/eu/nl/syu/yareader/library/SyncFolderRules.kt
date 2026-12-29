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

package org.eu.nl.syu.yareader.library

import java.security.MessageDigest
import org.eu.nl.syu.yareader.models.DocumentFormat

/**
 * Decides which parts of the sync folder can hold books.
 */
object SyncFolderRules {
    /** Folders the application creates at the top of the sync folder for its own data. */
    private val APP_FOLDERS = setOf("removed", "backup", "autobackup", "images", "audio", "logs")

    private val IGNORED_NAMES = setOf("index.txt", "info.txt", "0_index.txt", "readme.txt")

    fun shouldScanFolder(name: String, isTopLevel: Boolean): Boolean {
        if (name.startsWith("."))
            return false
        return !(isTopLevel && name.lowercase() in APP_FOLDERS)
    }

    fun isBook(name: String): Boolean {
        if (name.startsWith(".") || name.lowercase() in IGNORED_NAMES)
            return false
        val format = DocumentFormat.byExtension(name)
        return null != format && DocumentFormat.NONE != format
    }

    /**
     * The engine opens anything it does not recognize as plain text, damaged files included.
     * @return false if a book that is not a text file was opened as one
     */
    fun isExpectedFormat(name: String, openedAs: DocumentFormat): Boolean {
        return DocumentFormat.TXT != openedAs ||
                DocumentFormat.byExtension(name) !in FORMATS_THAT_ARE_NOT_TEXT
    }

    private val FORMATS_THAT_ARE_NOT_TEXT = setOf(
        DocumentFormat.EPUB,
        DocumentFormat.FB3,
        DocumentFormat.CHM,
        DocumentFormat.DOC,
        DocumentFormat.DOCX,
        DocumentFormat.ODT,
        DocumentFormat.PDF
    )
}

/**
 * Tells whether the books in a folder are still the same.
 *
 * @param folder its address, so that another one with the same books isn't taken for it
 */
fun LibraryScan.signature(folder: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(folder.toByteArray())
    for (book in books.sortedBy { it.path })
        digest.update("|${book.path}:${book.modifiedAt ?: 0L}:${book.size ?: -1L}".toByteArray())
    return digest.digest().joinToString("") { "%02x".format(it) }
}
