/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 */

package org.eu.nl.syu.yareader.audio

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import org.eu.nl.syu.yareader.PropNames
import java.io.File

class AudiobookScanner(private val context: Context) {

    data class ScanResult(
        val audiobooks: List<AudiobookInfo>,
        val createdAudioDir: Boolean
    )

    fun scan(syncDirUriString: String): ScanResult {
        val root = runCatching { DocumentFile.fromTreeUri(context, android.net.Uri.parse(syncDirUriString)) }.getOrNull()
            ?: return ScanResult(emptyList(), false)
        val audioRoot = root.findFile("audio") ?: root.createDirectory("audio")
        val audioDir = audioRoot ?: return ScanResult(emptyList(), false)
        val scanned = mutableListOf<AudiobookInfo>()
        val children = audioDir.listFiles().sortedBy { it.name?.lowercase().orEmpty() }
        for (child in children) {
            if (!child.isDirectory || child.name.isNullOrBlank()) continue
            val nested = child.listFiles().sortedBy { it.name?.lowercase().orEmpty() }
            val audioFiles = nested.filter { it.isFile && isAudioFile(it.name.orEmpty()) }
            val nestedDirs = nested.filter { it.isDirectory }
            if (audioFiles.isNotEmpty() && nestedDirs.isEmpty()) {
                scanned += buildSingleAudiobook(child, audioFiles)
            } else if (nestedDirs.isNotEmpty() && audioFiles.isEmpty()) {
                val seriesName = child.name.orEmpty()
                for (bookDir in nestedDirs) {
                    val chapters = bookDir.listFiles().filter { it.isFile && isAudioFile(it.name.orEmpty()) }.sortedBy { it.name?.lowercase().orEmpty() }
                    if (chapters.isNotEmpty()) {
                        scanned += buildSeriesAudiobook(child, seriesName, bookDir, chapters)
                    }
                }
            }
        }
        return ScanResult(scanned, createdAudioDir = true)
    }

    private fun buildSingleAudiobook(folder: DocumentFile, files: List<DocumentFile>): AudiobookInfo {
        val name = folder.name.orEmpty()
        return AudiobookInfo(
            folderPath = folder.uri.toString(),
            folderName = name,
            title = name,
            coverUri = findCoverUri(folder),
            chapters = files.mapIndexed { index, file ->
                AudioChapter(
                    title = titleFromFileName(file.name.orEmpty()),
                    fileName = file.name.orEmpty(),
                    uri = file.uri.toString(),
                    sortOrder = index
                )
            }
        )
    }

    private fun buildSeriesAudiobook(seriesFolder: DocumentFile, seriesName: String, bookFolder: DocumentFile, chapters: List<DocumentFile>): AudiobookInfo {
        val title = bookFolder.name.orEmpty()
        return AudiobookInfo(
            folderPath = bookFolder.uri.toString(),
            folderName = title,
            title = title,
            coverUri = findCoverUri(bookFolder),
            series = AudioSeries(
                rootPath = seriesFolder.uri.toString(),
                name = seriesName,
                displayName = seriesName
            ),
            chapters = chapters.mapIndexed { index, file ->
                AudioChapter(
                    title = titleFromFileName(file.name.orEmpty()),
                    fileName = file.name.orEmpty(),
                    uri = file.uri.toString(),
                    sortOrder = index
                )
            }
        )
    }

    private fun isAudioFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".aac") || lower.endsWith(".flac") || lower.endsWith(".ogg") || lower.endsWith(".wav") || lower.endsWith(".opus")
    }

    private fun titleFromFileName(name: String): String {
        val base = File(name).nameWithoutExtension
        return base.ifEmpty { name }
    }

    private fun findCoverUri(folder: DocumentFile): String? {
        return folder.findFile("cover.jpg")?.uri?.toString()
    }
}
