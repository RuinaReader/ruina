/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.backup

/** A time that was spent reading the book with this [fingerprint]. */
data class ReadingHistoryEntry(
    val fingerprint: String,
    val startTime: Long,
    val duration: Long,
    val words: Int = 0,
    val wordsTime: Long = 0L,
)

data class ReadingInfoExportOptions(
    val bookInformation: Boolean = true,
    val readingHistory: Boolean = true,
    val appSettings: Boolean = true,
    val compressionEnabled: Boolean = true,
)

data class ReadingInfoExportState(
    val inProgress: Boolean = false,
    val success: Boolean = false,
    val destinationLabel: String? = null,
    val errorMessage: String? = null,
)
