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

package org.eu.nl.syu.yareader.audio

import java.io.File
import java.nio.file.Files
import org.eu.nl.syu.yareader.library.FolderAccess
import org.eu.nl.syu.yareader.library.FolderEntry
import org.eu.nl.syu.yareader.library.PlainFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobookScannerTest {
    private val root = Files.createTempDirectory("audiobooks").toFile()
    private val library = PlainFolder(root)
    private var reads = 0

    private fun scan(folder: FolderAccess = library, known: List<AudiobookInfo> = emptyList()) = AudiobookScanner(folder) {
        reads++
        audioTrackMetadata(AudioFileTags(durationMillis = 60_000), it.name)
    }.scan(known.associateBy { it.folderPath })

    private fun write(vararg paths: String) = paths.forEach { path ->
        File(root, "audio/$path").apply { parentFile.mkdirs() }.writeText("sound")
    }

    @After
    fun end() {
        root.deleteRecursively()
    }

    @Test
    fun filesFoldersAndSeriesAreBooks() {
        write(
            "Emma.mp3", "Dune - Frank Herbert/10 Water.mp3", "Dune - Frank Herbert/9 Sand.mp3", "Dune - Frank Herbert/cover.jpg",
            "Tower/The Gate/a.ogg", "Tower/The Stair/a.OGG", "notes.txt", ".hidden/a.mp3", "Pictures/a.jpg"
        )
        val books = scan()!!.associateBy { it.folderPath }
        assertEquals(setOf("Emma.mp3", "Dune - Frank Herbert", "Tower/The Gate", "Tower/The Stair"), books.keys)
        val dune = books.getValue("Dune - Frank Herbert")
        assertEquals("Dune" to "Frank Herbert", dune.title to dune.artist)
        assertEquals(listOf("Dune - Frank Herbert/9 Sand.mp3", "Dune - Frank Herbert/10 Water.mp3"), dune.orderedChapters().map { it.uri })
        assertEquals(listOf("Sand", "Water"), dune.orderedChapters().map { it.title })
        assertEquals("Dune - Frank Herbert/cover.jpg", dune.coverUri)
        assertEquals(120_000L, dune.totalDurationMs)
        assertEquals("Tower" to "Tower", books.getValue("Tower/The Gate").series?.run { rootPath to name })
    }

    @Test
    fun onlyWhatHasChangedIsReadAgain() {
        write("Dune/1.mp3", "Emma.mp3")
        val known = scan()!!
        reads = 0
        write("Dune/2.mp3")
        val books = scan(known = known)!!
        assertEquals(2, reads)
        assertSame(known.first { it.folderPath == "Emma.mp3" }, books.first { it.folderPath == "Emma.mp3" })
    }

    @Test
    fun anAddressOfThePlatformComesFirst() {
        write("Dune/1.mp3", "Dune/cover.png")
        val folder = object : FolderAccess by library {
            override fun list(path: String) = library.list(path)?.map {
                FolderEntry(it.path, it.name, it.isFolder, it.size, it.modifiedAt, "content://tree/${it.path}")
            }
        }
        val book = scan(folder)!!.single()
        assertEquals("content://tree/audio/Dune", book.folderPath)
        assertEquals("content://tree/audio/Dune/1.mp3", book.chapters.single().uri)
        assertEquals("content://tree/audio/Dune/cover.png", book.coverUri)
    }

    @Test
    fun aFolderThatCannotBeReadIsNotEmpty() {
        write("Dune/1.mp3", "Emma/1.mp3")
        val folder = object : FolderAccess by library {
            override fun list(path: String) = if (path == "audio/Dune") null else library.list(path)
        }
        val scanner = AudiobookScanner(folder) { AudioTrackMetadata(null, null, null, null, 0) }
        assertEquals(listOf("Emma"), scanner.scan(emptyMap())?.map { it.folderPath })
        assertEquals(listOf(true, true, false, false), listOf("Dune", "Dune/Part 2", "Dune Messiah", "Emma").map(scanner::isUnknown))
        assertNull(scan(PlainFolder(File(root, "nowhere"))))
    }

    @Test
    fun numbersOfAnyLengthAreCompared() {
        val names = listOf("9.mp3", "010.mp3", "123456789012345678901234.mp3", "223456789012345678901234.mp3")
        assertEquals(names, names.reversed().sortedWith(::naturalCompare))
    }

    @Test
    fun aMissingFolderIsMade() {
        assertEquals(emptyList<AudiobookInfo>(), scan())
        assertTrue(File(root, "audio").isDirectory)
    }

    @Test
    fun tagsAreTakenIfTheySaySomething() {
        assertEquals("Sand", audioTrackMetadata(AudioFileTags(title = "Sand", artist = "Herbert"), "01.mp3").title)
        assertEquals("Water", audioTrackMetadata(AudioFileTags(title = "Track 1"), "01 Water.mp3").title)
        assertEquals(AudioTrackMetadata("Water", "Herbert", "Dune", 3, 0), audioTrackMetadata(null, "03 Herbert - Dune - Water.mp3"))
    }
}
