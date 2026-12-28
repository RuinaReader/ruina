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

package org.eu.nl.syu.yareader.testfolder

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.documentfile.provider.DocumentFile
import org.eu.nl.syu.yareader.settings.PropNames

/** The library folder of a test. The app reaches it only through Android's document files, as one that the user has chosen. */
class TestFolder(private val context: Context) {

    val tree: Uri = DocumentsContract.buildTreeDocumentUri("org.eu.nl.syu.yareader.testfolder", TestFolderProvider.ROOT)
    private val control: Uri = Uri.parse("content://org.eu.nl.syu.yareader.testfolder.control")
    private val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun call(method: String, argument: String? = null) {
        context.contentResolver.call(control, method, argument, null)
    }

    /** An empty folder that the app may use. */
    fun make() {
        call("empty")
        allow()
        choose(tree.toString())
    }

    fun allow() = call("grant", tree.toString())

    /** The user takes the permission away, or a new installation doesn't have it yet. */
    fun forbid() = call("revoke", tree.toString())

    /** No folder is chosen any more. */
    fun forget() = choose("")

    /** Nothing is left in it, as in the place of a drive that isn't mounted. */
    fun empty() = call("empty")

    private fun choose(address: String) = settings.edit(commit = true) { putString(PropNames.App.SYNC_DIR, address) }

    private fun root() = DocumentFile.fromTreeUri(context, tree)!!

    fun write(path: String, bytes: ByteArray, replace: Boolean = false) {
        if (replace) delete(path)
        var folder = root()
        for (name in path.split('/').dropLast(1)) folder = folder.findFile(name) ?: folder.createDirectory(name)!!
        val file = folder.createFile("application/octet-stream", path.substringAfterLast('/'))!!
        context.contentResolver.openOutputStream(file.uri)!!.use { it.write(bytes) }
    }

    /** All files, as "files/novels/book.epub", in the order of the alphabet. */
    fun files(): List<String> = files(root(), "").sorted()

    private fun files(folder: DocumentFile, path: String): List<String> = folder.listFiles().flatMap {
        if (it.isDirectory) files(it, "$path${it.name}/") else listOf("$path${it.name}")
    }

    private fun find(path: String): Uri = path.split('/').fold(root()) { folder, name -> folder.findFile(name)!! }.uri

    /** As another app would give it. */
    fun address(path: String): String = find(path).toString()

    fun delete(path: String) {
        check(DocumentsContract.deleteDocument(context.contentResolver, find(path)))
    }

    fun read(path: String): ByteArray = context.contentResolver.openInputStream(find(path))!!.use { it.readBytes() }

    fun open(path: String): ParcelFileDescriptor = context.contentResolver.openFileDescriptor(find(path), "r")!!
}
