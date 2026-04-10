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

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import kotlin.math.max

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

object AudioMetadataParser {
    fun read(
        context: Context,
        uri: Uri,
        fallbackName: String? = null
    ): AudioTrackMetadata {
        val log = org.eu.nl.syu.yareader.core.SRLog.create("AudioMetadataParser")
        log.info("Reading metadata for: $fallbackName uri=$uri")
        val retriever = MediaMetadataRetriever()
        var afd: android.content.res.AssetFileDescriptor? = null
        var pfd: android.os.ParcelFileDescriptor? = null
        return try {
            val metadata = runCatching {
                if (uri.scheme == "content") {
                    try {
                        afd = context.contentResolver.openAssetFileDescriptor(uri, "r")
                        if (afd != null) {
                            if (afd.length > 0L) {
                                retriever.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                            } else {
                                retriever.setDataSource(afd.fileDescriptor)
                            }
                        } else {
                            pfd = context.contentResolver.openFileDescriptor(uri, "r")
                            if (pfd != null) {
                                retriever.setDataSource(pfd.fileDescriptor)
                            } else {
                                retriever.setDataSource(context, uri)
                            }
                        }
                    } catch (e: Exception) {
                        try { retriever.setDataSource(context, uri) } catch (_: Exception) {}
                    }
                } else {
                    retriever.setDataSource(context, uri)
                }
                val md = fromRetriever(retriever, context, uri, fallbackName)
                log.info("fromRetriever extracted -> duration=${md.durationMs}, title='${md.title}', artist='${md.artist}'")
                md
            }.getOrElse {
                log.error("Exception during setDataSource or fromRetriever for $fallbackName", it)
                fromFilenameOnly(fallbackName, 0L)
            }
            if (metadata.isProbablyUnusable(fallbackName)) {
                log.warn("Metadata isProbablyUnusable for $fallbackName. duration=${metadata.durationMs}. Falling back to filename")
                fromFilenameOnly(fallbackName, metadata.durationMs)
            } else {
                log.info("Successfully read metadata for $fallbackName")
                metadata
            }
        } catch (e: Exception) {
            log.error("Unexpected exception in read for $fallbackName", e)
            fromFilenameOnly(fallbackName, 0L)
        } finally {
            runCatching { afd?.close() }
            runCatching { pfd?.close() }
            runCatching { retriever.release() }
        }
    }

    private fun fromRetriever(
        retriever: MediaMetadataRetriever,
        context: Context,
        uri: Uri,
        fallbackName: String?
    ): AudioTrackMetadata {
        val parsedName = parseAudioName(fallbackName)
        val baseName = audioBaseName(fallbackName)
        val title = firstNonBlank(
            resolveTitle(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                parsedName,
                fallbackName
            ),
            parsedName.title,
            baseName
        )
        val artist = firstNonBlank(
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR),
            parsedName.artist
        )
        val album = firstNonBlank(
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
            parsedName.album
        )
        val trackNumber = parseTrackNumber(
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
        ) ?: parsedName.trackNumber
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.coerceAtLeast(0L)
            ?: 0L
        val coverUri = retriever.embeddedPicture?.let { picture ->
            saveEmbeddedPicture(context, uri, picture)
        }
        return AudioTrackMetadata(
            title = title,
            artist = artist,
            album = album,
            trackNumber = trackNumber,
            durationMs = durationMs,
            coverUri = coverUri
        )
    }

    private fun fromFilenameOnly(fallbackName: String?, durationMs: Long = 0L): AudioTrackMetadata {
        val parsedName = parseAudioName(fallbackName)
        return AudioTrackMetadata(
            title = parsedName.title ?: audioBaseName(fallbackName),
            artist = parsedName.artist,
            album = parsedName.album,
            trackNumber = parsedName.trackNumber,
            durationMs = durationMs,
            coverUri = null
        )
    }

    private fun firstNonBlank(vararg values: String?): String? {
        return values.firstOrNull { !it.isNullOrBlank() }?.trim()
    }

    private fun resolveTitle(rawTitle: String?, parsedName: ParsedAudioName, fallbackName: String?): String? {
        val normalizedRawTitle = rawTitle?.trim().orEmpty()
        val baseName = audioBaseName(fallbackName)
        val parsedTitle = parsedName.title?.trim().orEmpty()
        val parsedLooksUseful = parsedTitle.isNotBlank() && !looksLikeGenericAudioTitle(parsedTitle)
        val rawLooksUseful = normalizedRawTitle.isNotBlank() && !looksLikeGenericAudioTitle(normalizedRawTitle)
        val rawMatchesFileName = audioBaseName(normalizedRawTitle).equals(baseName, ignoreCase = true)

        if (rawLooksUseful && !rawMatchesFileName) {
            return normalizedRawTitle
        }
        if (parsedLooksUseful) {
            return parsedTitle
        }
        return firstNonBlank(parsedTitle, normalizedRawTitle, baseName)
    }



    private fun AudioTrackMetadata.isProbablyUnusable(fallbackName: String?): Boolean {
        val baseName = audioBaseName(fallbackName)
        if (baseName.isBlank()) return false
        val isTitleUseless = title.isNullOrBlank() || audioBaseName(title).equals(baseName, ignoreCase = true)
        val hasMeaningfulTags = !artist.isNullOrBlank() || !album.isNullOrBlank() || trackNumber != null

        return isTitleUseless && !hasMeaningfulTags
    }

    private fun saveEmbeddedPicture(context: Context, sourceUri: Uri, picture: ByteArray): String? {
        val hash = sha256(sourceUri.toString() + ":" + picture.contentHashCode())
        val dir = File(context.cacheDir, "audio_covers")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "$hash.jpg")
        return try {
            if (!file.exists() || file.length() != picture.size.toLong()) {
                file.outputStream().use { it.write(picture) }
            }
            Uri.fromFile(file).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return buildString(digest.size * 2) {
            digest.forEach { append("%02x".format(it)) }
        }
    }
}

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

private fun parseTrackNumber(value: String?): Int? {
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

fun naturalCompare(left: String, right: String): Int {
    val leftParts = splitNatural(left)
    val rightParts = splitNatural(right)
    val count = max(leftParts.size, rightParts.size)
    for (index in 0 until count) {
        val l = leftParts.getOrNull(index) ?: return -1
        val r = rightParts.getOrNull(index) ?: return 1
        val result = when {
            l.isDigits && r.isDigits -> l.text.toLong().compareTo(r.text.toLong())
            l.isDigits -> -1
            r.isDigits -> 1
            else -> l.text.compareTo(r.text, ignoreCase = true)
        }
        if (result != 0) return result
    }
    return left.compareTo(right, ignoreCase = true)
}

fun commonAudioText(values: Iterable<String?>): String? {
    val filtered = values.mapNotNull { it?.trim()?.takeIf { trimmed -> trimmed.isNotBlank() } }
    if (filtered.isEmpty()) return null
    val distinct = filtered.distinctBy { it.lowercase() }
    return if (distinct.size == 1) distinct.first() else null
}

private data class NaturalPart(val text: String, val isDigits: Boolean)

private fun splitNatural(value: String): List<NaturalPart> {
    if (value.isBlank()) return listOf(NaturalPart("", false))
    val parts = mutableListOf<NaturalPart>()
    var start = 0
    var digits = value[0].isDigit()
    for (index in 1..value.length) {
        val isBoundary = index == value.length || value[index].isDigit() != digits
        if (isBoundary) {
            parts += NaturalPart(value.substring(start, index), digits)
            start = index
            if (index < value.length) digits = value[index].isDigit()
        }
    }
    return parts
}
