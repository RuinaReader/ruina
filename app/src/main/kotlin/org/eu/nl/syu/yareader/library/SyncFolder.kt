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

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.settings.PropNames
import java.io.File

/** Where the folder with the user's books is. */
object SyncFolder {
    /** Below the folder the user has chosen. */
    const val BOOKS = "files"

    /** Beside it: books that were deleted. */
    const val REMOVED = "removed"

    /** Below [BOOKS]: what the devices tell each other. The name keeps it out of the library and of file managers. */
    const val STATUS = ".yareader"

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    /** @return null if no folder has been chosen. */
    fun uri(context: Context): Uri? =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getString(PropNames.App.SYNC_DIR, null)?.ifEmpty { null }?.let(Uri::parse)

    /** What the folder looked like when all its books had last been added to the library. */
    fun knownSignature(context: Context): String = prefs(context).getString(KEY_SIGNATURE, null).orEmpty()

    fun rememberSignature(context: Context, signature: String) = prefs(context).edit().putString(KEY_SIGNATURE, signature).apply()

    // Not with the settings: those are part of a backup, and this is only true for this device
    private fun prefs(context: Context) = context.getSharedPreferences("sync_folder", Context.MODE_PRIVATE)
    private const val KEY_SIGNATURE = "signature"

    /**
     * The path of the folder. The folder picker only gives an address, by which files can be read but not watched.
     *
     * @return null if there is no such path, or the app may not use it.
     */
    fun path(context: Context, treeUri: Uri): File? {
        if (treeUri.scheme == "file") return treeUri.path?.let(::File)?.takeIf { it.isDirectory }
        if (treeUri.authority != EXTERNAL_STORAGE_AUTHORITY || !AndroidUtils.checkStoragePermissions(context)) return null
        val id = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return pathOfDocument(id, Environment.getExternalStorageDirectory())?.takeIf { it.isDirectory && it.canRead() }
    }

    /** @param id like "primary:Books/New" or, for a card, "1A2B-3C4D:Books". */
    internal fun pathOfDocument(id: String, primary: File): File? {
        val volume = id.substringBefore(':', "")
        val folder = id.substringAfter(':')
        if (volume.isEmpty() || folder.split('/').any { it == ".." }) return null
        val root = if (volume == "primary") primary else File("/storage", volume)
        return if (folder.isEmpty()) root else File(root, folder)
    }
}
