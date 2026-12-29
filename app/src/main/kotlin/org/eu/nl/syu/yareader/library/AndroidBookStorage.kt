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

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.settings.PreferencesStore

/** The files of the books on Android. */
val Context.bookStorage: BookStorage get() = bookStorageWith { SyncFolder.uri(it) }

/** As [bookStorage], but with this library folder, also if the user chooses another one in the meantime. */
fun Context.bookStorageIn(folder: Uri): BookStorage = bookStorageWith { folder }

private fun Context.bookStorageWith(folder: (Context) -> Uri?): BookStorage {
    val context = applicationContext ?: this
    return BookStorage(
        ownFolder = context.getDir("books", Context.MODE_PRIVATE),
        library = { folder(context)?.let { folderAt(context, it) } },
        outside = { address ->
            val uri = Uri.parse(address)
            OpenDocument(context.contentResolver, uri, nameOf(context, uri))
        },
        mayLookAt = { file -> isOfTheApp(context, file) || AndroidUtils.checkStoragePermissions(context) },
        trash = trash(context),
    )
}

@Volatile
private var trash: Trash? = null

private fun trash(context: Context): Trash = trash
    ?: synchronized(TrashLock) { trash ?: Trash(File(context.noBackupFilesDir, "trash.json"), PreferencesStore(context, "settings")).also { trash = it } }

private object TrashLock

/** By its path, if the app may write there: then a file is moved without a copy. That is not so on a card before Android 11. */
internal fun folderAt(context: Context, uri: Uri): FolderAccess {
    if (uri.scheme == "file") return PlainFolder(File(uri.path.orEmpty()))
    val path = SyncFolder.path(context, uri)
    return if (path != null && path.canWrite()) PlainFolder(path) else DocumentFolder(context.contentResolver, uri, path)
}

internal fun nameOf(context: Context, uri: Uri): String {
    val shown = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }
    return (shown?.ifBlank { null } ?: uri.lastPathSegment.orEmpty()).substringAfterLast('/').ifEmpty { "book" }
}

private fun isOfTheApp(context: Context, file: File): Boolean =
    (listOf(File(context.applicationInfo.dataDir), context.cacheDir.parentFile) + context.getExternalFilesDirs(null).map { it?.parentFile })
        .any { folder -> folder != null && file.path.startsWith(folder.path + File.separator) }
