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

import java.io.File
import java.io.IOException
import org.eu.nl.syu.yareader.core.SRLog

/** Copies the fonts of the user into the app's own [folder]. The engine doesn't know them yet afterwards. */
class FontImport(private val storage: BookStorage, private val folder: File, private val listener: ImportListener) {

    /** @return how many were copied */
    fun copyFonts(items: List<ImportItem>): Int {
        listener.onFound(items.size)
        folder.mkdirs()
        var count = 0
        for (item in items) {
            if (listener.isStopRequested()) {
                listener.onError(ImportError.Canceled)
                break
            }
            // TODO: implement work with *.zip archives (extracting fonts from them)
            val isFont = item.name.substringAfterLast('.', "").lowercase() in EXTENSIONS && !item.name.startsWith(".") && (item.size ?: 0) <= MAX_SIZE
            val status = if (!isFont) ItemStatus.UnsupportedType else {
                listener.onStarted(item.label)
                copy(item)
            }
            if (status == ItemStatus.Ok) count++
            listener.onFinished(item.label, status)
        }
        return count
    }

    private fun copy(item: ImportItem): ItemStatus {
        val fonts = PlainFolder(folder)
        val copy = storage.read(item.address) { font ->
            font.stream().use { source -> fonts.prepare("", source, item.size?.takeIf { it > 0 }) }
        } ?: return ItemStatus.ReadFailed
        try {
            if (copy.length() == 0L) return ItemStatus.Failed
            val same = folder.listFiles().orEmpty().filter { it != copy && it.length() == copy.length() }
            if (same.any { hasSameContents(it, copy) }) return ItemStatus.SkippedCopy
            val name = fonts.finish(copy, "", item.name)
            log.info("the font '$name' was copied")
            return ItemStatus.Ok
        } catch (e: IOException) {
            log.error("cannot copy the font '${item.name}'", e)
            return ItemStatus.SaveFailed
        } finally {
            copy.delete()
        }
    }

    private fun hasSameContents(one: File, other: File): Boolean = one.inputStream().buffered().use { a ->
        other.inputStream().buffered().use { b ->
            do {
                val byte = a.read()
                if (byte != b.read()) return false
            } while (byte >= 0)
            true
        }
    }

    private companion object {
        val log = SRLog.create("fontimport")
        val EXTENSIONS = setOf("ttf", "ttc", "otf", "pfa", "pfb")
        const val MAX_SIZE = 200L * 1024 * 1024
    }
}
