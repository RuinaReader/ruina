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
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.util.Comparator

class AudiobookScanner(private val context: Context) {

    private data class ChapterScanResult(
        val chapter: AudioChapter,
        val coverUri: String?
    )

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
        val scannedChapter = buildChapter(file, sortOrder = 0)
        val chapter = scannedChapter.chapter
        val fileName = chapter.fileName
        val parsedName = parseAudioName(fileName)
        val parsedFolderName = parseAudiobookFolderName(file.parentFile?.name.orEmpty())
        val coverUri = findCoverUri(file.parentFile ?: file) ?: scannedChapter.coverUri
        val title = firstNonBlank(
            chapter.album,
            parsedFolderName.title,
            parsedFolderName.album,
            chapter.title,
            parsedName.album,
            bestEffortAudioTitle(fileName)
        ) ?: audioBaseName(fileName)
        return AudiobookInfo(
            folderPath = file.uri.toString(),
            folderName = file.parentFile?.name.orEmpty().ifBlank { fileName },
            title = title,
            scannerTitle = title,
            description = null,
            scannerDescription = null,
            coverUri = coverUri,
            scannerCoverUri = coverUri,
            artist = chapter.artist,
            scannerArtist = chapter.artist,
            album = chapter.album,
            scannerAlbum = chapter.album,
            totalDurationMs = chapter.durationMs,
            lastScanTime = System.currentTimeMillis(),
            chapters = listOf(chapter)
        )
    }

    private fun buildSingleAudiobook(folder: DocumentFile, files: List<DocumentFile>): AudiobookInfo {
        val name = folder.name.orEmpty()
        val scannedChapters = files.sortedWith(Comparator { left, right -> naturalCompare(left.name.orEmpty(), right.name.orEmpty()) })
            .mapIndexed { index, file -> buildChapter(file, index) }
        val chapterItems = scannedChapters.map { it.chapter }
        val parsedFolderName = parseAudiobookFolderName(name)
        val coverUri = findCoverUri(folder) ?: scannedChapters.firstNotNullOfOrNull { it.coverUri }
        val artist = commonAudioText(chapterItems.map { it.artist }) ?: parsedFolderName.artist
        val album = commonAudioText(chapterItems.map { it.album }) ?: parsedFolderName.album
        val title = firstNonBlank(
            parsedFolderName.title,
            album,
            chapterItems.firstOrNull()?.album,
            chapterItems.firstOrNull()?.title,
            audioBaseName(name)
        ) ?: audioBaseName(name)
        return AudiobookInfo(
            folderPath = folder.uri.toString(),
            folderName = name,
            title = title,
            scannerTitle = title,
            description = null,
            scannerDescription = null,
            coverUri = coverUri,
            scannerCoverUri = coverUri,
            artist = artist,
            scannerArtist = artist,
            album = album,
            scannerAlbum = album,
            totalDurationMs = chapterItems.sumOf { it.durationMs },
            lastScanTime = System.currentTimeMillis(),
            chapters = chapterItems
        )
    }

    private fun buildSeriesAudiobook(seriesFolder: DocumentFile, seriesName: String, bookFolder: DocumentFile, chapters: List<DocumentFile>): AudiobookInfo {
        val bookFolderName = bookFolder.name.orEmpty()
        val scannedChapters = chapters.sortedWith(Comparator { left, right -> naturalCompare(left.name.orEmpty(), right.name.orEmpty()) })
            .mapIndexed { index, file -> buildChapter(file, index) }
        val chapterItems = scannedChapters.map { it.chapter }
        val parsedBookName = parseAudiobookFolderName(bookFolderName)
        val coverUri = findCoverUri(bookFolder) ?: scannedChapters.firstNotNullOfOrNull { it.coverUri }
        val artist = commonAudioText(chapterItems.map { it.artist }) ?: parsedBookName.artist
        val album = commonAudioText(chapterItems.map { it.album })
        val title = firstNonBlank(
            parsedBookName.album,
            parsedBookName.title,
            album,
            audioBaseName(bookFolderName)
        ) ?: audioBaseName(bookFolderName)
        return AudiobookInfo(
            folderPath = bookFolder.uri.toString(),
            folderName = title,
            title = title,
            scannerTitle = title,
            description = null,
            scannerDescription = null,
            coverUri = coverUri,
            scannerCoverUri = coverUri,
            artist = artist,
            scannerArtist = artist,
            album = album,
            scannerAlbum = album,
            totalDurationMs = chapterItems.sumOf { it.durationMs },
            lastScanTime = System.currentTimeMillis(),
            series = AudioSeries(
                rootPath = seriesFolder.uri.toString(),
                name = seriesName,
                displayName = seriesName,
                scannerDisplayName = seriesName,
                lastScanTime = System.currentTimeMillis()
            ),
            scannerSeries = AudioSeries(
                rootPath = seriesFolder.uri.toString(),
                name = seriesName,
                displayName = seriesName,
                scannerDisplayName = seriesName,
                lastScanTime = System.currentTimeMillis()
            ),
            chapters = chapterItems
        )
    }

    private fun buildChapter(file: DocumentFile, sortOrder: Int): ChapterScanResult {
        val metadata = AudioMetadataParser.read(context, file.uri, file.name)
        val fileName = file.name.orEmpty()
        val parsedName = parseAudioName(fileName)
        val metadataTitle = metadata.title?.takeUnless {
            looksLikeGenericAudioTitle(it) || audioBaseName(it).equals(audioBaseName(fileName), ignoreCase = true)
        }
        val parsedTitle = parsedName.title?.takeUnless(::looksLikeGenericAudioTitle)
        val metadataArtist = metadata.artist?.takeUnless(::looksLikeGenericAudioTitle)
        val parsedArtist = parsedName.artist?.takeUnless(::looksLikeGenericAudioTitle)
        val metadataAlbum = metadata.album?.takeUnless(::looksLikeGenericAudioTitle)
        val parsedAlbum = parsedName.album?.takeUnless(::looksLikeGenericAudioTitle)
        val chapter = AudioChapter(
            title = firstNonBlank(metadataTitle, parsedTitle, bestEffortAudioTitle(fileName)) ?: audioBaseName(fileName),
            fileName = fileName,
            uri = file.uri.toString(),
            sortOrder = sortOrder,
            trackNumber = metadata.trackNumber ?: parsedName.trackNumber,
            artist = firstNonBlank(metadataArtist, parsedArtist),
            album = firstNonBlank(metadataAlbum, parsedAlbum),
            durationMs = metadata.durationMs,
        )
        return ChapterScanResult(chapter = chapter, coverUri = metadata.coverUri)
    }

    private fun isAudioFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".flac") || lower.endsWith(".ogg") || lower.endsWith(".wav") || lower.endsWith(".opus")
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

    private fun firstNonBlank(vararg values: String?): String? {
        return values.firstOrNull { !it.isNullOrBlank() }?.trim()
    }
}
