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

package org.eu.nl.syu.yareader.dictionary

import android.content.Intent
import android.net.Uri

private val definitionWordTrimChars = charArrayOf(
    '.', ',', ';', ':', '!', '?', '"', '\'', '(', ')', '[', ']', '{', '}', '<', '>', '«', '»'
)

fun normalizeDefinitionQuery(selection: String): String? {
    val normalized = selection.trim().replace(Regex("\\s+"), " ")
    if (normalized.isEmpty()) return null

    val words = normalized
        .split(' ')
        .map { it.trim(*definitionWordTrimChars) }
        .filter { it.isNotBlank() }

    if (words.isEmpty()) return null

    return when (words.size) {
        1 -> words.first()
        in 2..3 -> words.joinToString(" ")
        else -> words.first()
    }
}

fun buildDefinitionSearchIntent(query: String): Intent {
    return Intent(Intent.ACTION_VIEW, buildDefinitionFallbackUri(query))
}

fun buildDefinitionFallbackUri(query: String): Uri {
    val encoded = java.net.URLEncoder.encode("define $query", "UTF-8")
    return Uri.parse("https://www.google.com/search?q=$encoded")
}
