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

import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.library.FolderAccess
import org.eu.nl.syu.yareader.library.FolderEntry

/**
 * Finds the audiobooks in the "audio" folder of the [library] folder. A file is a book, a folder with files is
 * a book with chapters, and a folder with such folders is a series.
 *
 * What the user has done with a book is kept by the addresses that it gets here. They are those that the players of this
 * platform understand, and otherwise the path below the "audio" folder. **They must never change.**
 */
class AudiobookScanner(private val library: FolderAccess, private val read: (FolderEntry) -> AudioTrackMetadata) {
    private class Entry(val file: FolderEntry) {
        val name get() = file.name
        val isFolder get() = file.isFolder
        val address = file.platformId ?: file.path.removePrefix("$FOLDER/")
        val isAudio = !isFolder && name.substringAfterLast('.', "").lowercase() in AUDIO_TYPES
    }

    private class Chapter(val chapter: AudioChapter, val coverUri: String?)

    private val unreadable = ArrayList<String>()

    /** Whether the last [scan] could not look there, so that nothing is known about a book in this [folderPath]. */
    fun isUnknown(folderPath: String): Boolean = unreadable.any { folderPath == it || folderPath.startsWith("$it/") || folderPath.startsWith("$it%2F") }

    /**
     * Folders of books that can't be read are left out, see [isUnknown].
     *
     * @param known the books by their folder that needn't be read again if they still have the same files.
     * @return null if the folder can't be read.
     */
    fun scan(known: Map<String, AudiobookInfo>): List<AudiobookInfo>? {
        unreadable.clear()
        val root = list("") ?: return null
        val audio = root.firstOrNull { it.isFolder && it.name == FOLDER }
            ?: return if (library.makeFolder(FOLDER)) emptyList() else null
        val found = ArrayList<AudiobookInfo>()
        for (entry in list(audio.file.path) ?: return null) {
            if (entry.isAudio) {
                found += known.unchanged(entry, listOf(entry)) ?: fileBook(entry)
            } else if (entry.isFolder) {
                val inside = list(entry.file.path)
                if (inside == null) {
                    unreadable += entry.address
                    continue
                }
                val files = inside.filter { it.isAudio }
                if (files.isNotEmpty()) {
                    found += known.unchanged(entry, files) ?: folderBook(entry, files, inside, series = null)
                } else {
                    for (folder in inside.filter { it.isFolder }) {
                        val content = list(folder.file.path)
                        if (content == null) {
                            unreadable += folder.address
                            continue
                        }
                        val chapters = content.filter { it.isAudio }
                        if (chapters.isNotEmpty()) found += known.unchanged(folder, chapters) ?: folderBook(folder, chapters, content, series = entry)
                    }
                }
            }
        }
        return found
    }

    private fun Map<String, AudiobookInfo>.unchanged(entry: Entry, files: List<Entry>): AudiobookInfo? =
        get(entry.address)?.takeIf { book ->
            book.chapters.all { it.durationMs > 0 } && book.chapters.mapTo(HashSet()) { it.uri } == files.mapTo(HashSet()) { it.address }
        }

    /** @return null if it can't be read. */
    private fun list(path: String): List<Entry>? {
        val entries = library.list(path)
        if (entries == null) log.error("can't read the folder '$path'")
        return entries?.filter { it.name.isNotEmpty() && !it.name.startsWith(".") }?.map(::Entry)
            ?.sortedWith { left, right -> naturalCompare(left.name, right.name) }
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
            coverUri = cover?.address ?: read.firstNotNullOfOrNull { it.coverUri },
            chapters = chapters,
            series = series?.let {
                AudioSeries(
                    rootPath = it.address, name = it.name, displayName = it.name, scannerDisplayName = it.name,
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
        folderPath = entry.address, folderName = entry.name,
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
        val tags = read(file.file)
        val name = parseAudioName(file.name)
        fun String?.telling() = this?.takeUnless(::looksLikeGenericAudioTitle)
        val title = tags.title.telling()?.takeUnless { audioBaseName(it).equals(audioBaseName(file.name), ignoreCase = true) }
        val chapter = AudioChapter(
            title = firstNonBlank(title, name.title.telling(), bestEffortAudioTitle(file.name)) ?: audioBaseName(file.name),
            fileName = file.name,
            uri = file.address,
            sortOrder = sortOrder,
            trackNumber = tags.trackNumber ?: name.trackNumber,
            artist = firstNonBlank(tags.artist.telling(), name.artist.telling()),
            album = firstNonBlank(tags.album.telling(), name.album.telling()),
            durationMs = tags.durationMs
        )
        return Chapter(chapter, tags.coverUri)
    }

    companion object {
        private val log = SRLog.create("audioscan")
        const val FOLDER = "audio"
        private val AUDIO_TYPES = setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "wav", "opus")
        private val PICTURE_TYPES = setOf("jpg", "jpeg", "png", "webp")
        private val COVER_NAMES = listOf("cover", "folder", "front")
    }
}
