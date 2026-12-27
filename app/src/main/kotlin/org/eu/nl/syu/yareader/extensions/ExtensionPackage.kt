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

package org.eu.nl.syu.yareader.extensions

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** The file of an extension: a zip file with a manifest.json, and all else that belongs to it. */
internal object ExtensionPackage {
    const val MANIFEST = "manifest.json"
    const val MAX_FILE_BYTES = 5 * 1024 * 1024
    private const val MAX_CONTENT_BYTES = 10 * 1024 * 1024
    private const val MAX_FILES = 500
    private const val MAX_SCRIPT_BYTES = 1024 * 1024

    class Content(val manifest: ExtensionManifest, val files: Map<String, ByteArray>)

    /**
     * Reads a file whole, but not if it is bigger than an extension can be.
     *
     * @throws IOException if it can't be read.
     */
    fun readFile(input: InputStream): ByteArray = input.readUpTo(MAX_FILE_BYTES)

    /** @throws ExtensionFormatException if it isn't an extension that can be used. */
    fun parse(data: ByteArray): Content {
        val files = withoutOuterFolder(unzip(data))
        val manifest = parseManifest(files[MANIFEST] ?: throw ExtensionFormatException("it has no $MANIFEST"))
        if (manifest.main != null && manifest.main !in files) throw ExtensionFormatException("its script \"${manifest.main}\" is missing")
        if ((files[manifest.main]?.size ?: 0) > MAX_SCRIPT_BYTES) throw ExtensionFormatException("its script is bigger than 1 MB")
        return Content(manifest, files)
    }

    fun parseManifest(data: ByteArray): ExtensionManifest =
        ExtensionManifest.parse(data.toString(Charsets.UTF_8).removePrefix("\uFEFF"))

    private fun unzip(data: ByteArray): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        var left = MAX_CONTENT_BYTES
        try {
            ZipInputStream(ByteArrayInputStream(data)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory || entry.name.startsWith("__MACOSX/")) continue
                    if (!ExtensionManifest.isSafePath(entry.name)) throw ExtensionFormatException("it has a file with the name \"${entry.name}\"")
                    if (files.size == MAX_FILES) throw ExtensionFormatException("it has more than $MAX_FILES files")
                    val content = zip.readUpTo(left)
                    left -= content.size
                    if (files.put(entry.name, content) != null) throw ExtensionFormatException("it has two files with the name \"${entry.name}\"")
                }
            }
        } catch (e: IOException) {
            throw ExtensionFormatException("it is not a zip file, or it is damaged", e)
        } catch (e: IllegalArgumentException) {
            // A name that isn't in UTF-8
            throw ExtensionFormatException("it is not a zip file, or it is damaged", e)
        }
        if (files.isEmpty()) throw ExtensionFormatException("it is not a zip file, or it is empty")
        return files
    }

    /** Many programs put the folder itself in the zip file, not just what is in it. */
    private fun withoutOuterFolder(files: Map<String, ByteArray>): Map<String, ByteArray> {
        if (MANIFEST in files) return files
        val folder = files.keys.first().substringBefore('/', "") + "/"
        if (folder == "/" || files.keys.any { !it.startsWith(folder) }) return files
        return files.mapKeys { it.key.removePrefix(folder) }
    }

    private fun InputStream.readUpTo(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            if (output.size() + count > limit) throw ExtensionFormatException("it is too big")
            output.write(buffer, 0, count)
        }
    }
}
