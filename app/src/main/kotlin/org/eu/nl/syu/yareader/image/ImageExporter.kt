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

package org.eu.nl.syu.yareader.image

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import org.eu.nl.syu.yareader.core.SRLog

/** Writes pictures of books to the folder that the user has chosen for the library. */
class ImageExporter(private val context: Context) {

    /**
     * @param library as the user has chosen it
     * @param folder below that for pictures
     * @param pictures the names of the files, and what is in them
     * @return how many were written
     */
    fun save(library: Uri, folder: String, pictures: List<Pair<String, ByteArray>>): Int {
        val root = DocumentFile.fromTreeUri(context, library) ?: return 0
        val all = root.folder(IMAGES_DIR_NAME) ?: return 0
        val target = all.folder(folder) ?: all
        return pictures.count { (name, data) -> save(target, name, data) }
    }

    private fun DocumentFile.folder(name: String) = findFile(name) ?: createDirectory(name)

    private fun save(folder: DocumentFile, name: String, data: ByteArray): Boolean {
        val file = folder.createFile(guessMimeType(name), name) ?: return false
        try {
            context.contentResolver.openOutputStream(file.uri)?.use {
                it.write(data)
                return true
            }
        } catch (e: Exception) {
            log.error("cannot save the picture '$name'", e)
        }
        file.delete()
        return false
    }

    private companion object {
        val log = SRLog.create("pictures")
        const val IMAGES_DIR_NAME = "images"

        fun guessMimeType(fileName: String): String = when (File(fileName).extension.lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "bmp" -> "image/bmp"
            else -> "application/octet-stream"
        }
    }
}
