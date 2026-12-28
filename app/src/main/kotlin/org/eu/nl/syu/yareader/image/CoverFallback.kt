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

import android.graphics.Color
import org.eu.nl.syu.yareader.models.BookInfo

// The letter and the colours that stand for a cover, for books that have none

internal fun bookCoverFallbackGlyph(bookInfo: BookInfo): String {
    return listOfNotNull(
        bookInfo.title,
        bookInfo.fileInfo.fileName,
        bookInfo.fileInfo.pathNameWA
    ).firstNotNullOfOrNull { findFallbackGlyph(it) } ?: "?"
}

internal fun bookCoverFallbackBackgroundArgb(bookInfo: BookInfo): Int {
    val seedSource = listOfNotNull(
        bookInfo.title,
        bookInfo.fileInfo.fileName,
        bookInfo.fileInfo.pathNameWA
    ).firstOrNull().orEmpty()
    val seed = seedSource.hashCode()
    val hue = ((seed ushr 1) and 0x1ff) % 360
    val saturation = (0.34f + ((seed ushr 9) and 0x0f) / 100f).coerceIn(0.32f, 0.52f)
    val value = (0.72f + ((seed ushr 13) and 0x07) / 100f).coerceIn(0.70f, 0.86f)
    return Color.HSVToColor(floatArrayOf(hue.toFloat(), saturation, value))
}

internal fun bookCoverFallbackForegroundArgb(backgroundArgb: Int): Int {
    val red = Color.red(backgroundArgb)
    val green = Color.green(backgroundArgb)
    val blue = Color.blue(backgroundArgb)
    val luminance = (0.299f * red + 0.587f * green + 0.114f * blue) / 255f
    return if (luminance < 0.54f) Color.WHITE else Color.rgb(24, 24, 24)
}

private fun findFallbackGlyph(source: String): String? {
    for (ch in source.trim().trimStart()) {
        if (ch.isLetterOrDigit()) {
            return if (ch.isLetter()) ch.uppercaseChar().toString() else ch.toString()
        }
    }
    return null
}
