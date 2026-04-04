/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 */

package org.eu.nl.syu.yareader.audio

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.Comparator

class AudiobookScanner(private val context: Context) {

    data class ScanResult(
        val audiobooks: List<AudiobookInfo>,
        val createdAudioDir: Boolean
    )

    fun scan(syncDirUriString: String): ScanResult {
        val root = runCatching { DocumentFile.fromTreeUri(context, Uri.parse(syncDirUriString)) }.getOrNull()
            ?: return ScanResult(emptyList(), false)
        val createdAudioDir = root.findFile("audio") == null
        val audioRoot = root.findFile("audio") ?: root.createDirectory("audio")
        val audioDir = audioRoot ?: return ScanResult(emptyList(), false)
        val scanned = mutableListOf<AudiobookInfo>()
        val entries = audioDir.listFiles().sortedWith(Comparator { left, right -> naturalCompare(left.name.orEmpty(), right.name.orEmpty()) })
        val rootAudioFiles = entries.filter { it.isFile && isAudioFile(it.name.orEmpty()) }
        rootAudioFiles.forEach { file ->
            scanned += buildStandaloneFileAudiobook(file)
        }
        val children = entries.filter { it.isDirectory && !it.name.isNullOrBlank() }
        for (child in children) {
            val nested = child.listFiles().sortedWith(Comparator { left, right -> naturalCompare(left.name.orEmpty(), right.name.orEmpty()) })
            val audioFiles = nested.filter { it.isFile && isAudioFile(it.name.orEmpty()) }
            val nestedDirs = nested.filter { it.isDirectory }
            if (audioFiles.isNotEmpty() && nestedDirs.isEmpty()) {
                scanned += buildSingleAudiobook(child, audioFiles)
            } else if (audioFiles.isEmpty() && nestedDirs.isNotEmpty()) {
                val seriesName = child.name.orEmpty()
                for (bookDir in nestedDirs) {
                    val bookChildren = bookDir.listFiles().sortedWith(Comparator { left, right -> naturalCompare(left.name.orEmpty(), right.name.orEmpty()) })
                    val chapters = bookChildren.filter { it.isFile && isAudioFile(it.name.orEmpty()) }
                    val nestedBookDirs = bookChildren.filter { it.isDirectory }
                    if (chapters.isNotEmpty() && nestedBookDirs.isEmpty()) {
                        scanned += buildSeriesAudiobook(child, seriesName, bookDir, chapters)
                    }
                }
            }
        }
        return ScanResult(scanned, createdAudioDir = createdAudioDir)
    }

    private fun buildStandaloneFileAudiobook(file: DocumentFile): AudiobookInfo {
        val metadata = AudioMetadataParser.read(context, file.uri, file.name)
        val fileName = file.name.orEmpty()
        val chapter = AudioChapter(
            title = metadata.title ?: titleFromFileName(fileName),
            fileName = fileName,
            uri = file.uri.toString(),
            sortOrder = 0,
            trackNumber = metadata.trackNumber,
            artist = metadata.artist,
            album = metadata.album,
            durationMs = metadata.durationMs,
        )
        return AudiobookInfo(
            folderPath = file.uri.toString(),
            folderName = file.parentFile?.name.orEmpty().ifBlank { fileName },
            title = metadata.album ?: chapter.title,
            coverUri = findCoverUri(file.parentFile ?: file) ?: metadata.coverUri,
            artist = metadata.artist,
            album = metadata.album,
            totalDurationMs = metadata.durationMs,
            lastScanTime = System.currentTimeMillis(),
            chapters = listOf(chapter)
        )
    }

    private fun buildSingleAudiobook(folder: DocumentFile, files: List<DocumentFile>): AudiobookInfo {
        val name = folder.name.orEmpty()
        val scannedChapters = files.sortedWith(Comparator { left, right -> naturalCompare(left.name.orEmpty(), right.name.orEmpty()) })
            .mapIndexed { index, file -> buildChapter(file, index) }
        val coverUri = findCoverUri(folder)
        val artist = commonAudioText(scannedChapters.map { it.artist })
        val album = commonAudioText(scannedChapters.map { it.album })
        val title = album ?: scannedChapters.firstOrNull()?.title ?: titleFromFolderName(name)
        return AudiobookInfo(
            folderPath = folder.uri.toString(),
            folderName = name,
            title = title,
            coverUri = coverUri,
            artist = artist,
            album = album,
            totalDurationMs = scannedChapters.sumOf { it.durationMs },
            lastScanTime = System.currentTimeMillis(),
            chapters = scannedChapters
        )
    }

    private fun buildSeriesAudiobook(seriesFolder: DocumentFile, seriesName: String, bookFolder: DocumentFile, chapters: List<DocumentFile>): AudiobookInfo {
        val title = bookFolder.name.orEmpty()
        val scannedChapters = chapters.sortedWith(Comparator { left, right -> naturalCompare(left.name.orEmpty(), right.name.orEmpty()) })
            .mapIndexed { index, file -> buildChapter(file, index) }
        val coverUri = findCoverUri(bookFolder)
        val artist = commonAudioText(scannedChapters.map { it.artist })
        val album = commonAudioText(scannedChapters.map { it.album }) ?: title
        return AudiobookInfo(
            folderPath = bookFolder.uri.toString(),
            folderName = title,
            title = album,
            coverUri = coverUri,
            artist = artist,
            album = album,
            totalDurationMs = scannedChapters.sumOf { it.durationMs },
            lastScanTime = System.currentTimeMillis(),
            series = AudioSeries(
                rootPath = seriesFolder.uri.toString(),
                name = seriesName,
                displayName = seriesName,
                lastScanTime = System.currentTimeMillis()
            ),
            chapters = scannedChapters
        )
    }

    private fun buildChapter(file: DocumentFile, sortOrder: Int): AudioChapter {
        val metadata = AudioMetadataParser.read(context, file.uri, file.name)
        val fileName = file.name.orEmpty()
        return AudioChapter(
            title = metadata.title ?: titleFromFileName(fileName),
            fileName = fileName,
            uri = file.uri.toString(),
            sortOrder = sortOrder,
            trackNumber = metadata.trackNumber,
            artist = metadata.artist,
            album = metadata.album,
            durationMs = metadata.durationMs,
        )
    }

    private fun isAudioFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".flac") || lower.endsWith(".ogg") || lower.endsWith(".wav") || lower.endsWith(".opus")
    }

    private fun titleFromFileName(name: String): String {
        val base = File(name).nameWithoutExtension
        val parsed = parseNameParts(base)
        return parsed.title ?: base.ifEmpty { name }
    }

    private fun titleFromFolderName(name: String): String {
        return parseNameParts(name).title ?: name
    }

    private fun parseNameParts(name: String): ParsedAudioName {
        val base = File(name).nameWithoutExtension.ifBlank { name }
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

    private fun parseTrackNumber(value: String?): Int? {
        val text = value?.trim().orEmpty()
        if (text.isBlank()) return null
        val numeric = text.substringBefore('/').trim()
        return numeric.toIntOrNull() ?: numeric.replace(Regex("^0+(?!$)"), "").toIntOrNull()
    }

    private fun findCoverUri(folder: DocumentFile): String? {
        val candidates = listOf("cover.jpg", "cover.jpeg", "cover.png", "folder.jpg", "folder.png")
        for (candidate in candidates) {
            folder.findFile(candidate)?.uri?.toString()?.let { return it }
        }
        return folder.listFiles()
            .firstOrNull { it.isFile && it.name?.lowercase()?.startsWith("cover.") == true }
            ?.uri
            ?.toString()
    }

    private data class ParsedAudioName(
        val trackNumber: Int? = null,
        val artist: String? = null,
        val album: String? = null,
        val title: String? = null,
    )
}
