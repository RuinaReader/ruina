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

package org.eu.nl.syu.yareader.audio

import java.io.File

data class AudioTrackMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val trackNumber: Int? = null,
    val durationMs: Long = 0L,
    val coverUri: String? = null,
)

data class ParsedAudioName(
    val trackNumber: Int? = null,
    val artist: String? = null,
    val album: String? = null,
    val title: String? = null,
)

data class ParsedAudiobookFolderName(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
)

private val SPACED_DASH_SEPARATOR_REGEX = Regex("\\s+[\\u2012\\u2013\\u2014-]\\s+")
private val COMPACT_DASH_SEPARATOR_REGEX = Regex("[\\u2012\\u2013\\u2014-]")
private val LEADING_TRACK_PREFIX_REGEX = Regex(
    pattern = "^\\s*(?:cd\\s*\\d+\\s*[._: -]+)?(?:track\\s*)?0*(\\d{1,4})(?:\\s*/\\s*\\d{1,4})?(?:[._: -]+)?",
    option = RegexOption.IGNORE_CASE
)

fun audioBaseName(value: String?): String {
    val candidate = value?.trim().orEmpty()
    if (candidate.isBlank()) return ""
    val rawBase = File(candidate).nameWithoutExtension.ifBlank { candidate }
    return normalizeAudioText(rawBase)
}

fun bestEffortAudioTitle(value: String?): String {
    val base = audioBaseName(value)
    if (base.isBlank()) return ""
    return parseAudioName(base).title ?: base
}

fun looksLikeGenericAudioTitle(value: String?): Boolean {
    val text = audioBaseName(value)
    if (text.isBlank()) return true
    if (text.matches(Regex("^\\d+$"))) return true
    if (text.matches(Regex("^(?:track|chapter)\\s*\\d+$", RegexOption.IGNORE_CASE))) return true
    return false
}

fun parseAudioName(value: String?): ParsedAudioName {
    val base = audioBaseName(value)
    if (base.isBlank()) return ParsedAudioName()

    val withoutTrackPrefix = base.replaceFirst(LEADING_TRACK_PREFIX_REGEX, "").trim()
    val trackNumber = parseTrackNumber(base) ?: parseTrackNumber(withoutTrackPrefix)
    val titleSource = withoutTrackPrefix.ifBlank { base }
    val segments = splitByDashGroups(titleSource)

    return when {
        segments.size >= 3 -> ParsedAudioName(
            trackNumber = trackNumber,
            artist = segments.firstOrNull(),
            album = segments.getOrNull(1),
            title = segments.drop(2).joinToString(" - ").ifBlank { titleSource }
        )

        segments.size == 2 -> ParsedAudioName(
            trackNumber = trackNumber,
            artist = segments.firstOrNull(),
            title = segments.getOrNull(1)
        )

        else -> ParsedAudioName(
            trackNumber = trackNumber,
            title = titleSource
        )
    }
}

fun parseAudiobookFolderName(value: String?): ParsedAudiobookFolderName {
    val base = audioBaseName(value)
    if (base.isBlank()) return ParsedAudiobookFolderName()

    val segments = splitByDashGroups(base)
    return when {
        segments.size >= 3 -> ParsedAudiobookFolderName(
            title = segments.firstOrNull(),
            artist = segments.lastOrNull(),
            album = segments.drop(1).joinToString(" - ").ifBlank { segments.firstOrNull().orEmpty() }
        )

        segments.size == 2 -> ParsedAudiobookFolderName(
            title = segments.firstOrNull(),
            artist = segments.getOrNull(1),
            album = segments.firstOrNull()
        )

        else -> ParsedAudiobookFolderName(
            title = base,
            album = base
        )
    }
}

/**
 * What is known about a file with this name.
 *
 * @param tags null if they can't be read, then its name has to do.
 */
fun audioTrackMetadata(tags: AudioFileTags?, fileName: String?, coverUri: String? = null): AudioTrackMetadata {
    val name = parseAudioName(fileName)
    val baseName = audioBaseName(fileName)
    val title = firstNonBlank(tags?.title?.let { chooseTitle(it, name, baseName) }, name.title, baseName)
    val artist = firstNonBlank(tags?.artist, tags?.albumArtist, name.artist)
    val album = firstNonBlank(tags?.album, name.album)
    val trackNumber = tags?.trackNumber ?: name.trackNumber
    val durationMs = tags?.durationMillis?.coerceAtLeast(0L) ?: 0L
    val isTitleUseless = title.isNullOrBlank() || audioBaseName(title).equals(baseName, ignoreCase = true)
    if (tags == null || baseName.isNotBlank() && isTitleUseless && artist == null && album == null && trackNumber == null) {
        return AudioTrackMetadata(name.title ?: baseName, name.artist, name.album, name.trackNumber, durationMs)
    }
    return AudioTrackMetadata(title, artist, album, trackNumber, durationMs, coverUri)
}

private fun chooseTitle(rawTitle: String, name: ParsedAudioName, baseName: String): String? {
    val raw = rawTitle.trim()
    val fromName = name.title?.trim().orEmpty()
    return when {
        !looksLikeGenericAudioTitle(raw) && !audioBaseName(raw).equals(baseName, ignoreCase = true) -> raw
        !looksLikeGenericAudioTitle(fromName) -> fromName
        else -> firstNonBlank(fromName, raw, baseName)
    }
}

internal fun firstNonBlank(vararg values: String?): String? = values.firstOrNull { !it.isNullOrBlank() }?.trim()

private fun splitByDashGroups(value: String): List<String> {
    val normalized = normalizeAudioText(value)
    if (normalized.isBlank()) return emptyList()

    val spaced = normalized.split(SPACED_DASH_SEPARATOR_REGEX)
        .map { normalizeAudioText(it) }
        .filter { it.isNotBlank() }
    if (spaced.size > 1) return spaced

    val compactDashCount = normalized.count { COMPACT_DASH_SEPARATOR_REGEX.matches(it.toString()) }
    if (compactDashCount >= 2) {
        val compact = normalized.split(COMPACT_DASH_SEPARATOR_REGEX)
            .map { normalizeAudioText(it) }
            .filter { it.isNotBlank() }
        if (compact.size > 1) return compact
    }

    return listOf(normalized)
}

private fun normalizeAudioText(value: String): String {
    return value
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
}

/** From "3", "03 - Title" or "3/12". */
fun parseTrackNumber(value: String?): Int? {
    val text = value?.trim().orEmpty()
    if (text.isBlank()) return null

    val leading = LEADING_TRACK_PREFIX_REGEX.find(text)
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull()
        ?.takeIf { it > 0 }
    if (leading != null) return leading

    val slashPrefixed = text.substringBefore('/').trim()
    val numeric = slashPrefixed.toIntOrNull()?.takeIf { it > 0 }
    if (numeric != null) return numeric

    val relaxedLeading = Regex("^\\s*0*(\\d{1,4})(?=\\D|$)")
        .find(text)
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull()
        ?.takeIf { it > 0 }
    return relaxedLeading
}

fun commonAudioText(values: Iterable<String?>): String? {
    val filtered = values.mapNotNull { it?.trim()?.takeIf { trimmed -> trimmed.isNotBlank() } }
    if (filtered.isEmpty()) return null
    val distinct = filtered.distinctBy { it.lowercase() }
    return if (distinct.size == 1) distinct.first() else null
}
