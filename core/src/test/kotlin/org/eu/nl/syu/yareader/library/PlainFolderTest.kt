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

package org.eu.nl.syu.yareader.library

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import org.eu.nl.syu.yareader.engine.EngineInput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlainFolderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var root: File
    private lateinit var folder: PlainFolder

    @Before
    fun prepare() {
        root = temporary.newFolder("library")
        folder = PlainFolder(root)
    }

    private fun write(path: String, text: String = "old") = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun source(text: String): InputStream = ByteArrayInputStream(text.toByteArray())

    /** All files with what is in them, also the hidden ones. */
    private fun files() = root.walk().filter { it.isFile }.associate { it.relativeTo(root).path to it.readText() }.toSortedMap().toMap()

    @Test
    fun whatIsInAFolder() {
        write("files/novels/book.epub", "12345")
        write("beside.fb2")
        assertEquals(setOf("files" to true, "beside.fb2" to false), folder.list("")!!.map { it.path to it.isFolder }.toSet())
        val book = folder.list("files/novels/")!!.single()
        assertEquals(listOf("files/novels/book.epub", "book.epub", 5L, null), listOf(book.path, book.name, book.size, book.platformId))
        assertEquals(File(root, "files/novels/book.epub").lastModified(), book.modifiedAt)
        assertEquals(emptyList<FolderEntry>(), PlainFolder(temporary.newFolder("empty")).list(""))
        assertNull("not the same as an empty one", folder.list("gone"))
        assertNull(folder.list("beside.fb2"))
    }

    @Test
    fun allFilesOfAFolder() {
        for (path in listOf("beside.fb2", "files/one.epub", "files/deep/er/two.epub", "removed/old.epub")) write(path)
        java.nio.file.Files.createSymbolicLink(File(root, "files/again").toPath(), root.toPath())
        fun paths(found: FolderFiles) = found.files.map { it.path }.toSet()

        val all = folder.allFiles()
        assertEquals(setOf("beside.fb2", "files/one.epub", "files/deep/er/two.epub", "removed/old.epub"), paths(all))
        assertTrue(all.isComplete && !all.isStopped)
        assertEquals(setOf("beside.fb2", "files/one.epub"), paths(folder.allFiles { it.name == "files" }))
        assertTrue(folder.allFiles({ true }).isStopped)
        assertFalse(PlainFolder(File(root, "gone")).allFiles().isComplete)

        val locked = File(root, "files/deep").apply { setReadable(false) }
        assumeTrue("not as root", !locked.canRead())
        val rest = folder.allFiles()
        locked.setReadable(true)
        assertFalse(rest.isComplete)
        assertEquals(setOf("beside.fb2", "files/one.epub", "removed/old.epub"), paths(rest))
    }

    @Test
    fun whatIsThereAndWhatIsNot() {
        write("files/book.epub")
        assertEquals(FileState.FOUND, folder.find("files/book.epub"))
        for (path in listOf("files/other.epub", "files/gone/book.epub", "files")) assertEquals(path, FileState.NOT_THERE, folder.find(path))
        assertEquals(FileState.NO_ACCESS, PlainFolder(File(root, "gone")).find("files/book.epub"))
        folder.open("files/book.epub").use {
            assertEquals("book.epub", it.name)
            assertEquals(File(root, "files/book.epub"), (it.forEngine() as EngineInput.OnDisk).file)
        }
        assertThrows(IOException::class.java) { folder.open("files/other.epub") }
    }

    @Test
    fun aNewFile() {
        assertEquals("book.epub", folder.create("files/deep/er", "book.epub", source("new"), 3))
        assertEquals("empty.txt", folder.create("", "empty.txt", source("")))
        assertEquals(mapOf("empty.txt" to "", "files/deep/er/book.epub" to "new"), files())
    }

    /** On Android's storage these would be the same file. */
    @Test
    fun noFileIsReplacedAlsoNotInOtherLetters() {
        write("files/Book.EPUB")
        write("files/ЁЖ.fb2.zip")
        assertEquals("book (2).epub", folder.create("files", "book.epub", source("new")))
        assertEquals("BOOK (3).epub", folder.create("files", "BOOK.epub", source("newer")))
        assertEquals("ёж (2).fb2.zip", folder.create("files", "ёж.fb2.zip", source("new")))
        write("other/book.epub", "moved")
        assertEquals("book (4).epub", folder.move("other/book.epub", "files", "book.epub"))
        assertEquals(
            mapOf(
                "files/Book.EPUB" to "old", "files/book (2).epub" to "new", "files/BOOK (3).epub" to "newer", "files/book (4).epub" to "moved",
                "files/ЁЖ.fb2.zip" to "old", "files/ёж (2).fb2.zip" to "new",
            ).toSortedMap().toMap(),
            files(),
        )
    }

    /** A folder has the name too, and a link that leads nowhere can't be seen by asking whether it exists. */
    @Test
    fun namesThatOnlySeemToBeFree() {
        File(root, "files/book.epub").mkdirs()
        assumeTrue(ProcessBuilder("ln", "-s", "/nowhere/at/all", File(root, "files/link.epub").path).start().waitFor() == 0)
        assertEquals("book (2).epub", folder.create("files", "book.epub", source("new")))
        assertEquals("link (2).epub", folder.create("files", "link.epub", source("new")))
    }

    /** It is only seen under its name when it is complete, and nothing of it is left if that never happens. */
    @Test
    fun aCopyThatBreaksOff() {
        write("files/book.epub")
        val seen = ArrayList<String>()
        val breaking = object : InputStream() {
            private var count = 0
            override fun read(): Int {
                seen += File(root, "files").list()!!.filter { !it.startsWith(".") }
                if (count++ < 100_000) return 1
                throw IOException("the disk is full")
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                b[off] = read().toByte()
                return 1.also { count += 10_000 }
            }
        }
        assertThrows(IOException::class.java) { folder.create("files", "other.epub", breaking) }
        assertEquals(setOf("book.epub"), seen.toSet())
        // Something else than what was promised has come
        assertThrows(IOException::class.java) { folder.create("files", "other.epub", source("new"), 4) }
        assertThrows(IOException::class.java) { folder.create("files", "other.epub", source("new"), 2) }
        assertEquals(mapOf("files/book.epub" to "old"), files())
    }

    /** A real one, where Linux has a device for it. */
    @Test
    fun aFullDisk() {
        val full = File("/dev/full")
        assumeTrue(full.exists())
        assertThrows(IOException::class.java) { full.outputStream().use { copyChecked(source("new"), it, 3) } }
    }

    @Test
    fun oldPartsOfACopyGo() {
        val old = write("files/.ruina-123.tmp").apply { setLastModified(System.currentTimeMillis() - 2 * 86_400_000L) }
        val running = write("files/.ruina-456.tmp")
        val other = write("files/.syncthing.book.epub.tmp").apply { setLastModified(1000) }
        folder.create("files", "book.epub", source("new"))
        assertEquals(listOf(false, true, true), listOf(old, running, other).map { it.exists() })
    }

    @Test
    fun aFileIsMoved() {
        write("files/novels/book.epub", "a book")
        val time = File(root, "files/novels/book.epub").apply { setLastModified(1_000_000_000_000) }.lastModified()
        assertEquals("Better.epub", folder.move("files/novels/book.epub", "removed", "Better.epub"))
        assertEquals(mapOf("removed/Better.epub" to "a book"), files())
        assertEquals("it is still the same file", time, File(root, "removed/Better.epub").lastModified())
        assertNull(folder.move("files/novels/book.epub", "removed", "book.epub"))
        assertNull("only files are moved", folder.move("files/novels", "removed", "novels"))
        assertEquals(mapOf("removed/Better.epub" to "a book"), files())
    }

    /** Between two disks a file can't be renamed. */
    @Test
    fun aFileThatHasToBeCopied() {
        val otherDisk = File("/dev/shm/ruina-test-${System.nanoTime()}")
        assumeTrue(otherDisk.mkdirs())
        try {
            assumeTrue(ProcessBuilder("ln", "-s", otherDisk.path, File(root, "removed").path).start().waitFor() == 0)
            assumeTrue(!temporary.newFile("probe").renameTo(File(otherDisk, "probe")))
            File(otherDisk, "book.epub").writeText("deleted before")
            write("files/book.epub", "a book")
            assertEquals("book (2).epub", folder.move("files/book.epub", "removed", "book.epub"))
            assertFalse(File(root, "files/book.epub").exists())
            assertEquals(mapOf("book.epub" to "deleted before", "book (2).epub" to "a book"), otherDisk.listFiles()!!.associate { it.name to it.readText() })

            // The old file can't be deleted, so the copy goes again
            write("files/book.epub", "another book")
            File(root, "files").setWritable(false)
            assumeTrue(!File(root, "files/probe").run { try { createNewFile() } catch (_: IOException) { false } })
            assertNull(folder.move("files/book.epub", "removed", "book.epub"))
            assertEquals(2, otherDisk.list()!!.size)
            assertEquals("another book", File(root, "files/book.epub").readText())
        } finally {
            File(root, "files").setWritable(true)
            otherDisk.deleteRecursively()
        }
    }

    @Test
    fun onlyFilesAreDeleted() {
        write("files/book.epub")
        assertFalse(folder.delete("files"))
        assertTrue(folder.delete("files/book.epub"))
        assertFalse(folder.delete("files/book.epub"))
        assertTrue(File(root, "files").isDirectory)
    }

    @Test
    fun nothingOutsideOfTheFolderIsTouched() {
        val outside = File(temporary.root, "book.epub").apply { writeText("not yours") }
        write("files/book.epub")
        assertEquals(FileState.NO_ACCESS, folder.find("../book.epub"))
        assertNull(folder.list(".."))
        assertNull(folder.localFile("files/../../book.epub"))
        assertFalse(folder.delete("files/../../book.epub"))
        assertNull(folder.move("../book.epub", "files", "x.epub"))
        assertNull(folder.move("files/book.epub", "..", "x.epub"))
        for (name in listOf("../x.epub", "a/x.epub", "", "..", ".")) {
            assertThrows(IOException::class.java) { folder.create("files", name, source("new")) }
            assertNull(folder.move("files/book.epub", "removed", name))
        }
        assertThrows(IOException::class.java) { folder.create("../other", "x.epub", source("new")) }
        assertEquals("not yours", outside.readText())
        assertEquals(mapOf("files/book.epub" to "old"), files())
    }

    /** The place of a drive that isn't there. */
    @Test
    fun theFolderItselfIsNeverMade() {
        root.delete()
        assertThrows(IOException::class.java) { folder.create("files", "book.epub", source("new")) }
        assertFalse(root.exists())
    }

    @Test
    fun allPartsOfABigFile() {
        val bytes = ByteArray(300_000) { (it * 7).toByte() }
        folder.create("files", "book.epub", ByteArrayInputStream(bytes), bytes.size.toLong())
        assertArrayEquals(bytes, File(root, "files/book.epub").readBytes())
    }

    /** One file that is open can be read by several at once. */
    @Test
    fun aStreamOfAnOpenFileKeepsItsOwnPlace() {
        val text = "0123456789".repeat(20_000)
        val file = write("files/book.txt", text)
        FileInputStream(file).use { open ->
            val first = open.channel.stream()
            assertEquals('0'.code, first.read())
            assertEquals(text, open.channel.stream().readBytes().decodeToString())
            assertEquals(text.length - 1, first.available())
            assertEquals(text.drop(1), first.readBytes().decodeToString())
            assertEquals(-1, first.read())
            assertEquals("nobody else has moved", 0L, open.channel.position())
        }
    }
}
