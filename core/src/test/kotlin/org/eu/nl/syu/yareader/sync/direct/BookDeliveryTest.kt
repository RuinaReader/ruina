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

package org.eu.nl.syu.yareader.sync.direct

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.PlainFolder
import org.eu.nl.syu.yareader.sync.BookDelivery
import org.eu.nl.syu.yareader.sync.BookMode
import org.eu.nl.syu.yareader.sync.BookState
import org.eu.nl.syu.yareader.sync.SharedBook
import org.eu.nl.syu.yareader.sync.Stamped
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Random
import java.util.concurrent.atomic.AtomicInteger

class BookDeliveryTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private inner class End(name: String) {
        val folder: File = temporary.newFolder(name)
        val books = File(folder, "files").apply { mkdirs() }
        val status = ReceivedFiles(File(folder, "received")) { name }
        private val storage = BookStorage(File(folder, "own"), { PlainFolder(folder) })
        var mode = BookMode.Always
        var isMetered = false
        var states = emptyMap<String, BookState>()
        val arrived = ArrayList<String>()
        var progress: BookDelivery.Progress? = null
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val sent = AtomicInteger()
        val received = AtomicInteger()
        val delivery = open()

        fun open() = BookDelivery(File(folder, "incoming"), storage, { mode }, { isMetered }, { arrived += it.fingerprint }, { progress = it }).also { look(it) }

        /** As after an exchange. The fingerprint is the name without its ending. */
        fun look(delivery: BookDelivery = this.delivery) {
            val files = books.walk().filter { it.isFile }.associate { it.nameWithoutExtension to it.relativeTo(books).path }
            delivery.shelf = BookDelivery.Shelf(files, states)
        }

        fun add(path: String, size: Int = 1000, seed: Long = 1): ByteArray {
            val data = ByteArray(size).also { Random(seed).nextBytes(it) }
            File(books, path).apply { parentFile!!.mkdirs() }.writeBytes(data)
            look()
            return data
        }

        fun file(path: String) = File(books, path)
        fun wants(vararg offered: SharedBook) = delivery.wanted(offered.toList()).map { it.fingerprint }
    }

    private val phone by lazy { End("phone") }
    private val tablet by lazy { End("tablet") }

    /** Connects both until [isDone]. */
    private fun connected(change: (Line) -> Unit = {}, isDone: suspend () -> Boolean) = runBlocking {
        withTimeout(20_000) {
            val (a, b) = Line.pair()
            change(a)
            val secret = ByteArray(32) { 7 }
            val (one, two) = coroutineScope {
                val one = async { SealedPipe.open(a, secret, "test", isCaller = true) }
                val two = async { SealedPipe.open(b, secret, "test", isCaller = false) }
                one.await() to two.await()
            }
            val talks = listOf(phone to one, tablet to two).map { (end, pipe) ->
                launch {
                    try {
                        PeerTalk(
                            pipe, end.status, onReceived = {}, books = end.delivery,
                            onSent = { isBook -> if (isBook) end.sent.incrementAndGet() }, onBookReceived = { end.received.incrementAndGet() }
                        ).run(MutableSharedFlow(), end.changes)
                    } catch (_: IOException) {
                        a.close()
                    }
                }
            }
            while (!isDone() && talks.all { it.isActive }) delay(5)
            a.close()
            talks.forEach { it.join() }
        }
    }

    @Test
    fun booksGoWhereTheyAreMissing() {
        val dune = phone.add("Novels/Dune.epub", 2_000_000)
        val small = phone.add("Small.fb2", 1, seed = 2)
        val emma = tablet.add("Emma.epub", 70_000, seed = 3)
        connected { phone.arrived.size == 1 && tablet.arrived.size == 2 }
        assertArrayEquals(dune, tablet.file("Novels/Dune.epub").readBytes())
        assertArrayEquals(small, tablet.file("Small.fb2").readBytes())
        assertArrayEquals(emma, phone.file("Emma.epub").readBytes())
        assertNull(tablet.progress)
        assertEquals("each book is announced once, and to the right side", listOf(2, 1, 1, 2), listOf(phone.sent, phone.received, tablet.sent, tablet.received).map { it.get() })
        assertTrue("nothing stays behind", File(tablet.folder, "incoming").listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test
    fun whatIsHereAlreadyIsNotTakenAgain() {
        phone.add("Dune.epub")
        connected { tablet.arrived.isNotEmpty() }
        // The library may not have read it yet, or call it something else
        tablet.delivery.shelf = BookDelivery.Shelf(emptyMap(), emptyMap())
        assertEquals(emptyList<String>(), tablet.wants(SharedBook("Dune", "Dune.epub", isFree = true)))
        assertEquals("nor after a new start", emptyList<BookFilePath>(), tablet.open().apply { shelf = BookDelivery.Shelf(emptyMap(), emptyMap()) }.wanted(listOf(SharedBook("Dune", "Dune.epub", isFree = true))))
        // But if the file is gone, it is missed
        tablet.file("Dune.epub").delete()
        assertEquals(listOf("Dune"), tablet.wants(SharedBook("Dune", "Dune.epub", isFree = true)))
    }

    @Test
    fun aBrokenConnectionCostsOnlyWhatWasOnItsWay() {
        val dune = phone.add("Dune.epub", 5_000_000)
        var sent = 0L
        connected(change = { line -> line.change = { sent += it.size; if (sent > 2_500_000) line.close(); it } }) { false }
        val part = File(tablet.folder, "incoming").listFiles()!!.single { it.name.endsWith(".part") }
        assertTrue(part.length() in 1_500_000 until 5_000_000)
        assertFalse(tablet.file("Dune.epub").exists())
        var bytes = 0L
        connected(change = { line -> line.change = { bytes += it.size; it } }) { tablet.arrived.isNotEmpty() }
        assertArrayEquals(dune, tablet.file("Dune.epub").readBytes())
        assertTrue("$bytes", bytes < 3_700_000)
    }

    @Test
    fun aDamagedPartIsNotKept() {
        val dune = phone.add("Dune.epub", 300_000)
        val described = phone.delivery.describe("Dune")
        File(tablet.folder, "incoming").mkdirs()
        File(tablet.folder, "incoming/${described.hash}.part").writeBytes(ByteArray(200_000))
        connected { !File(tablet.folder, "incoming/${described.hash}.part").exists() }
        assertFalse(tablet.file("Dune.epub").exists())
        connected { tablet.arrived.isNotEmpty() }
        assertArrayEquals(dune, tablet.file("Dune.epub").readBytes())
    }

    @Test
    fun aRemovedBookStaysAwayUntilItIsAskedFor() {
        val offer = SharedBook("Dune", "Dune.epub", isFree = true)
        tablet.states = mapOf("Dune" to BookState(removed = Stamped(true, mapOf("tablet" to 5L), at = 5L)))
        tablet.look()
        assertEquals(emptyList<String>(), tablet.wants(offer))
        // Picked before it was removed, or after that
        fun picked(at: Long) = tablet.apply {
            states = mapOf("Dune" to states.getValue("Dune").copy(chosen = Stamped(true, mapOf("phone" to at), at)))
            look()
        }.wants(offer.copy(isChosen = true))
        assertEquals(emptyList<String>(), picked(at = 4L))
        assertEquals(listOf("Dune"), picked(at = 6L))
        tablet.states = mapOf("Dune" to BookState(removed = Stamped(true, mapOf("tablet" to 5L), at = 5L)))
        tablet.look()
        tablet.delivery.fetch(listOf("Dune"))
        assertEquals(listOf("Dune"), tablet.wants(offer.copy(isFree = false)))
    }

    @Test
    fun onlyWhatTheUserHasPickedGoesByHand() {
        phone.add("Dune.epub")
        phone.add("Emma.epub", seed = 2)
        phone.mode = BookMode.Chosen
        phone.states = mapOf("Emma" to BookState(chosen = Stamped(true, mapOf("phone" to 1L), 1L)))
        phone.look()
        connected { tablet.arrived.isNotEmpty() }
        assertEquals(listOf("Emma"), tablet.arrived)
        // Also if it is only this device that doesn't want everything
        phone.mode = BookMode.Always
        tablet.mode = BookMode.Chosen
        assertEquals(emptyList<String>(), tablet.wants(SharedBook("Dune", "Dune.epub", isFree = true)))
    }

    @Test
    fun mobileDataIsNotUsedUnlessTheUserWantsThat() {
        val offers = arrayOf(SharedBook("a", "a.epub", isFree = true), SharedBook("b", "b.epub", isChosen = true))
        tablet.isMetered = true
        tablet.mode = BookMode.OnWifi
        assertEquals(emptyList<String>(), tablet.wants(*offers))
        tablet.mode = BookMode.Always
        assertEquals(listOf("b", "a"), tablet.wants(*offers))
        phone.add("Dune.epub")
        phone.mode = BookMode.OnWifi
        phone.isMetered = true
        assertEquals(listOf(SharedBook("Dune", "Dune.epub")), phone.delivery.offered())
    }

    @Test
    fun whenTheNetworkChangesItStopsAndGoesOn() {
        phone.add("Dune.epub", 3_000_000)
        tablet.mode = BookMode.OnWifi
        var hasStopped = false
        connected {
            if (!hasStopped && (tablet.progress?.share ?: 0f) > .2f) {
                tablet.isMetered = true
                tablet.changes.emit(Unit)
                withTimeout(5_000) { while (tablet.progress != null) delay(5) }
                hasStopped = true
                tablet.isMetered = false
                tablet.changes.emit(Unit)
            }
            tablet.arrived.isNotEmpty()
        }
        assertTrue(hasStopped)
        assertEquals(3_000_000L, tablet.file("Dune.epub").length())
    }

    @Test
    fun nothingIsEverWrittenOutsideOfTheFolder() {
        for (path in listOf("../Dune.epub", "/Dune.epub", "a/../../Dune.epub", ".yareader/x.epub", "a//b.epub", "", "Dune.exe", "a\\b.epub", "a\u0000.epub"))
            assertNull(path, BookDelivery.cleanPath(path))
        assertEquals("Frank Herbert/Dune (2).fb2.zip", BookDelivery.cleanPath("Frank Herbert/Dune (2).fb2.zip"))
        assertEquals(emptyList<String>(), tablet.wants(SharedBook("Dune", "../Dune.epub", isFree = true)))
    }

    @Test
    fun anotherBookOfTheSameNameIsNotReplaced() {
        val here = tablet.add("Book.epub", 500, seed = 5)
        val there = phone.add("Book.epub", 600, seed = 6)
        phone.delivery.shelf = BookDelivery.Shelf(mapOf("other" to "Book.epub"), emptyMap())
        connected { tablet.arrived.isNotEmpty() }
        assertArrayEquals(here, tablet.file("Book.epub").readBytes())
        assertArrayEquals(there, tablet.file("Book (2).epub").readBytes())
    }

    @Test
    fun manualFetchOverridesStaleTakenPath() {
        phone.add("Dune.epub")
        connected { tablet.arrived.isNotEmpty() }
        // User replaced Dune.epub with another file and removed Dune from library
        tablet.add("Dune.epub", size = 1234, seed = 99)
        tablet.delivery.shelf = BookDelivery.Shelf(emptyMap(), emptyMap())
        tablet.delivery.fetch(listOf("Dune"))
        assertEquals(listOf("Dune"), tablet.wants(SharedBook("Dune", "Dune.epub", isFree = true)))
    }

    @Test
    fun cleanPathRejectsTrailingDotSpaceAndReservedWindowsNames() {
        for (path in listOf("Dune.epub ", "Dune.epub.", "folder./Dune.epub", "folder /Dune.epub", "CON.epub", "PRN.fb2", "NUL.txt", "COM1.epub", "LPT9.epub")) {
            assertNull(path, BookDelivery.cleanPath(path))
        }
        assertEquals("Cafe.epub", BookDelivery.cleanPath("Cafe.epub"))
    }

    @Test
    fun freeNameDetectsUnicodeNormalizationCollision() {
        val nfc = "caf\u00e9.epub"
        val nfd = "cafe\u0301.epub"
        assertEquals("cafe\u0301 (2).epub", org.eu.nl.syu.yareader.library.freeName(nfd, listOf(nfc)))
    }

    @Test
    fun privateBookNameTruncationKeepsSurrogatePairsIntact() {
        val emoji = "\uD83D\uDCDA".repeat(60)
        val result = org.eu.nl.syu.yareader.sync.PrivateBooks.fileName(null, emoji, emptyList(), "abc.epub")
        for (i in result.indices) {
            val c = result[i]
            if (c.isHighSurrogate()) assertTrue("lone high surrogate at $i", i + 1 < result.length && result[i + 1].isLowSurrogate())
            if (c.isLowSurrogate()) assertTrue("lone low surrogate at $i", i > 0 && result[i - 1].isHighSurrogate())
        }
    }
}

private typealias BookFilePath = SharedBook
