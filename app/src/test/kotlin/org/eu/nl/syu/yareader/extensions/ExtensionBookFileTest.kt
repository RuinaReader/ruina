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

package org.eu.nl.syu.yareader.extensions

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtensionBookFileTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val output by lazy { File(folder.root, "out/book.epub") }

    private fun assertRefused(reason: String, block: () -> Unit) {
        val message = assertThrows(ExtensionDataException::class.java, block).message.orEmpty()
        assertTrue("\"$message\" doesn't say \"$reason\"", reason in message)
    }

    private fun assertNotFinished(reason: String, book: ExtensionBookFile) {
        val message = assertThrows(ExtensionScriptException::class.java, book::finish).message.orEmpty()
        assertTrue("\"$message\" doesn't say \"$reason\"", reason in message)
        book.close()
        assertNothingLeft()
    }

    private fun assertNothingLeft() = assertEquals(emptyList<File>(), output.parentFile?.listFiles().orEmpty().toList())

    private fun file(data: ByteArray) = File(folder.root, "in").apply { writeBytes(data) }

    private fun open(data: ByteArray = ByteArray(100) { it.toByte() }) = ExtensionBookFile(file(data), output)

    private fun openZip(vararg names: String): ExtensionBookFile {
        val file = File(folder.root, "in")
        ZipOutputStream(file.outputStream()).use { zip ->
            for (name in names) {
                zip.putNextEntry(ZipEntry(name))
                if (!name.endsWith('/')) zip.write("text of $name".toByteArray())
                zip.closeEntry()
            }
        }
        return ExtensionBookFile(file, output)
    }

    @Test
    fun aBookIsReadFromAnywhere() = open().use { book ->
        assertEquals(100, book.size)
        assertArrayEquals(byteArrayOf(10, 11, 12), book.read(10, 3))
        assertArrayEquals(byteArrayOf(98, 99), book.read(98, 10))
        assertArrayEquals(byteArrayOf(0), book.read(0, 1))
        assertEquals(0, book.read(100, 10).size)
        assertEquals(0, book.read(Long.MAX_VALUE, 10).size)
        assertRefused("negative") { book.read(-1, 10) }
        assertRefused("negative") { book.read(0, -1) }
        assertRefused("too much") { book.read(0, ExtensionToolkit.MAX_BYTES + 1L) }
    }

    @Test
    fun theCopyIsOnlyThereWhenItIsComplete() {
        val book = open()
        book.write("one ".toByteArray())
        assertFalse(output.exists())
        book.write("two".toByteArray())
        book.finish()
        assertEquals("one two", output.readText())
        assertEquals(listOf(output), output.parentFile!!.listFiles()!!.toList())
        assertRefused("closed") { book.write(ByteArray(1)) }
        assertRefused("closed") { book.read(0, 1) }
        assertThrows(IOException::class.java) { book.finish() }
        book.close()
        assertTrue(output.exists())
    }

    @Test
    fun anUnfinishedCopyIsDeleted() {
        open().use { it.write(ByteArray(10)) }
        assertNothingLeft()
        assertNotFinished("has not written", open())
        assertNotFinished("has not written", open().apply { write(ByteArray(0)) })
        assertNotFinished("has not closed", openZip("a").apply { createZip(); addToZip("a", ByteArray(1), false, null) })
    }

    @Test
    fun aCopyCanNotFillTheDisk() {
        val book = open()
        val part = ByteArray(4 * 1024 * 1024)
        repeat(2) { book.write(part) }
        assertRefused("much bigger") { book.write(part) }
        // Even if the script goes on as if nothing had happened
        assertRefused("could not be written") { book.write(ByteArray(1)) }
        assertNotFinished("could not be written", book)

        val zip = openZip("a").apply { createZip() }
        repeat(2) { zip.addToZip("$it", ByteArray(4 * 1024 * 1024 - 1000), true, null) }
        assertRefused("much bigger") { zip.addToZip("last", part, true, null) }
        assertNotFinished("could not be written", zip)
    }

    @Test
    fun aZipFileIsReadInItsOrder() = openZip("mimetype", "META-INF/", "z.html", "a/ü b.html").use { book ->
        assertEquals(listOf("mimetype", "META-INF/", "z.html", "a/ü b.html"), book.zipNames().toList())
        assertEquals("text of a/ü b.html", book.readZip("a/ü b.html")!!.decodeToString())
        assertEquals("text of z.html", book.readZip("z.html")!!.decodeToString())
        assertEquals(0, book.readZip("META-INF/")!!.size)
        assertEquals(14L, book.zipEntry("z.html")!!.size)
        assertNull(book.zipEntry("b"))
        assertNull(book.readZip("b"))
    }

    @Test
    fun onlyAZipFileIsOpenedAsOne() = open().use { book -> assertRefused("not a zip file") { book.openZip() } }

    @Test
    fun aDamagedEntryIsNamed() {
        val file = File(folder.root, "in")
        openZip("a.html").close()
        // The compressed data begins after 30 bytes and the name
        file.writeBytes(file.readBytes().also { it.fill(-1, 36, 42) })
        ExtensionBookFile(file, output).use { book -> assertRefused("\"a.html\"") { book.readZip("a.html") } }
    }

    @Test
    fun anEntryCanNotBecomeHuge() {
        val file = File(folder.root, "in")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("zeros"))
            zip.write(ByteArray(ExtensionToolkit.MAX_BYTES + 1))
        }
        assertTrue(file.length() < 100_000)
        ExtensionBookFile(file, output).use { book -> assertRefused("too big") { book.readZip("zeros") } }
        // Also if it says that it is small: the size is 24 bytes after the start of its place in the list
        val data = file.readBytes()
        val list = (data.size - 22 downTo 0).first { data[it] == 'P'.code.toByte() && data[it + 1] == 'K'.code.toByte() && data[it + 2] == 1.toByte() }
        data.fill(1, list + 24, list + 25)
        data.fill(0, list + 25, list + 28)
        file.writeBytes(data)
        ExtensionBookFile(file, output).use { book ->
            assertEquals(1L, book.zipEntry("zeros")!!.size)
            assertRefused("\"zeros\"") { book.readZip("zeros") }
        }
    }

    @Test
    fun aZipFileCanBeWrittenAndReadAgain() {
        val time = 1_600_000_000_000
        val text = "text ".repeat(1000).toByteArray()
        openZip("a").apply {
            createZip()
            addToZip("mimetype", "application/epub+zip".toByteArray(), true, 0)
            addToZip("OEBPS/", ByteArray(0), false, time)
            addToZip("OEBPS/ü.html", text, false, time)
            closeZip()
            finish()
        }
        // As EPUB wants it: the type of the file is at a place where it can be found without reading the zip file
        assertEquals("mimetypeapplication/epub+zip", output.readBytes().copyOfRange(30, 58).decodeToString())
        ZipFile(output).use { zip ->
            assertEquals(listOf("mimetype", "OEBPS/", "OEBPS/ü.html"), zip.entries().toList().map { it.name })
            assertEquals(ZipEntry.STORED, zip.getEntry("mimetype").method)
            val entry = zip.getEntry("OEBPS/ü.html")
            assertEquals(ZipEntry.DEFLATED, entry.method)
            assertEquals(time, entry.time)
            assertArrayEquals(text, zip.getInputStream(entry).readBytes())
        }
        File(folder.root, "in").delete()
        ExtensionBookFile(output, File(folder.root, "again")).use { assertArrayEquals(text, it.readZip("OEBPS/ü.html")) }
    }

    /** Writes a zip file with these entries, all with the same time. */
    private fun zipOf(time: Long, vararg entries: Triple<String, ByteArray, Boolean>) = File(folder.root, "in").also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, data, isStored) in entries) {
                val entry = ZipEntry(name)
                entry.time = time
                if (isStored) {
                    entry.method = ZipEntry.STORED
                    entry.size = data.size.toLong()
                    entry.crc = CRC32().apply { update(data) }.value
                }
                zip.putNextEntry(entry)
                zip.write(data)
                zip.closeEntry()
            }
        }
    }

    @Test
    fun anEntryOfAnySizeCanBeCopied() {
        val time = 1_600_000_000_000
        val big = Random(1).nextBytes(ExtensionToolkit.MAX_BYTES + 12_345)
        val file = zipOf(time, Triple("stored.mp3", big, true), Triple("deflated.ttf", big, false), Triple("a/", ByteArray(0), true), Triple("empty", ByteArray(0), false))
        ExtensionBookFile(file, output).use { book ->
            assertRefused("too big") { book.readZip("stored.mp3") }
            assertEquals(big.size.toLong(), book.zipEntry("deflated.ttf")!!.size)
            book.createZip()
            for (name in book.zipNames()) book.copyInZip(name)
            book.addToZip("added", ByteArray(3), false, null)
            book.closeZip()
            book.finish()
        }
        ZipFile(output).use { zip ->
            assertEquals(listOf("stored.mp3", "deflated.ttf", "a/", "empty", "added"), zip.entries().toList().map { it.name })
            for ((name, method) in listOf("stored.mp3" to ZipEntry.STORED, "deflated.ttf" to ZipEntry.DEFLATED)) {
                val entry = zip.getEntry(name)
                assertEquals(method, entry.method)
                assertEquals(time, entry.time)
                assertEquals(CRC32().apply { update(big) }.value, entry.crc)
                assertTrue(big.contentEquals(zip.getInputStream(entry).readBytes()))
            }
        }
    }

    @Test
    fun mistakesInCopyingAreNamedAndSpoilNothing() {
        val file = zipOf(1_600_000_000_000, Triple("a", "text of a".repeat(9).toByteArray(), false), Triple("b", ByteArray(5), true))
        // The compressed data of the first entry begins after 30 bytes and its name
        file.writeBytes(file.readBytes().also { it.fill(-1, 31, 36) })
        ExtensionBookFile(file, output).use { book ->
            assertRefused("no zip file") { book.copyInZip("b") }
            book.createZip()
            assertRefused("\"a\" in the zip file is damaged") { book.copyInZip("a") }
            assertRefused("\"c\" is not in the book") { book.copyInZip("c") }
            for (name in UNSAFE) assertRefused("can't be a name") { book.copyInZip(name) }
            book.copyInZip("b")
            assertRefused("already") { book.copyInZip("b") }
            assertRefused("already") { book.addToZip("b", ByteArray(0), false, null) }
            book.addToZip("a", ByteArray(1), false, null)
            assertRefused("already") { book.copyInZip("a") }
            book.closeZip()
            assertRefused("has been closed") { book.copyInZip("b") }
            book.finish()
        }
        ZipFile(output).use { assertEquals(listOf("b", "a"), it.entries().toList().map { entry -> entry.name }) }
    }

    @Test
    fun copiesCountForTheLimitOfTheOutput() {
        val file = zipOf(0, Triple("a", ByteArray(5 * 1024 * 1024), true))
        val book = ExtensionBookFile(file, output)
        book.createZip()
        // 5 MB and a quarter of it, and 8 MB
        repeat(2) { book.addToZip("$it", ByteArray(5 * 1024 * 1024 - 1000), true, null) }
        assertRefused("much bigger") { book.copyInZip("a") }
        assertNotFinished("could not be written", book)
    }

    @Test
    fun aHugeEntryIsNotCopied() {
        val file = File(folder.root, "in")
        val part = ByteArray(1024 * 1024)
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.setLevel(1)
            zip.putNextEntry(ZipEntry("zeros"))
            repeat(257) { zip.write(part) }
        }
        ExtensionBookFile(file, output).use { book ->
            book.createZip()
            assertRefused("too big") { book.copyInZip("zeros") }
        }
        assertNothingLeft()
    }

    @Test
    fun closingEndsACopyThatIsRunning() {
        val file = zipOf(0, Triple("a", Random(1).nextBytes(60 * 1024 * 1024), false))
        val book = ExtensionBookFile(file, output)
        book.createZip()
        var message: String? = null
        val copying = thread { message = runCatching { book.copyInZip("a") }.exceptionOrNull()?.message }
        while (copying.state == Thread.State.NEW) Thread.yield()
        Thread.sleep(50)
        book.close()
        copying.join(20_000)
        assertEquals("the book is closed", message)
        assertNothingLeft()
    }

    @Test
    fun noTimeNeedsAnExtraField() {
        val zone = TimeZone.getDefault()
        try {
            for (id in listOf("Pacific/Kiritimati", "Etc/GMT+12")) {
                TimeZone.setDefault(TimeZone.getTimeZone(id))
                for (time in listOf(Long.MIN_VALUE, 0, Long.MAX_VALUE)) {
                    openZip("a").apply {
                        createZip()
                        addToZip("mimetype", "x".toByteArray(), true, time)
                        closeZip()
                        finish()
                    }
                    assertEquals("mimetypex", output.readBytes().copyOfRange(30, 39).decodeToString())
                }
            }
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun mistakesInWritingAZipFileAreNamed() {
        val book = openZip("a")
        assertRefused("no zip file") { book.addToZip("a", ByteArray(0), false, null) }
        book.createZip()
        assertRefused("already") { book.createZip() }
        assertRefused("as a zip file") { book.write(ByteArray(1)) }
        assertRefused("no entries") { book.closeZip() }
        book.addToZip("a", ByteArray(0), false, null)
        assertRefused("already") { book.addToZip("a", ByteArray(0), false, null) }
        assertRefused("is a folder") { book.addToZip("b/", ByteArray(1), false, null) }
        for (name in UNSAFE) assertRefused("can't be a name") { book.addToZip(name, ByteArray(0), false, null) }
        book.closeZip()
        assertRefused("has been closed") { book.addToZip("c", ByteArray(0), false, null) }
        // A mistake that has written nothing doesn't spoil the book
        book.finish()
        ZipFile(output).use { assertEquals(listOf("a"), it.entries().toList().map { entry -> entry.name }) }

        open().use { other ->
            other.write(ByteArray(1))
            assertRefused("already been written") { other.createZip() }
        }
    }

    @Test
    fun namesThatLeaveTheFolderAreRefused() {
        for (name in UNSAFE.filter { it.isNotEmpty() }) openZip("a", name).use { book -> assertRefused("zip file") { book.openZip() } }
        for (name in listOf("a", "a/b.html", "a/", "..a/b..", "a b/ü", "urn:x")) assertTrue(name, ExtensionBookFile.isSafeName(name))
    }

    @Test
    fun aZipFileCanNotHaveEndlessEntries() {
        openZip(*Array(20_001) { "$it" }).use { book -> assertRefused("more than 20000") { book.openZip() } }
        openZip("a").use { book ->
            book.createZip()
            repeat(20_000) { book.addToZip("$it", ByteArray(0), true, null) }
            assertRefused("more than 20000") { book.addToZip("x", ByteArray(0), true, null) }
        }
    }

    private companion object {
        val UNSAFE = listOf("", "/a", "../a", "a/../b", "a/..", "a\\b", "..", "C:/a", "a\nb", "x".repeat(1001))
    }

    private fun ticket(limit: Long = 1000) = ExtensionBookFile(file("ticket".toByteArray()), output, limit)

    @Test
    fun aDownloadGoesIntoTheBook() {
        val book = ticket(20)
        book.write("one ".toByteArray())
        assertEquals(3L, book.writeFrom("two".byteInputStream()))
        book.write(" three".toByteArray())
        book.finish()
        assertEquals("one two three", output.readText())
        output.delete()
        val tooBig = ticket(20)
        assertRefused("bigger than") { tooBig.writeFrom(ByteArray(21).inputStream()) }
        assertNotFinished("could not be written", tooBig)
    }

    @Test
    fun aDownloadThatBreaksOffSpoilsTheBook() {
        fun broken(start: String) = SequenceInputStream(start.byteInputStream(), object : InputStream() {
            override fun read() = throw IOException("lost")
        })
        val book = ticket()
        assertThrows(IOException::class.java) { book.writeFrom(broken("half")) }
        assertRefused("could not be written") { book.write(ByteArray(1)) }
        assertNotFinished("could not be written", book)
        // But not if nothing has arrived
        val other = ticket()
        assertThrows(IOException::class.java) { other.writeFrom(broken("")) }
        other.write("whole".toByteArray())
        other.finish()
        assertEquals("whole", output.readText())
    }

    @Test
    fun nothingElseIsWrittenDuringADownload() {
        val book = ticket()
        val arrived = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        var problem: Throwable? = null
        val download = thread {
            try {
                book.writeFrom(object : InputStream() {
                    override fun read(): Int {
                        arrived.countDown()
                        goOn.await()
                        return 1
                    }

                    override fun read(data: ByteArray, offset: Int, length: Int): Int = read().also { data[offset] = 1 }
                })
            } catch (e: Throwable) {
                problem = e
            }
        }
        arrived.await()
        assertRefused("still being written") { book.write(ByteArray(1)) }
        assertRefused("still being written") { book.writeFrom(ByteArray(1).inputStream()) }
        assertRefused("still being written") { book.addToWrittenZip("a", ByteArray(1), false, null) }
        assertTrue("not waited" in assertThrows(ExtensionScriptException::class.java) { book.finish() }.message!!)
        // This doesn't wait for the download
        book.close()
        assertNothingLeft()
        goOn.countDown()
        download.join()
        assertTrue(problem is ExtensionDataException)
        assertNothingLeft()
    }

    private fun zipBytes(vararg names: String, comment: String? = null): ByteArray {
        openZip(*names).close()
        val source = File(folder.root, "in")
        if (comment == null) return source.readBytes()
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.setComment(comment)
            for (name in names) {
                zip.putNextEntry(ZipEntry(name))
                zip.write("text of $name".toByteArray())
            }
        }
        return bytes.toByteArray()
    }

    @Test
    fun anEntryIsAddedToADownloadedZipFile() {
        for (comment in listOf(null, "a comment")) {
            val downloaded = zipBytes("mimetype", "a/ü.html", "z", comment = comment)
            val book = ticket(100_000)
            book.writeFrom(downloaded.inputStream())
            val time = 1_700_000_000_000L
            book.addToWrittenZip("META-INF/rights.xml", "<rights/>".repeat(100).toByteArray(), false, time)
            book.addToWrittenZip("stored ы", "as it is".toByteArray(), true, time)
            book.finish()
            val bytes = output.readBytes()
            assertTrue("PK\u0003\u0004" in String(bytes, 0, 4, Charsets.ISO_8859_1))
            ZipFile(output).use { zip ->
                assertEquals(listOf("mimetype", "a/ü.html", "z", "META-INF/rights.xml", "stored ы"), zip.entries().toList().map { it.name })
                assertEquals("text of a/ü.html", zip.getInputStream(zip.getEntry("a/ü.html")).readBytes().decodeToString())
                val rights = zip.getEntry("META-INF/rights.xml")
                assertEquals("<rights/>".repeat(100), zip.getInputStream(rights).readBytes().decodeToString())
                assertEquals(ZipEntry.DEFLATED, rights.method)
                assertEquals(time, rights.time)
                assertEquals("as it is", zip.getInputStream(zip.getEntry("stored ы")).readBytes().decodeToString())
                assertEquals(ZipEntry.STORED, zip.getEntry("stored ы").method)
                assertEquals(comment, zip.comment)
            }
            // One after the other too, which doesn't look at the list
            ZipInputStream(output.inputStream()).use { zip ->
                val names = generateSequence { zip.nextEntry }.onEach { zip.readBytes() }.map { it.name }.toList()
                assertEquals(5, names.size)
            }
        }
    }

    @Test
    fun aDownloadedZipFileKeepsWhatItHas() {
        val downloaded = zipBytes("mimetype", "META-INF/rights.xml")
        val book = ticket(100_000)
        assertRefused("nothing has been written") { book.addToWrittenZip("a", ByteArray(1), false, null) }
        book.writeFrom(downloaded.inputStream())
        assertRefused("already in the zip file") { book.addToWrittenZip("META-INF/rights.xml", ByteArray(1), false, null) }
        for (name in listOf("../a", "/a", "a\\b", "")) assertRefused("can't be a name") { book.addToWrittenZip(name, ByteArray(1), false, null) }
        assertRefused("is a folder") { book.addToWrittenZip("a/", ByteArray(0), false, null) }
        book.addToWrittenZip("a", ByteArray(1), false, null)
        assertRefused("already in the zip file") { book.addToWrittenZip("a", ByteArray(1), false, null) }
        book.finish()
        ZipFile(output).use { zip -> assertEquals("text of META-INF/rights.xml", zip.getInputStream(zip.getEntry("META-INF/rights.xml")).readBytes().decodeToString()) }
    }

    @Test
    fun onlyAWholeZipFileTakesAnEntry() {
        val whole = zipBytes("a", "b")
        val wrongStart = whole.copyOf().also { it[whole.size - 6] = 0 }
        val wrongCount = whole.copyOf().also { it[whole.size - 12] = 5; it[whole.size - 14] = 5 }
        for (data in listOf("a page".toByteArray(), ByteArray(0), whole.copyOf(whole.size - 5), whole + 0, byteArrayOf(0) + whole, wrongStart, wrongCount)) {
            val book = ticket(100_000)
            book.writeFrom(data.inputStream())
            assertRefused("not a zip file") { book.addToWrittenZip("c", ByteArray(1), false, null) }
            // It is still what was downloaded
            if (data.isNotEmpty()) {
                book.finish()
                assertArrayEquals(data, output.readBytes())
            }
            book.close()
        }
        val full = ticket(whole.size + 50L)
        full.writeFrom(whole.inputStream())
        assertRefused("bigger than") { full.addToWrittenZip("c", ByteArray(500), true, null) }
        assertThrows(ExtensionScriptException::class.java) { full.finish() }
        full.close()
    }

    @Test
    fun aSuggestedNameIsOnlyAName() {
        val names = mapOf(
            "My book.epub" to "My book.epub",
            "../../etc/passwd" to "etc passwd",
            "a/b\\c:d.epub" to "a b c d.epub",
            ".hidden" to "hidden",
            "a..b.epub" to "a.b.epub",
            " Том 1.\n epub " to "Том 1. epub",
            "evil\u202Ebupe.exe" to "evil bupe.exe",
            "a\u0000b.epub" to "a b.epub"
        )
        for ((name, expected) in names) assertEquals(expected, ExtensionBookFile.fileNameOf(name))
        for (name in listOf("", " ", "..", "/", "../..", "\n")) assertNull(ExtensionBookFile.fileNameOf(name))
        for (letter in listOf("x", "ы", "字", "😀")) {
            val name = ExtensionBookFile.fileNameOf(letter.repeat(400) + ".epub")!!
            assertTrue(name.endsWith("$letter.epub"))
            assertTrue(name.toByteArray().size in 190..200)
        }
    }
}
