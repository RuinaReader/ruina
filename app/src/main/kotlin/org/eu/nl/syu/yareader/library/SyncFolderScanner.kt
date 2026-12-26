/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.DocumentFormat
import java.security.MessageDigest

/**
 * A book file found in the sync folder.
 * @param relativePath path starting at the sync folder itself, for example "files/book.epub"
 */
data class SyncFile(
    val uri: Uri,
    val name: String,
    val relativePath: String,
    val size: Long,
    val lastModified: Long
)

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
 * Lists the books in the sync folder.
 *
 * Reads each folder with a single query: asking a DocumentFile for its name, type and size
 * costs one query per property, which takes minutes for a large library.
 */
class SyncFolderScanner(private val contentResolver: ContentResolver) {

    /**
     * @param isComplete false if some folder could not be read
     */
    class Result(val books: List<SyncFile>, val isComplete: Boolean)

    private class Folder(val documentId: String, val path: String)

    /**
     * @param isStopRequested checked before each folder; what has been found so far is returned then
     */
    fun scan(treeUri: Uri, isStopRequested: () -> Boolean = { false }): Result {
        val books = ArrayList<SyncFile>()
        var isComplete = true
        val pending = ArrayDeque<Folder>()
        pending.add(Folder(DocumentsContract.getTreeDocumentId(treeUri), ""))
        while (pending.isNotEmpty() && !isStopRequested()) {
            val folder = pending.removeFirst()
            try {
                if (!readFolder(treeUri, folder, books, pending))
                    isComplete = false
            } catch (e: Exception) {
                log.error("cannot read folder '${folder.path}'", e)
                isComplete = false
            }
        }
        return Result(books, isComplete)
    }

    private fun readFolder(
        treeUri: Uri,
        folder: Folder,
        books: MutableList<SyncFile>,
        pending: ArrayDeque<Folder>
    ): Boolean {
        val childrenUri =
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folder.documentId)
        val cursor = contentResolver.query(childrenUri, COLUMNS, null, null, null) ?: return false
        cursor.use {
            while (it.moveToNext()) {
                val documentId = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                val path = if (folder.path.isEmpty()) name else "${folder.path}/$name"
                if (DocumentsContract.Document.MIME_TYPE_DIR == it.getString(2)) {
                    if (SyncFolderRules.shouldScanFolder(name, folder.path.isEmpty()))
                        pending.add(Folder(documentId, path))
                } else if (SyncFolderRules.isBook(name)) {
                    books.add(
                        SyncFile(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId),
                            name = name,
                            relativePath = path,
                            size = if (it.isNull(3)) -1L else it.getLong(3),
                            lastModified = if (it.isNull(4)) 0L else it.getLong(4)
                        )
                    )
                }
            }
        }
        return true
    }

    companion object {
        /** Tells whether the books in the folder are still the same. */
        fun signatureOf(treeUri: Uri, books: List<SyncFile>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update("$treeUri".toByteArray())
            for (book in books.sortedBy { it.relativePath })
                digest.update("|${book.relativePath}:${book.lastModified}:${book.size}".toByteArray())
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private val log = SRLog.create("syncscan")
        private val COLUMNS = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
    }
}
