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

package org.eu.nl.syu.yareader.audio

object AudioMediaIdCodec {
    private const val SEPARATOR = ":"

    fun encode(audiobookId: Long, chapterIndex: Int): String = "$audiobookId$SEPARATOR$chapterIndex"

    fun decode(mediaId: String?): Pair<Long, Int>? {
        if (mediaId.isNullOrBlank()) return null
        val parts = mediaId.split(SEPARATOR, limit = 2)
        if (parts.size != 2) return null
        val bookId = parts[0].toLongOrNull() ?: return null
        val chapterIndex = parts[1].toIntOrNull() ?: return null
        return bookId to chapterIndex
    }
}
