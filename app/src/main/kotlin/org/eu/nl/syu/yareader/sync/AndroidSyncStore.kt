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

package org.eu.nl.syu.yareader.sync

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.library.path

/** @return null if there is no folder that can be used, see [SyncStore.inFolder]. */
fun openSyncStore(context: Context, treeUri: Uri): SyncStore? {
    SyncFolder.path(context, treeUri)?.let(SyncStore::inFolder)?.let { return it }
    val root = DocumentFile.fromTreeUri(context, treeUri)?.takeIf { it.canWrite() } ?: return null
    val books = root.findFile(SyncFolder.BOOKS)?.takeIf { it.isDirectory } ?: return null
    return DocumentStore(context, books)
}

/** For a folder that the app only knows by its address. */
private class DocumentStore(private val context: Context, private val books: DocumentFile) : SyncStore {
    private val resolver = context.contentResolver

    override fun list(): List<SyncStore.Entry> = books.findFile(SyncFolder.STATUS)?.listFiles().orEmpty().mapNotNull { file ->
        val name = file.name?.takeIf(SyncStore::isOurs) ?: return@mapNotNull null
        SyncStore.Entry(name, "${file.lastModified()}:${file.length()}") { resolver.openInputStream(file.uri) }
    }

    override fun write(name: String, content: ByteArray) {
        val type = if (name.endsWith(".jpg")) "image/jpeg" else "application/json"
        val folder = books.findFile(SyncFolder.STATUS) ?: books.createDirectory(SyncFolder.STATUS)
            ?: throw IOException("cannot create the folder")
        val file = folder.findFile(name) ?: folder.createFile(type, name) ?: throw IOException("cannot create $name")
        val output = resolver.openOutputStream(file.uri, "wt") ?: throw IOException("cannot write $name")
        output.use { it.write(content) }
    }

    override fun delete(name: String) = books.findFile(SyncFolder.STATUS)?.findFile(name)?.delete() ?: false
}
