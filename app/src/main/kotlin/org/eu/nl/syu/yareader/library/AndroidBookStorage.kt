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
import java.io.File
import org.eu.nl.syu.yareader.core.AndroidUtils

/** The files of the books on Android. */
val Context.bookStorage: BookStorage
    get() {
        val context = applicationContext ?: this
        return BookStorage(
            ownFolder = context.getDir("books", Context.MODE_PRIVATE),
            library = { SyncFolder.uri(context)?.let { folderAt(context, it) } },
            outside = { address ->
                val uri = Uri.parse(address)
                OpenDocument(context.contentResolver, uri, uri.lastPathSegment?.substringAfterLast('/') ?: "book")
            },
            mayLookAt = { file -> isOfTheApp(context, file) || AndroidUtils.checkStoragePermissions(context) },
        )
    }

private fun folderAt(context: Context, uri: Uri): FolderAccess =
    if (uri.scheme == "file") PlainFolder(File(uri.path.orEmpty())) else DocumentFolder(context.contentResolver, uri)

private fun isOfTheApp(context: Context, file: File): Boolean =
    (listOf(File(context.applicationInfo.dataDir), context.cacheDir.parentFile) + context.getExternalFilesDirs(null).map { it?.parentFile })
        .any { folder -> folder != null && file.path.startsWith(folder.path + File.separator) }
