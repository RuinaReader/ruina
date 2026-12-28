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

package org.eu.nl.syu.yareader.tts

import java.util.Locale

/**
 * The language of a speech engine that fits a book best, or null if it has none for it.
 * Books say it in many ways: `en`, `en_US`, `eng`, `zh-CN`.
 */
fun bestSpeechLanguage(wanted: String, available: Collection<String>): String? {
    val tag = normalLanguage(wanted)
    if (tag.isEmpty()) return null
    val byTag = LinkedHashMap<String, String>()
    for (language in available) byTag.getOrPut(normalLanguage(language)) { language }
    // en-us-x, en-us, en
    var part = tag
    while (true) {
        byTag[part]?.let { return it }
        if ('-' !in part) break
        part = part.substringBeforeLast('-')
    }
    return byTag.entries.firstOrNull { it.key.substringBefore('-') == part }?.value
}

private fun normalLanguage(tag: String): String {
    val parts = tag.trim().lowercase(Locale.ROOT).replace('_', '-').split('-').filter { it.isNotEmpty() }
    val first = parts.firstOrNull() ?: return ""
    val short = if (first.length == 3) twoLetterCodes[first] ?: first else first
    // Hong Kong reads Chinese in Cantonese
    if (short == "zh" && parts.any { it == "hk" || it == "mo" }) return "yue"
    return (listOf(ALIASES[short] ?: short) + parts.drop(1)).joinToString("-")
}

private val twoLetterCodes: Map<String, String> by lazy {
    Locale.getISOLanguages().associateBy { runCatching { Locale.forLanguageTag(it).isO3Language }.getOrDefault(it) }
}

/** Old and general codes, and what speech engines call them. */
private val ALIASES = mapOf("zh" to "cmn", "no" to "nb", "iw" to "he", "in" to "id", "ji" to "yi")
