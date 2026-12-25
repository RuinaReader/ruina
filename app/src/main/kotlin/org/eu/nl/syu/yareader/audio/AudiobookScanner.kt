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
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import org.eu.nl.syu.yareader.core.SRLog

/**
 * Finds the audiobooks in the "audio" folder of the sync folder. A file is a book, a folder with files is
 * a book with chapters, and a folder with such folders is a series.
 */
internal class AudiobookScanner(private val context: Context) {
    private class Entry(val id: String, val name: String, val isFolder: Boolean, val uri: Uri) {
        val isAudio = !isFolder && name.substringAfterLast('.', "").lowercase() in AUDIO_TYPES
    }

    private class Chapter(val chapter: AudioChapter, val coverUri: String?)

    /**
     * @param known the books by their folder that needn't be read again if they still have the same files.
     * @return null if the folder can't be read.
     */
    fun scan(syncFolder: String, known: Map<String, AudiobookInfo>): List<AudiobookInfo>? {
        val tree = syncFolder.toUri()
        val audio = try {
            val root = list(tree, DocumentsContract.getTreeDocumentId(tree))
            root.firstOrNull { it.isFolder && it.name == FOLDER }?.id ?: run {
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                DocumentsContract.createDocument(context.contentResolver, parent, Document.MIME_TYPE_DIR, FOLDER)
                return emptyList()
            }
        } catch (e: Exception) {
            log.error("can't read the sync folder", e)
            return null
        }
        val found = ArrayList<AudiobookInfo>()
        for (entry in listOrNull(tree, audio) ?: return null) {
            if (entry.isAudio) {
                found += known.unchanged(entry, listOf(entry)) ?: fileBook(entry)
            } else if (entry.isFolder) {
                val inside = listOrNull(tree, entry.id) ?: return null
                val files = inside.filter { it.isAudio }
                if (files.isNotEmpty()) {
                    found += known.unchanged(entry, files) ?: folderBook(entry, files, inside, series = null)
                } else {
                    for (folder in inside.filter { it.isFolder }) {
                        val content = listOrNull(tree, folder.id) ?: return null
                        val chapters = content.filter { it.isAudio }
                        if (chapters.isNotEmpty()) found += known.unchanged(folder, chapters) ?: folderBook(folder, chapters, content, series = entry)
                    }
                }
            }
        }
        return found
    }

    private fun Map<String, AudiobookInfo>.unchanged(entry: Entry, files: List<Entry>): AudiobookInfo? =
        get(entry.uri.toString())?.takeIf { book ->
            book.chapters.all { it.durationMs > 0 } && book.chapters.mapTo(HashSet()) { it.uri } == files.mapTo(HashSet()) { it.uri.toString() }
        }

    private fun listOrNull(tree: Uri, id: String): List<Entry>? = try {
        list(tree, id)
    } catch (e: Exception) {
        log.error("can't read a folder with audiobooks", e)
        null
    }

    /** All at once: asking each file for its name takes far longer. */
    private fun list(tree: Uri, id: String): List<Entry> {
        val entries = ArrayList<Entry>()
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        val cursor = context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)
            ?: error("no answer")
        cursor.use {
            while (it.moveToNext()) {
                val child = it.getString(0)
                val name = it.getString(1) ?: continue
                if (name.startsWith(".")) continue
                entries += Entry(child, name, it.getString(2) == Document.MIME_TYPE_DIR, DocumentsContract.buildDocumentUriUsingTree(tree, child))
            }
        }
        return entries.sortedWith { left, right -> naturalCompare(left.name, right.name) }
    }

    private fun fileBook(file: Entry): AudiobookInfo {
        val read = readChapter(file, 0)
        val name = parseAudioName(file.name)
        val title = firstNonBlank(read.chapter.album, read.chapter.title, name.album, bestEffortAudioTitle(file.name)) ?: audioBaseName(file.name)
        return book(file, title, read.chapter.artist, read.chapter.album, read.coverUri, listOf(read.chapter), series = null)
    }

    private fun folderBook(folder: Entry, files: List<Entry>, inside: List<Entry>, series: Entry?): AudiobookInfo {
        val read = files.mapIndexed { index, file -> readChapter(file, index) }
        val chapters = read.map { it.chapter }
        val name = parseAudiobookFolderName(folder.name)
        val album = commonAudioText(chapters.map { it.album })
        val title = firstNonBlank(if (series != null) name.album else null, name.title, album, audioBaseName(folder.name)) ?: folder.name
        val pictures = inside.filter { !it.isFolder && it.name.substringAfterLast('.', "").lowercase() in PICTURE_TYPES }
        val cover = COVER_NAMES.firstNotNullOfOrNull { wanted -> pictures.firstOrNull { it.name.substringBeforeLast('.').equals(wanted, ignoreCase = true) } }
            ?: pictures.singleOrNull()
        return book(
            folder, title,
            artist = commonAudioText(chapters.map { it.artist }) ?: name.artist,
            album = album ?: name.album.takeIf { series == null },
            coverUri = cover?.uri?.toString() ?: read.firstNotNullOfOrNull { it.coverUri },
            chapters = chapters,
            series = series?.let {
                AudioSeries(
                    rootPath = it.uri.toString(), name = it.name, displayName = it.name, scannerDisplayName = it.name,
                    lastScanTime = System.currentTimeMillis()
                )
            }
        )
    }

    private fun book(
        entry: Entry,
        title: String,
        artist: String?,
        album: String?,
        coverUri: String?,
        chapters: List<AudioChapter>,
        series: AudioSeries?
    ) = AudiobookInfo(
        folderPath = entry.uri.toString(), folderName = entry.name,
        title = title, scannerTitle = title,
        coverUri = coverUri, scannerCoverUri = coverUri,
        artist = artist, scannerArtist = artist,
        album = album, scannerAlbum = album,
        series = series, scannerSeries = series,
        totalDurationMs = chapters.sumOf { it.durationMs },
        lastScanTime = System.currentTimeMillis(),
        chapters = chapters
    )

    private fun readChapter(file: Entry, sortOrder: Int): Chapter {
        val tags = AudioMetadataParser.read(context, file.uri, file.name)
        val name = parseAudioName(file.name)
        fun String?.telling() = this?.takeUnless(::looksLikeGenericAudioTitle)
        val title = tags.title.telling()?.takeUnless { audioBaseName(it).equals(audioBaseName(file.name), ignoreCase = true) }
        val chapter = AudioChapter(
            title = firstNonBlank(title, name.title.telling(), bestEffortAudioTitle(file.name)) ?: audioBaseName(file.name),
            fileName = file.name,
            uri = file.uri.toString(),
            sortOrder = sortOrder,
            trackNumber = tags.trackNumber ?: name.trackNumber,
            artist = firstNonBlank(tags.artist.telling(), name.artist.telling()),
            album = firstNonBlank(tags.album.telling(), name.album.telling()),
            durationMs = tags.durationMs
        )
        return Chapter(chapter, tags.coverUri)
    }

    private fun firstNonBlank(vararg values: String?): String? = values.firstOrNull { !it.isNullOrBlank() }?.trim()

    companion object {
        private val log = SRLog.create("audioscan")
        const val FOLDER = "audio"
        private val AUDIO_TYPES = setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "wav", "opus")
        private val PICTURE_TYPES = setOf("jpg", "jpeg", "png", "webp")
        private val COVER_NAMES = listOf("cover", "folder", "front")
    }
}
