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

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.eu.nl.syu.yareader.models.BookInfo

// The letter and the colours that stand for a cover, for books that have none

internal fun bookCoverFallbackGlyph(bookInfo: BookInfo): String {
    return listOfNotNull(
        bookInfo.title,
        bookInfo.fileInfo.fileName,
        bookInfo.fileInfo.pathNameWA
    ).firstNotNullOfOrNull { findFallbackGlyph(it) } ?: "?"
}

fun bookCoverFallbackBackgroundArgb(bookInfo: BookInfo): Int {
    val seedSource = listOfNotNull(
        bookInfo.title,
        bookInfo.fileInfo.fileName,
        bookInfo.fileInfo.pathNameWA
    ).firstOrNull().orEmpty()
    val seed = seedSource.hashCode()
    val hue = ((seed ushr 1) and 0x1ff) % 360
    val saturation = (0.34f + ((seed ushr 9) and 0x0f) / 100f).coerceIn(0.32f, 0.52f)
    val value = (0.72f + ((seed ushr 13) and 0x07) / 100f).coerceIn(0.70f, 0.86f)
    return Color.hsv(hue.toFloat(), saturation, value).toArgb()
}

internal fun bookCoverFallbackForegroundArgb(backgroundArgb: Int): Int {
    val color = Color(backgroundArgb)
    val luminance = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return if (luminance < 0.54f) 0xFFFFFFFF.toInt() else 0xFF181818.toInt()
}

private fun findFallbackGlyph(source: String): String? {
    for (ch in source.trim().trimStart()) {
        if (ch.isLetterOrDigit()) {
            return if (ch.isLetter()) ch.uppercaseChar().toString() else ch.toString()
        }
    }
    return null
}
