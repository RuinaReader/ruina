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

package org.eu.nl.syu.yareader.reader

/**
 * One sitting with a book.
 *
 * @property duration in milliseconds, like [wordsTime]
 * @property words on the pages that were read from their first to their last word, without pauses
 * @property wordsTime what these pages have taken; 0 if nothing is known about them, as for all sittings up to version 870
 */
data class ReadingSession(
    val id: Long = 0,
    val bookId: Long,
    val startTime: Long,
    val duration: Long,
    val words: Int = 0,
    val wordsTime: Long = 0
)
