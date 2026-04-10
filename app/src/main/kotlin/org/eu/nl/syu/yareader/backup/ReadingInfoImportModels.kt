/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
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

import org.eu.nl.syu.yareader.models.BookInfo

enum class ReadingInfoImportMode {
    Review,
    Merge,
    Overwrite
}

enum class ReadingInfoImportChoice {
    Local,
    Imported,
    Custom
}

enum class ReadingInfoImportField {
    Title,
    Authors,
    Series,
    ReadingStatus,
    Rating,
    PercentRead,
    ReadingTime,
    Bookmarks
}

data class ReadingInfoImportChoiceKey(
    val fingerprint: String,
    val field: ReadingInfoImportField
)

data class ReadingInfoImportChange(
    val labelResId: Int,
    val localValue: String,
    val importedValue: String,
    val field: ReadingInfoImportField? = null
)

data class ReadingInfoImportConflict(
    val fingerprint: String,
    val displayName: String,
    val localBook: BookInfo,
    val importedBook: BookInfo,
    val changes: List<ReadingInfoImportChange>
)

data class ReadingInfoImportPreview(
    val loading: Boolean = false,
    val committing: Boolean = false,
    val mode: ReadingInfoImportMode = ReadingInfoImportMode.Merge,
    val conflicts: List<ReadingInfoImportConflict> = emptyList(),
    val choiceByFingerprint: Map<String, ReadingInfoImportChoice> = emptyMap(),
    val choiceByFieldKey: Map<ReadingInfoImportChoiceKey, ReadingInfoImportChoice> = emptyMap(),
    val importedCount: Int = 0,
    val conflictCount: Int = 0,
    val settingsIncluded: Boolean = false,
    val historyIncluded: Boolean = false,
    val errorMessage: String? = null
)
