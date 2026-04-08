/*
 * book reader based on crengine-ng
 * Copyright (C) 2025 by Aleksey Chernov <valexlin@gmail.com>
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
import org.eu.nl.syu.yareader.models.DocumentImage

/**
 * Exports document images to the app's sync directory using SAF.
 */
class ImageExporter(private val context: Context) {

    /**
     * Export a single image's raw data to the sync directory.
     *
     * @param syncDirUri the URI of the sync directory
     * @param imageData raw image bytes
     * @param fileName desired file name (will be sanitized)
     * @param bookSubfolder optional subfolder name under images/ (e.g. from [bookSubfolderName])
     * @return URI of the created file, or null on failure
     */
    fun exportImageToSyncDir(syncDirUri: Uri, imageData: ByteArray, fileName: String, bookSubfolder: String? = null): Uri? {
        val root = DocumentFile.fromTreeUri(context, syncDirUri) ?: return null
        val imagesDir = root.findFile(IMAGES_DIR_NAME)
            ?: root.createDirectory(IMAGES_DIR_NAME)
            ?: return null

        val targetDir = if (!bookSubfolder.isNullOrBlank()) {
            val sanitizedSubfolder = sanitizeFileName(bookSubfolder)
            imagesDir.findFile(sanitizedSubfolder)
                ?: imagesDir.createDirectory(sanitizedSubfolder)
                ?: imagesDir
        } else {
            imagesDir
        }

        val sanitized = sanitizeFileName(fileName)
        val mimeType = guessMimeType(sanitized)
        val file = targetDir.createFile(mimeType, sanitized) ?: return null

        return try {
            context.contentResolver.openOutputStream(file.uri)?.use { os ->
                os.write(imageData)
            }
            file.uri
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    /**
     * Export all images from a list to a subdirectory named after the book.
     *
     * @param syncDirUri the URI of the sync directory
     * @param images list of DocumentImage to export
     * @param bookTitle optional book title for subdirectory naming
     * @return list of URIs for successfully exported files
     */
    fun exportAllImagesToSyncDir(
        syncDirUri: Uri,
        images: List<DocumentImage>,
        bookTitle: String? = null
    ): List<Uri> {
        if (images.isEmpty()) return emptyList()

        val root = DocumentFile.fromTreeUri(context, syncDirUri) ?: return emptyList()
        val imagesDir = root.findFile(IMAGES_DIR_NAME)
            ?: root.createDirectory(IMAGES_DIR_NAME)
            ?: return emptyList()

        // Create book-specific subdirectory if title provided
        val targetDir = if (!bookTitle.isNullOrBlank()) {
            val bookDirName = sanitizeFileName(bookTitle)
            imagesDir.findFile(bookDirName)
                ?: imagesDir.createDirectory(bookDirName)
                ?: imagesDir
        } else {
            imagesDir
        }

        val exported = mutableListOf<Uri>()
        for ((index, img) in images.withIndex()) {
            val data = img.data ?: continue
            if (data.isEmpty()) continue
            val name = generateFileName(img.refName, index)
            val sanitized = sanitizeFileName(name)
            val mimeType = guessMimeType(sanitized)
            val file = targetDir.createFile(mimeType, sanitized) ?: continue
            try {
                context.contentResolver.openOutputStream(file.uri)?.use { os ->
                    os.write(data)
                }
                exported.add(file.uri)
            } catch (e: Exception) {
                file.delete()
            }
        }
        return exported
    }

    companion object {
        const val IMAGES_DIR_NAME = "images"

        /**
         * Build a subfolder name from a book title and optional ID.
         * The ID ensures the folder remains identifiable even if the title changes.
         * Format: "sanitizedTitle_bookId" or just "sanitizedTitle" if no ID.
         */
        fun bookSubfolderName(title: String?, bookId: Long?): String {
            val sanitized = sanitizeFileName(title ?: "unknown")
            return if (bookId != null && bookId > 0) {
                "${sanitized}_$bookId"
            } else {
                sanitized
            }
        }

        /**
         * Generate a file name from a refName, falling back to index-based naming.
         */
        fun generateFileName(refName: String, index: Int): String {
            if (refName.isNotBlank()) {
                // Extract the base name from path-like refs (e.g., "OEBPS/images/cover.png" -> "cover.png")
                val baseName = refName.substringAfterLast('/').substringAfterLast('\\')
                if (baseName.isNotBlank() && baseName.contains('.')) {
                    return baseName
                }
            }
            return String.format("image_%03d.png", index)
        }

        /**
         * Sanitize a file name by replacing path separators and special characters.
         */
        fun sanitizeFileName(name: String): String {
            return name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
                .replace(Regex("\\s+"), "_")
                .take(200) // limit length
        }

        /**
         * Guess MIME type from file extension.
         */
        fun guessMimeType(fileName: String): String {
            val ext = File(fileName).extension.lowercase()
            return when (ext) {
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
}
