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

package org.eu.nl.syu.yareader.image

/** How the pictures are called that the user saves from a book. */
object ImageNames {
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
            // In FB2 it is the name of a part of the file, "#cover.png"
            val baseName = refName.substringAfterLast('/').substringAfterLast('\\').substringAfterLast('#')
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
}
