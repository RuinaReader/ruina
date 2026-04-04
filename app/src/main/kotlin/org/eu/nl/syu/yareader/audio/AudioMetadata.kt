/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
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

private data class ParsedAudioName(
    val trackNumber: Int? = null,
    val artist: String? = null,
    val album: String? = null,
    val title: String? = null,
)

object AudioMetadataParser {
    fun read(
        context: Context,
        uri: Uri,
        fallbackName: String? = null
    ): AudioTrackMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                retriever.setDataSource(pfd.fileDescriptor)
                fromRetriever(retriever, context, uri, fallbackName)
            } ?: fromFilenameOnly(context, uri, fallbackName)
        } catch (_: Exception) {
            fromFilenameOnly(context, uri, fallbackName)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun fromRetriever(
        retriever: MediaMetadataRetriever,
        context: Context,
        uri: Uri,
        fallbackName: String?
    ): AudioTrackMetadata {
        val parsedName = parseName(fallbackName)
        val title = firstNonBlank(
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
            parsedName.title,
            fallbackBaseName(fallbackName)
        )
        val artist = firstNonBlank(
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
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

    private fun fromFilenameOnly(
        context: Context,
        uri: Uri,
        fallbackName: String?
    ): AudioTrackMetadata {
        val parsedName = parseName(fallbackName)
        return AudioTrackMetadata(
            title = parsedName.title ?: fallbackBaseName(fallbackName),
            artist = parsedName.artist,
            album = parsedName.album,
            trackNumber = parsedName.trackNumber,
            durationMs = 0L,
            coverUri = null
        )
    }

    private fun parseName(name: String?): ParsedAudioName {
        val base = fallbackBaseName(name)
        if (base.isBlank()) return ParsedAudioName()

        val strippedTrack = base.replaceFirst(Regex("^\\s*(\\d{1,4})(?:[._\\- ]+|\\s+)?"), "")
        val trackNumber = parseTrackNumber(base) ?: parseTrackNumber(strippedTrack)
        val segments = strippedTrack.split(Regex("\\s+-\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        return when {
            segments.size >= 3 -> ParsedAudioName(
                trackNumber = trackNumber,
                artist = segments.firstOrNull(),
                album = segments.getOrNull(1),
                title = segments.drop(2).joinToString(" - ").ifBlank { strippedTrack }
            )
            segments.size == 2 -> ParsedAudioName(
                trackNumber = trackNumber,
                artist = segments.firstOrNull(),
                title = segments.getOrNull(1)
            )
            else -> ParsedAudioName(
                trackNumber = trackNumber,
                title = strippedTrack.ifBlank { base }
            )
        }
    }

    private fun fallbackBaseName(name: String?): String {
        val value = name?.trim().orEmpty()
        if (value.isBlank()) return ""
        return File(value).nameWithoutExtension.ifBlank { value }
    }

    private fun parseTrackNumber(value: String?): Int? {
        val text = value?.trim().orEmpty()
        if (text.isBlank()) return null
        val leading = Regex("^\\s*0*(\\d{1,4})").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (leading != null && leading > 0) return leading
        val numeric = text.substringBefore('/').trim()
        return numeric.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun firstNonBlank(vararg values: String?): String? {
        return values.firstOrNull { !it.isNullOrBlank() }?.trim()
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
