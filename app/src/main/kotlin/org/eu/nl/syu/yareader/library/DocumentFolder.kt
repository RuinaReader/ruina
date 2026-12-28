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

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import org.eu.nl.syu.yareader.engine.EngineInput

/** A folder that the user has chosen with Android's picker. It has no path that the app may use. */
class DocumentFolder(private val resolver: ContentResolver, private val tree: Uri) : FolderAccess {

    private class NoAccessException(cause: Exception?) : IOException(cause)

    override fun find(path: String): FileState = try {
        if (locate(path) != null) FileState.FOUND else FileState.NOT_THERE
    } catch (_: NoAccessException) {
        FileState.NO_ACCESS
    }

    override fun hasFolder(path: String) = try {
        locate(path, isFolder = true) != null
    } catch (_: NoAccessException) {
        false
    }

    override fun open(path: String): BookHandle =
        OpenDocument(resolver, locate(path) ?: throw FileNotFoundException(path), path.substringAfterLast('/'))

    /** @return null if it isn't there. */
    private fun locate(path: String, isFolder: Boolean = false): Uri? {
        locateDirectly(path, isFolder)?.let { return it }
        var id = try {
            DocumentsContract.getTreeDocumentId(tree)
        } catch (e: IllegalArgumentException) {
            throw NoAccessException(e)
        }
        val names = path.split('/').filter { it.isNotEmpty() }
        if (names.isEmpty()) return null
        names.forEachIndexed { index, name -> id = child(id, name, isFolder || index < names.lastIndex) ?: return null }
        return DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }

    /** On device storage the id of a document is its path. Elsewhere each folder on the way has to be listed. */
    private fun locateDirectly(path: String, isFolder: Boolean): Uri? {
        if (tree.authority != EXTERNAL_STORAGE) return null
        return try {
            val root = DocumentsContract.getTreeDocumentId(tree)
            val document = DocumentsContract.buildDocumentUriUsingTree(tree, root + (if (root.endsWith(":")) "" else "/") + path)
            resolver.query(document, arrayOf(Document.COLUMN_MIME_TYPE), null, null, null)?.use { row ->
                document.takeIf { row.moveToFirst() && (row.getString(0) == Document.MIME_TYPE_DIR) == isFolder }
            }
        } catch (_: Exception) {
            null // Why, is only known after a look into the folder
        }
    }

    private fun child(folderId: String, name: String, isFolder: Boolean): String? {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        val list = try {
            resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId), columns, null, null, null)
        } catch (e: Exception) {
            throw NoAccessException(e)
        } ?: throw NoAccessException(null)
        list.use {
            while (it.moveToNext()) {
                if (it.getString(1) == name && (it.getString(2) == Document.MIME_TYPE_DIR) == isFolder) return it.getString(0)
            }
        }
        return null
    }

    private companion object {
        const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"
    }
}

/** A file that another app or Android itself gives out. */
class OpenDocument(private val resolver: ContentResolver, private val uri: Uri, override val name: String) : BookHandle {
    private val descriptor = try {
        resolver.openFileDescriptor(uri, "r")
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException("cannot open $uri", e) // Also what the other app has done wrong
    } ?: throw IOException("cannot open $uri")

    /** Not every app gives a real file: what can only be read from start to end has no size. */
    private val isRealFile = descriptor.statSize > 0

    private val bytes by lazy { stream().use { it.readBytes() } }

    override fun stream(): InputStream = try {
        resolver.openInputStream(uri)
    } catch (e: SecurityException) {
        throw IOException(e)
    } ?: throw IOException("cannot read $uri")

    override fun parts() = if (isRealFile) FileInputStream(descriptor.fileDescriptor).channel.parts() else ByteSource(bytes)

    override fun forEngine() = if (isRealFile) EngineInput.Opened(descriptor.fd) else EngineInput.InMemory(bytes)

    override fun close() = descriptor.close()
}
