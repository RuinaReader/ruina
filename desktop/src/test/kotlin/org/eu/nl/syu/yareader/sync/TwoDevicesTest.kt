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

package org.eu.nl.syu.yareader.sync

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.db.awaitBookReadingHistory
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitLoadSeriesIcons
import org.eu.nl.syu.yareader.db.awaitLoadSeriesPicture
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitSaveSeriesIcon
import org.eu.nl.syu.yareader.desktop.library.DesktopLibrary
import org.eu.nl.syu.yareader.desktop.library.DesktopSync
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.emptyFolder
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.extensions.BookExtensions
import org.eu.nl.syu.yareader.library.BookDecryption
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.DecryptedSources
import org.eu.nl.syu.yareader.library.ImportError
import org.eu.nl.syu.yareader.library.ImportItem
import org.eu.nl.syu.yareader.library.ImportJob
import org.eu.nl.syu.yareader.library.ImportListener
import org.eu.nl.syu.yareader.library.ItemStatus
import org.eu.nl.syu.yareader.library.PlainFolder
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Two devices with a library each, and one folder that they share as if Syncthing carried it at once. */
class TwoDevicesTest {
    private lateinit var home: File
    private lateinit var shared: File
    private lateinit var phone: Device
    private lateinit var computer: Device

    /** Nothing here runs on a thread with a queue. */
    private fun <T> await(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { withTimeout(30_000) { block() } }

    private inner class Device(name: String) {
        private val own = File(home, name).apply { mkdirs() }
        var folder: File? = shared
        val library = DesktopLibrary(ThreadTaskQueue(name), File(own, "base.db"), File(home, "sqlite"))
        val storage = BookStorage(File(own, "files"), library = { folder?.let(::PlainFolder) })
        private val settings = JsonFileStore.open(File(own, "settings.json"))
        private val sources = DecryptedSources(JsonFileStore.open(File(own, "sources.json")))
        val sync = DeviceSync(DesktopSync(library, storage, sources, File(own, "state/memory.json"), settings) { folder })

        val problem get() = sync.state.value.problem

        fun enable() = await {
            sync.setEnabled(true)
            sync.state.first { it.isEnabled }
        }

        fun exchange() = await { sync.runAndWait() }

        fun import(work: suspend ImportJob.() -> Unit) {
            val listener = object : ImportListener {
                override fun isStopRequested() = false
                override fun onFound(count: Int) = Unit
                override fun onStarted(item: String) = Unit
                override fun onEncrypted(item: String, encryption: BookEncryption) = Unit
                override fun onFinished(item: String, status: ItemStatus) = Unit
                override fun onError(error: ImportError) = throw AssertionError("$error")
            }
            val temporary = File(own, "temporary")
            val decryption = BookDecryption(BookExtensions.None, settings, sources, temporary)
            val job = ImportJob(storage, library, BookExtensions.None, decryption, sources, temporary, isPdfSupported = false, listener)
            await { job.work() }
        }

        fun lookForBooks() = import { searchLibraryFolder("the folder", false) { false } }

        fun books(): List<BookInfo> = await { library.awaitBookList(BooksSorting(), BookFilters()) }.toList()

        fun book(title: String): BookInfo {
            val id = books().single { it.title == title }.id
            return await { library.awaitFindBooks(BookInfo().apply { this.id = id }) }.single()
        }

        fun change(title: String, change: BookInfo.() -> Unit) = await { assertTrue(library.awaitSaveBookInfo(book(title).apply(change))) }

        fun read(title: String, percent: Int, at: Long) = change(title) {
            setLastPosition(Bookmark().apply {
                type = Bookmark.TYPE_LAST_POSITION
                startPos = place(percent)
                this.percent = percent
                timeStamp = at
            })
        }

        fun place(title: String) = book(title).lastPosition?.startPos

        /** Everything that other devices are told by this one. */
        fun status(): String = File(shared, "files/.yareader").listFiles()!!.first { it.name.endsWith(".json") && ownName in it.readText() }.readText()
        private val ownName get() = "\"name\":\"${sync.state.value.name}\""

        fun close() {
            await { sync.close() }
            library.close()
        }
    }

    private fun place(percent: Int) = "/FictionBook/body/section/p[${percent / 100}]/text().0"

    private fun write(title: String, file: String = "$title.fb2", folder: File = File(shared, "files")) = File(folder, file).writeText(
        """<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description>
        <title-info><book-title>$title</book-title><lang>en</lang></title-info></description><body><section><p>$title</p></section></body></FictionBook>""")

    @Before
    fun prepare() {
        TestEngine.engine
        home = Files.createTempDirectory("ruina-sync-test").toFile()
        shared = File(home, "shared")
        File(shared, "files").mkdirs()
        write("One")
        write("Two")
        phone = Device("phone")
        computer = Device("computer")
        for (device in listOf(phone, computer)) {
            device.lookForBooks()
            assertEquals(2, device.books().size)
            device.enable()
            await { device.sync.setName(if (device == phone) "Phone" else "Computer") }
            await { device.sync.state.first { it.name == if (device == phone) "Phone" else "Computer" } }
            device.exchange()
        }
        phone.exchange()
        assertEquals(listOf("Computer"), phone.sync.state.value.devices.map { it.name })
        assertEquals(listOf("Phone"), computer.sync.state.value.devices.map { it.name })
    }

    @After
    fun cleanUp() {
        phone.close()
        computer.close()
        File(shared, "files").setReadable(true)
        emptyFolder(home)
        home.delete()
    }

    @Test
    fun readingDataGoesFromOneToTheOther() {
        phone.read("One", 4000, at = 2_000_000)
        phone.change("One") {
            rating = 4
            readingStatus = BookInfo.ReadingStatus.IN_READING
            addBookmark(Bookmark().apply {
                type = Bookmark.TYPE_COMMENT
                startPos = "/a.1"
                endPos = "/a.9"
                posText = "the text"
                setCommentText("a note")
            })
        }
        phone.exchange()
        computer.exchange()

        val book = computer.book("One")
        assertEquals(place(4000), book.lastPosition?.startPos)
        assertEquals(4, book.rating)
        assertEquals(BookInfo.ReadingStatus.IN_READING, book.readingStatus)
        assertEquals("a note", (0 until book.bookmarkCount).map(book::getBookmark).single { it.type == Bookmark.TYPE_COMMENT }.commentText)
        assertNull(computer.place("Two"))

        // It was changed knowing the other one, so it is newer, although this clock is far behind
        computer.read("One", 1000, at = 1_000_000)
        computer.exchange()
        phone.exchange()
        assertEquals(place(1000), phone.place("One"))
        assertEquals(emptyList<Any>(), phone.sync.state.value.questions)
    }

    @Test
    fun whatWasReadApartIsAskedAbout() {
        phone.read("One", 2000, at = 1_000_000)
        computer.read("One", 8000, at = 2_000_000)
        phone.exchange()
        computer.exchange()
        phone.exchange()
        assertEquals("nothing is overwritten", place(2000), phone.place("One"))
        assertEquals("nothing is overwritten", place(8000), computer.place("One"))
        val question = phone.sync.state.value.questions.single()
        assertEquals(setOf(SyncQuestionField.Position), question.fields)

        phone.sync.answer(question.fingerprint, question.versions.single { !it.isHere }.deviceId)
        // The answer is used in the background
        await { while (phone.library.awaitFindBooks(phone.book("One")).single().lastPosition?.startPos != place(8000)) delay(50) }
        phone.exchange()
        computer.exchange()
        assertEquals(place(8000), phone.place("One"))
        assertEquals(place(8000), computer.place("One"))
        assertEquals(emptyList<Any>(), phone.sync.state.value.questions + computer.sync.state.value.questions)
    }

    @Test
    fun aBookInUseIsLeftAlone() {
        val open = computer.book("One")
        val hold = computer.sync.hold(open.fileInfo.address, isReader = true, bookId = open.id)
        phone.read("One", 4000, at = 1_000_000)
        phone.read("Two", 3000, at = 1_000_000)
        phone.exchange()
        computer.exchange()
        assertNull(computer.place("One"))
        assertEquals(place(3000), computer.place("Two"))
        assertEquals("the reader offers it", place(4000), computer.sync.arrival.value?.place?.startPos)

        computer.sync.releaseWhenSaved(hold)
        await { computer.sync.arrival.first { it == null } }
        computer.exchange()
        assertEquals(place(4000), computer.place("One"))
    }

    @Test
    fun aRemovedBookIsRemovedOnTheOther() {
        // A folder without any book would be taken for one that isn't there
        write("Three")
        phone.lookForBooks()
        // It is asked about where it has been read
        computer.read("Two", 3000, at = 1_000_000)
        computer.exchange()
        phone.exchange()
        val books = phone.books().filter { it.title != "Three" }
        await {
            phone.library.awaitRemoveMultipleBookInfo(books)
            phone.sync.onBooksRemoved(books)
        }
        books.forEach { phone.storage.delete(it.fileInfo.address!!) }
        phone.exchange()
        computer.lookForBooks()
        computer.exchange()
        assertEquals(setOf("Two", "Three"), computer.books().map { it.title }.toSet())
        assertEquals(setOf(SyncQuestionField.Removed), computer.sync.state.value.questions.single().fields)
    }

    @Test
    fun aFolderThatCannotBeReadRemovesNothing() {
        phone.read("One", 4000, at = 1_000_000)
        phone.exchange()
        val files = File(shared, "files")
        val away = File(shared, "away")
        assertTrue(files.renameTo(away))
        computer.lookForBooks()
        computer.exchange()
        assertEquals(DeviceSync.Problem.NoFolder, computer.problem)
        assertEquals(2, computer.books().size)

        // As the place of a drive that isn't mounted: there, but empty
        files.mkdirs()
        computer.lookForBooks()
        computer.exchange()
        assertEquals(2, computer.books().size)
        assertFalse(computer.status().contains("\"removed\":{\"value\":true"))

        emptyFolder(files)
        files.delete()
        assertTrue(away.renameTo(files))
        computer.lookForBooks()
        computer.exchange()
        phone.exchange()
        assertNull(computer.problem)
        assertEquals(place(4000), computer.place("One"))
        assertEquals(2, phone.books().size)
        assertTrue(phone.sync.state.value.questions.isEmpty())
    }

    @Test
    fun aDatabaseThatWasLostPublishesNoDeletion() {
        phone.read("One", 4000, at = 1_000_000)
        phone.exchange()
        // As after a restored backup: the books are gone, but nobody has removed them
        await { phone.library.awaitRemoveMultipleBookInfo(phone.books()) }
        phone.exchange()
        computer.exchange()
        assertEquals(2, computer.books().size)
        assertFalse(phone.status().contains("\"removed\":{\"value\":true"))
        phone.lookForBooks()
        phone.exchange()
        assertEquals(place(4000), phone.place("One"))
    }

    @Test
    fun theIconOfASeriesGoesWithItsPicture() {
        val picture = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(60, 90, BufferedImage.TYPE_INT_RGB), "jpg", it) }.toByteArray()
        for (title in listOf("One", "Two")) phone.change(title) { series = "Numbers" }
        await { assertTrue(phone.library.awaitSaveSeriesIcon("Numbers", null, picture, 5_000)) }
        phone.exchange()
        computer.exchange()
        assertEquals("Numbers", computer.book("Two").series)
        val shown = await { phone.library.awaitLoadSeriesPicture("Numbers") }
        assertArrayEquals(shown, await { computer.library.awaitLoadSeriesPicture("Numbers") })

        // The cover of a book instead
        val two = computer.book("Two").id
        await { assertTrue(computer.library.awaitSaveSeriesIcon("Numbers", two, null, 6_000)) }
        computer.exchange()
        phone.exchange()
        val icon = await { phone.library.awaitLoadSeriesIcons() }!!.values.single()
        assertEquals(phone.book("Two").id, icon.bookId)
    }

    @Test
    fun aBookOfTheProgramOnlyMovesToTheSharedFolder() {
        val outside = File(home, "outside").apply { mkdirs() }
        write("Three", folder = outside)
        phone.folder = null
        phone.import { copyBooks(listOf(ImportItem(BookAddress.parse(File(outside, "Three.fb2").path), "Three", "Three.fb2"))) }
        assertTrue(phone.storage.isOwn(phone.book("Three").fileInfo.address!!))
        val hold = phone.sync.hold(phone.book("Three").fileInfo.address)
        phone.folder = shared
        phone.exchange()
        assertTrue("it is in use", phone.storage.isOwn(phone.book("Three").fileInfo.address!!))

        phone.sync.releaseWhenSaved(hold)
        // It is given back in the background, and that asks for an exchange
        await { while (phone.storage.isOwn(phone.library.awaitBookList(BooksSorting(), BookFilters()).single { it.title == "Three" }.fileInfo.address!!)) delay(50) }
        val address = phone.book("Three").fileInfo.address!!
        assertFalse(phone.storage.isOwn(address))
        assertEquals("Three.fb2", address.file.toString().substringAfterLast('/'))
        computer.lookForBooks()
        assertEquals(3, computer.books().size)
        assertEquals("the original isn't touched", 1, outside.list()!!.size)
    }

    @Test
    fun threeDevicesWithTwoDifferentAboutEditsAskUser() {
        val laptop = Device("laptop")
        try {
            laptop.lookForBooks()
            laptop.enable()
            await { laptop.sync.setName("Laptop") }
            await { laptop.sync.state.first { it.name == "Laptop" } }
            laptop.exchange()
            // Write Novel only after all three devices are already set up so no stale background run interferes
            write("Novel")
            for (d in listOf(phone, computer, laptop)) d.lookForBooks()
            phone.change("Novel") { title = "Novel (Phone)" }
            computer.change("Novel") { title = "Novel (Computer)" }
            // laptop keeps original file title "Novel"; exchange in order so all 3 status files exist before round 2
            phone.exchange()
            computer.exchange()
            laptop.exchange()
            phone.exchange()
            computer.exchange()
            laptop.exchange()
            assertTrue("phone must ask About", phone.sync.state.value.questions.any { SyncQuestionField.About in it.fields })
            assertTrue("computer must ask About", computer.sync.state.value.questions.any { SyncQuestionField.About in it.fields })
            assertTrue("laptop must ask About", laptop.sync.state.value.questions.any { SyncQuestionField.About in it.fields })
        } finally {
            laptop.close()
        }
    }

    @Test
    fun removedBookWithOnlyRatingAsksUser() {
        write("Three")
        phone.lookForBooks()
        computer.lookForBooks()
        computer.change("Two") { rating = 5 }
        computer.exchange()
        phone.exchange()
        val two = phone.books().single { it.title == "Two" }
        await {
            phone.library.awaitRemoveMultipleBookInfo(listOf(two))
            phone.sync.onBooksRemoved(listOf(two))
        }
        phone.storage.delete(two.fileInfo.address!!)
        phone.exchange()
        computer.lookForBooks()
        computer.exchange()
        assertTrue("rated book must not be silently deleted", computer.books().any { it.title == "Two" })
        assertEquals(setOf(SyncQuestionField.Removed), computer.sync.state.value.questions.single().fields)
    }

    @Test
    fun removedAndPositionConflictEmitSingleQuestion() {
        write("Three")
        val laptop = Device("laptop")
        try {
            for (d in listOf(phone, computer, laptop)) d.lookForBooks()
            laptop.enable()
            await { laptop.sync.setName("Laptop") }
            await { laptop.sync.state.first { it.name == "Laptop" } }
            computer.read("Two", 2000, at = 1_000_000)
            laptop.read("Two", 8000, at = 1_500_000)
            val two = phone.books().single { it.title == "Two" }
            await {
                phone.library.awaitRemoveMultipleBookInfo(listOf(two))
                phone.sync.onBooksRemoved(listOf(two))
            }
            phone.storage.delete(two.fileInfo.address!!)
            phone.exchange()
            laptop.exchange()
            computer.lookForBooks()
            computer.exchange()
            val qs = computer.sync.state.value.questions
            assertEquals("must not emit duplicate fingerprint keys", qs.map { it.fingerprint }.distinct().size, qs.size)
        } finally {
            laptop.close()
        }
    }

    @Test
    fun sessionDurationGrowthPropagates() {
        val bookId = phone.book("One").id!!
        val start = 1_700_000_000_000L
        await {
            val done = java.util.concurrent.CountDownLatch(1)
            phone.library.withLibrary { it.saveReadingSession(org.eu.nl.syu.yareader.reader.ReadingSession(bookId = bookId, startTime = start, duration = 60_000L)) { done.countDown() } }
            done.await()
        }
        phone.exchange()
        computer.exchange()
        val compId = computer.book("One").id!!
        fun compDuration(): Long = await {
            var d = -1L
            val done = java.util.concurrent.CountDownLatch(1)
            computer.library.withLibrary { it.loadBookReadingHistory(compId) { list -> d = list.firstOrNull { it.startTime == start }?.duration ?: -1L; done.countDown() } }
            done.await()
            d
        }
        assertEquals(60_000L, compDuration())
        // Grow session duration on phone
        await {
            val done = java.util.concurrent.CountDownLatch(1)
            phone.library.withLibrary { it.deleteReadingSessionsByBookAndDay(bookId, start, start + 1) { done.countDown() } }
            done.await()
            val done2 = java.util.concurrent.CountDownLatch(1)
            phone.library.withLibrary { it.saveReadingSession(org.eu.nl.syu.yareader.reader.ReadingSession(bookId = bookId, startTime = start, duration = 180_000L, words = 700, wordsTime = 150_000L)) { done2.countDown() } }
            done2.await()
        }
        phone.exchange()
        computer.exchange()
        assertEquals(180_000L, compDuration())
        val there = await { computer.library.awaitBookReadingHistory(compId) }.single()
        assertEquals("how much was read comes along", 700 to 150_000L, there.words to there.wordsTime)
    }

    @Test
    fun corruptedAndNewerFormatStatusFilesAreHandledSafely() {
        val statusDir = File(shared, "files/.yareader")
        File(statusDir, "deadbeefdeadbeef.json").writeText("{broken json")
        File(statusDir, "cafebabecafebabe.json").writeText("""{"format":99,"device":"cafebabecafebabe","name":"Future","updatedAt":123}""")
        phone.read("One", 3000, at = 1_000_000)
        phone.exchange()
        computer.exchange()
        assertEquals(place(3000), computer.place("One"))
        assertNull(computer.problem)
        val future = computer.sync.state.value.devices.firstOrNull { it.id == "cafebabecafebabe" }
        assertTrue("future device marked too new", future?.isTooNew == true)
    }

    @Test
    fun renamedBookKeepsProgress() {
        phone.read("One", 5000, at = 2_000_000)
        phone.exchange()
        computer.exchange()
        assertEquals(place(5000), computer.place("One"))
        assertTrue(File(shared, "files/One.fb2").renameTo(File(shared, "files/One-Renamed.fb2")))
        computer.lookForBooks()
        computer.exchange()
        assertEquals(place(5000), computer.place("One"))
    }

    @Test
    fun deletionConfirmedOnBReachesC() {
        write("Three")
        val laptop = Device("laptop")
        try {
            for (d in listOf(phone, computer, laptop)) d.lookForBooks()
            laptop.enable()
            await { laptop.sync.setName("Laptop") }
            await { laptop.sync.state.first { it.name == "Laptop" } }
            phone.exchange()
            computer.exchange()
            laptop.exchange()

            // Phone removes "Two" (no reading data on computer), computer confirms removal
            val two = phone.books().single { it.title == "Two" }
            await {
                phone.library.awaitRemoveMultipleBookInfo(listOf(two))
                phone.sync.onBooksRemoved(listOf(two))
            }
            phone.storage.delete(two.fileInfo.address!!)
            phone.exchange()
            computer.lookForBooks()
            computer.exchange()
            assertFalse("computer removed Two", computer.books().any { it.title == "Two" })
            val computerState = SyncJson.decodeFromString<DeviceState>(computer.status())
            assertTrue("computer's status file must report Two as removed", computerState.books.values.any { it.removed.value })
            // Remove phone's file so laptop learns the removal from computer (B -> C)
            File(shared, "files/.yareader").listFiles()!!.first { phone.sync.state.value.name in it.readText() }.delete()
            laptop.lookForBooks()
            laptop.exchange()
            assertFalse("deletion confirmed on B must reach C", laptop.books().any { it.title == "Two" })
        } finally {
            laptop.close()
        }
    }

    @Test
    fun openBookProgressIsSharedWhileOpenEvenWhenRecordsChange() {
        val open = computer.book("One")
        val hold = computer.sync.hold(open.fileInfo.address, isReader = true, bookId = open.id)
        // Change records in the same run by adding a third book to computer's library
        write("Three")
        computer.lookForBooks()
        // Update progress of the held (open) book in DB as the reader does
        computer.read("One", 4000, at = 3_000_000)
        computer.exchange()
        val status = SyncJson.decodeFromString<DeviceState>(computer.status())
        val fp = open.fileInfo.fingerprint!!
        assertEquals("open book's new place must be in B's file while still open", place(4000), status.books[fp]?.position?.value?.startPos)
        // Also verify a subsequent run still sees it consistently
        computer.exchange()
        assertEquals(place(4000), SyncJson.decodeFromString<DeviceState>(computer.status()).books[fp]?.position?.value?.startPos)
        computer.sync.releaseWhenSaved(hold)
    }

    @Test
    fun forcedSyncClearsPeerCacheEvenWithSameTimestampAndSize() {
        phone.read("One", 2000, at = 1_000_000)
        phone.exchange()
        computer.exchange()
        assertEquals(place(2000), computer.place("One"))

        // Rewrite phone's status file with exact same length and mtime (simulating 2-second FAT resolution)
        val phoneFile = File(shared, "files/.yareader").listFiles()!!.first { "\"name\":\"Phone\"" in it.readText() }
        val origMtime = phoneFile.lastModified()
        val oldText = phoneFile.readText()
        val phoneState = SyncJson.decodeFromString<DeviceState>(oldText)
        val fp = phone.book("One").fileInfo.fingerprint!!
        val oldVer = phoneState.books[fp]!!.position.versions.values.single()
        val updated = oldText
            .replace(place(2000), place(7000))
            .replace("\"percent\":2000", "\"percent\":7000")
            .replace(oldVer.toString(), (oldVer + 1).toString())
        assertEquals("same byte length to simulate identical stamp", oldText.toByteArray().size, updated.toByteArray().size)
        phoneFile.writeText(updated)
        phoneFile.setLastModified(origMtime)

        // Forced "Sync now" (runAndWait) must bypass peerCache and read the new content
        computer.exchange()
        assertEquals(place(7000), computer.place("One"))
    }

    @Test
    fun damagedMemoryFileRecoversIdentityFromBackup() {
        val memFile = File(home, "computer/state/memory.json")
        val originalId = computer.sync.state.value.id
        // Trigger a second write so .bak exists
        await { computer.sync.setName("Computer 2") }
        await { computer.sync.state.first { it.name == "Computer 2" } }
        computer.exchange()
        assertTrue(File(memFile.path + ".bak").exists())

        fun published() = Regex("\"revision\"\\s*:\\s*(\\d+)").find(shared.walk().first { it.name == "$originalId.json" }.readText())!!.groupValues[1].toLong()
        val before = published()

        // Corrupt memory.json and open a fresh DeviceSync instance
        memFile.writeText("{broken")
        val freshSettings = JsonFileStore.open(File(home, "computer/settings.json"))
        val freshSources = DecryptedSources(JsonFileStore.open(File(home, "computer/sources.json")))
        val fresh = DeviceSync(DesktopSync(computer.library, computer.storage, freshSources, memFile, freshSettings) { shared })
        try {
            val recoveredId = await { fresh.ownId() }
            assertEquals("must recover original device ID from backup", originalId, recoveredId)
            assertEquals("{broken", File(memFile.path + ".damaged").readText())
            await { fresh.runAndWait() }
            assertTrue("the others would ignore an older file", published() > before)
        } finally {
            await { fresh.close() }
        }
    }
}
