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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.sync.DeviceState
import org.eu.nl.syu.yareader.sync.FileStore
import org.eu.nl.syu.yareader.sync.PictureName
import org.eu.nl.syu.yareader.sync.SeriesLook
import org.eu.nl.syu.yareader.sync.Stamped
import org.eu.nl.syu.yareader.sync.SyncJson
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.Random

/** Two ends in this program instead of two devices. What goes over the line can be watched and changed. */
internal class Line(private val out: Channel<ByteArray>, private val inp: Channel<ByteArray>, override val remoteKey: String, val seen: MutableList<ByteArray>, var change: (ByteArray) -> ByteArray = { it }) : Pipe {
    private var rest = ByteArray(0)
    override val isDirect = true

    override suspend fun read(size: Int): ByteArray {
        while (rest.size < size) rest += inp.receiveCatching().getOrNull() ?: throw EOFException()
        return rest.copyOf(size).also { rest = rest.copyOfRange(size, rest.size) }
    }

    override suspend fun write(data: ByteArray) {
        seen += data.copyOf()
        if (out.trySend(change(data.copyOf())).isClosed) throw IOException("closed")
    }

    override fun close() {
        out.close()
        inp.close()
    }

    companion object {
        fun pair(): Pair<Line, Line> {
            val there = Channel<ByteArray>(Channel.UNLIMITED)
            val back = Channel<ByteArray>(Channel.UNLIMITED)
            return Line(there, back, "key of b", ArrayList()) to Line(back, there, "key of a", ArrayList())
        }
    }
}

class DirectTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val secret = Pairing.random(32)
    private val seed = Pairing.random(PairingCode.SEED_SIZE)
    private val code = PairingCode(Address("ab".repeat(32)), seed)

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(20_000) { withContext(Dispatchers.Default) { block() } } }

    private suspend fun seal(a: Pipe, b: Pipe, ofA: ByteArray = secret, ofB: ByteArray = secret, purposeB: String = "test") = coroutineScope {
        val one = async { SealedPipe.open(a, ofA, "test", isCaller = true) }
        val two = async { SealedPipe.open(b, ofB, purposeB, isCaller = false) }
        one.await() to two.await()
    }

    private suspend fun expectRefusal(block: suspend () -> Unit) {
        try {
            block()
        } catch (_: NotSealedException) {
            return
        }
        fail("it was accepted")
    }

    // ---- our own encryption

    @Test
    fun whatIsSentArrivesAndCantBeSeenOnTheWay() = test {
        val (a, b) = Line.pair()
        val (one, two) = seal(a, b)
        val text = "They told me you had been to her".repeat(50).toByteArray()
        repeat(3) { one.send(text) }
        repeat(3) { assertArrayEquals(text, two.receive()) }
        two.send(ByteArray(0))
        assertEquals(0, one.receive().size)
        val wire = (a.seen + b.seen).fold(ByteArray(0)) { all, part -> all + part }.toString(Charsets.ISO_8859_1)
        assertFalse("told me" in wire)
        assertFalse(secret.toString(Charsets.ISO_8859_1) in wire)
        // The same three times doesn't look the same either
        assertEquals(3, a.seen.takeLast(3).map { it.toList() }.toSet().size)
    }

    @Test
    fun withoutTheSecretNobodyGetsIn() = test {
        val (a, b) = Line.pair()
        // The one that is called notices it with the first message, and has said nothing by then
        val caller = Dispatchers.Default
        coroutineScope {
            val one = launch(caller) { runCatching { SealedPipe.open(a, Pairing.random(32), "test", isCaller = true) } }
            expectRefusal { SealedPipe.open(b, secret, "test", isCaller = false) }
            b.close()
            one.join()
        }
        assertTrue(b.seen.isEmpty())
    }

    @Test
    fun aCodeForOnePurposeIsNoneForAnother() = test {
        val (a, b) = Line.pair()
        coroutineScope {
            val one = launch { runCatching { SealedPipe.open(a, secret, "pair", isCaller = true) } }
            expectRefusal { SealedPipe.open(b, secret, "sync", isCaller = false) }
            b.close()
            one.join()
        }
    }

    @Test
    fun whatWasChangedRepeatedOrLeftOutIsNotAccepted() = test {
        val changes = listOf<(MutableList<ByteArray>) -> Unit>(
            { it[0][5] = (it[0][5] + 1).toByte() },
            { it.add(1, it[0]) },
            { it.removeAt(0) },
            { it.add(it.removeAt(0)) }
        )
        for (change in changes) {
            val (a, b) = Line.pair()
            val (one, two) = seal(a, b)
            a.change = { ByteArray(0) }
            val from = a.seen.size
            repeat(3) { one.send("part $it".toByteArray()) }
            val messages = a.seen.subList(from, from + 3).map { it.copyOf() }.toMutableList().also(change)
            a.change = { it }
            messages.forEach { a.write(it) }
            expectRefusal { repeat(messages.size) { two.receive() } }
        }
    }

    @Test
    fun theDigitsAreTheSameOnBothSidesAndNewEachTime() = test {
        val all = (1..8).map {
            val (a, b) = Line.pair()
            val (one, two) = seal(a, b)
            assertEquals(one.digits, two.digits)
            assertTrue(Regex("[0-9]{4}").matches(one.digits))
            one.digits
        }
        assertTrue(all.toSet().size > 4)
    }

    // ---- the code

    @Test
    fun aCodeSurvivesTheWayThroughTheCamera() {
        val code = PairingCode(Address("ab".repeat(32), "https://meet.example.org./", listOf("[2001:db8::1]:9", "192.168.1.7:47811", "nonsense", "10.0.0.2:65535")), seed)
        val text = code.toString()
        assertTrue("it has to stay readable for a camera: ${text.length}", text.length < 190)
        val read = PairingCode.parse(" $text\n")!!
        assertEquals(code.address.copy(nearby = listOf("192.168.1.7:47811", "10.0.0.2:65535")), read.address)
        assertArrayEquals(code.secret, read.secret)
        assertEquals(listOf("[2001:db8:0:0:0:0:0:1]:9"), PairingCode.parse(PairingCode(Address("ab".repeat(32), null, listOf("[2001:db8::1]:9")), seed).toString())!!.address.nearby)
        assertTrue("servers never get to see what is behind the #", text.substringBefore('#').endsWith("/pair"))
    }

    @Test
    fun otherCodesAreNotTaken() {
        val good = code.toString()
        for (bad in listOf("", "https://example.org", PairingCode.LINK, PairingCode.LINK + "%%%", good.dropLast(9), good.replace("#1.", "#2."), "x".repeat(5000)))
            assertNull(bad.take(60), PairingCode.parse(bad))
    }

    // ---- getting to know each other

    private val a = Introduction("aaaaaaaaaaaaaaaa", "Phone", "key of a", "https://meet.example.org./")
    private val b = Introduction("bbbbbbbbbbbbbbbb", "Tablet", "key of b")

    private suspend fun meet(asking: Introduction = a, decide: suspend (Introduction, String) -> Boolean) = coroutineScope {
        val (one, two) = Line.pair()
        var digits = ""
        val asked = async { Pairing.ask(one, code, asking) { digits = it } }
        val answered = async { Pairing.answer(two, code.secret, b) { device, shown -> decide(device, shown).also { while (digits.isEmpty()) Thread.sleep(1); assertEquals(digits, shown) } } }
        asked.await() to answered.await()
    }

    @Test
    fun bothKnowEachOtherAfterAYes() = test {
        val (atPhone, atTablet) = meet { device, _ -> device.name == "Phone" }
        assertEquals("Tablet", atPhone!!.name)
        assertEquals("Phone", atTablet!!.name)
        assertEquals(atPhone.secret, atTablet.secret)
        assertNotEquals("the code is not the secret of the two", code.secret.toHexString(), atPhone.secret)
        assertEquals(a.meetingPoint, atTablet.meetingPoint)
    }

    @Test
    fun nothingIsKeptAfterANo() = test {
        val (atPhone, atTablet) = meet { _, _ -> false }
        assertNull(atPhone)
        assertNull(atTablet)
    }

    @Test
    fun aDeviceCantPretendToBeAnother() = test {
        val (one, two) = Line.pair()
        coroutineScope {
            val asking = launch { runCatching { Pairing.ask(one, code, a.copy(key = "somebody else")) {} } }
            try {
                Pairing.answer(two, code.secret, b) { _, _ -> true }
                fail("it was accepted")
            } catch (_: IOException) {
            }
            two.close()
            asking.join()
        }
    }

    // ---- the exchange

    private fun state(device: String, revision: Long, name: String = device, picture: String? = null) = SyncJson.encodeToString(
        DeviceState.serializer(),
        DeviceState(device = device, name = name, updatedAt = revision * 10, revision = revision, series = if (picture == null) emptyMap() else mapOf("s" to Stamped(SeriesLook(picture = picture))))
    ).toByteArray()

    private inner class End(val id: String) {
        val files = ReceivedFiles(File(temporary.root, "received-$id"), { id })
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        fun names() = files.list().map { it.name }.toSet()
        fun revision(device: String) = files.list().first { it.name == "$device.json" }.revision
    }

    /** Connects two for as long as [block] takes. */
    private suspend fun connected(one: End, two: End, block: suspend () -> Unit) = coroutineScope {
        val (lineA, lineB) = Line.pair()
        val (a, b) = seal(lineA, lineB)
        val jobs = listOf(a to one, b to two).map { (pipe, end) ->
            launch {
                try {
                    PeerTalk(pipe, end.files, onReceived = { end.changes.emit(Unit) }).run(end.changes)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: IOException) {
                }
            }
        }
        block()
        jobs.forEach { it.cancel() }
    }

    private suspend fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (!condition()) {
            if (System.nanoTime() > end) fail("it never happened: $what")
            kotlinx.coroutines.delay(5)
        }
    }

    private val x = "a".repeat(16)
    private val y = "b".repeat(16)
    private val z = "c".repeat(16)

    @Test
    fun twoDevicesHaveTheSameAfterwardsAndStayUpToDate() = test {
        val one = End(x)
        val two = End(y)
        val picture = ByteArray(200_000).also { Random(1).nextBytes(it) }
        val name = PictureName(x, PeerTalk.hashOf(picture)).toString()
        one.files.store.write(name, picture)
        one.files.store.write("$x.json", state(x, 1, picture = PeerTalk.hashOf(picture)))
        two.files.store.write("$y.json", state(y, 1))
        connected(one, two) {
            until("both have all") { one.names() == setOf("$x.json", "$y.json", name) && two.names() == one.names() }
            assertArrayEquals(picture, two.files.read(name))
            // Something new while they are connected
            one.files.store.write("$x.json", state(x, 2))
            one.changes.emit(Unit)
            until("the news arrive") { two.revision(x) == 2L }
            until("a picture that isn't used any more goes") { name !in two.names() }
        }
    }

    @Test
    fun whatCameBeforeTheConnectionBrokeIsUsed() = test {
        val one = End(x)
        val two = End(y)
        one.files.store.write("$x.json", state(x, 1))
        one.files.store.write("$z.json", state(z, 1))
        val (lineA, lineB) = Line.pair()
        val (a, b) = seal(lineA, lineB)
        var given = 0
        val breaking = object : SharedFiles by one.files {
            override fun read(name: String): ByteArray? = if (given++ == 0) one.files.read(name) else throw IOException("gone")
        }
        val reported = ArrayList<SharedFile>()
        val giving = launch {
            try {
                PeerTalk(a, breaking, onReceived = {}).run(one.changes)
            } catch (_: IOException) {
                a.close()
            }
        }
        try {
            PeerTalk(b, two.files, onReceived = { reported += it }).run(two.changes)
        } catch (_: IOException) {
        }
        giving.join()
        assertEquals("one file has arrived", 1, two.names().size)
        assertEquals("and it is known", two.names(), reported.map { it.name }.toSet())
    }

    @Test
    fun aThirdDeviceIsReachedThroughTheSecond() = test {
        val one = End(x)
        val two = End(y)
        val three = End(z)
        one.files.store.write("$x.json", state(x, 5))
        connected(one, two) { until("the second knows the first") { "$x.json" in two.names() } }
        connected(two, three) { until("the third knows the first") { "$x.json" in three.names() } }
        // The third still has the old one, and must not bring it back
        one.files.store.write("$x.json", state(x, 6))
        connected(one, two) { until("news") { two.revision(x) == 6L } }
        connected(three, two) { until("news go on") { three.revision(x) == 6L } }
        assertEquals(6L, two.revision(x))
    }

    @Test
    fun nobodyElseCanChangeWhatThisDeviceSays() = test {
        val one = End(x)
        val two = End(y)
        one.files.store.write("$x.json", state(x, 3))
        File(temporary.root, "received-$y").mkdirs()
        File(temporary.root, "received-$y/$x.json").writeBytes(state(x, 99, name = "stolen"))
        two.files.store.write("$y.json", state(y, 1))
        connected(one, two) { until("they have met") { "$y.json" in one.names() } }
        assertEquals(3L, one.revision(x))
    }

    @Test
    fun aRemovedDeviceDoesntComeBackFromAnotherOne() = test {
        val one = End(x)
        val two = End(y)
        two.files.store.write("$y.json", state(y, 1))
        File(temporary.root, "received-$y/$z.json").writeBytes(state(z, 4))
        connected(one, two) { until("all are known") { one.names().size == 2 } }
        one.files.forget(z)
        one.files.store.delete("$z.json")
        connected(one, two) { kotlinx.coroutines.delay(150) }
        assertFalse("$z.json" in one.names())
        // It is used again after all
        File(temporary.root, "received-$y/$z.json").writeBytes(state(z, 5))
        connected(one, two) { until("it is back") { "$z.json" in one.names() } }
    }

    @Test
    fun namesThatLeadElsewhereAreNeverWritten() {
        val files = End(x).files
        val hash = "0".repeat(64)
        for (name in listOf("../evil.json", "/tmp/$y.json", "$y.json/..", "$y.json.tmp", "forgotten.list", "", "$y.JSON", "$x.json"))
            assertFalse(name, files.isWanted(SharedFile(name, hash, 1, 9, 9)))
        assertTrue(files.isWanted(SharedFile("$y.json", hash, 1, 9, 9)))
        assertNull(files.read("../secret"))
        try {
            files.take(SharedFile("$y.json", hash, 1, 9, 9), state(z, 9))
            fail("a file under the name of another device")
        } catch (_: IOException) {
        }
    }

    // ---- next to Syncthing

    @Test
    fun theNewestVersionCountsWhereverItCameFrom() {
        val folder = temporary.newFolder("books")
        val shared = FileStore(folder)
        val end = End(x)
        val store = end.files.Store(shared).also { end.files.store = it }
        store.write("$x.json", state(x, 1))
        assertTrue("Syncthing still gets our own file", File(folder, "${SyncFolder.STATUS}/$x.json").exists())

        end.files.take(SharedFile("$y.json", PeerTalk.hashOf(state(y, 7)), 1, 7, 70), state(y, 7))
        assertFalse("what came directly is not put into the shared folder", File(folder, "${SyncFolder.STATUS}/$y.json").exists())
        assertEquals(7L, end.revision(y))

        File(folder, "${SyncFolder.STATUS}/$y.json").writeBytes(state(y, 6))
        assertEquals("an older one from Syncthing changes nothing", 7L, end.revision(y))
        // Otherwise it would have the size and the time of the one before
        File(folder, "${SyncFolder.STATUS}/$y.json").run { writeBytes(state(y, 8)); setLastModified(1_000_000L) }
        assertEquals("a newer one does", 8L, end.revision(y))
        // One that was written by an older version of the app has no revision, only a time
        File(folder, "${SyncFolder.STATUS}/$y.json").writeBytes(state(y, 0).toString(Charsets.UTF_8).replace("\"name\"", "\"updatedAt\":75,\"name\"").toByteArray())
        assertEquals(0L, end.revision(y))
        assertNotNull(store.list().single { it.name == "$y.json" }.read())
    }

    @Test
    fun encryptingIsFastEnoughForBooks() = test {
        val (a, b) = Line.pair()
        val (one, two) = seal(a, b)
        val part = ByteArray(SealedPipe.MAX_DATA)
        val start = System.nanoTime()
        repeat(200) { one.send(part); two.receive() }
        val rate = 200L * part.size / ((System.nanoTime() - start) / 1000)
        println("sealed and opened $rate MB/s")
        assertTrue("$rate MB/s", rate >= 5)
    }

    @Test
    fun spoofedHeaderVersionIsRejectedByReceivedFiles() {
        val end = End(x)
        val newer = state(y, 10)
        end.files.take(SharedFile("$y.json", PeerTalk.hashOf(newer), newer.size, 10, 100), newer)
        val older = state(y, 2)
        try {
            end.files.take(SharedFile("$y.json", PeerTalk.hashOf(older), older.size, 999, 9999), older)
            fail("spoofed header accepted")
        } catch (_: IOException) {
        }
        assertEquals(10L, end.revision(y))
    }

    @Test
    fun forgottenDeviceCanBeUnforgottenOnRePair() {
        val end = End(x)
        val data = state(y, 5)
        val file = SharedFile("$y.json", PeerTalk.hashOf(data), data.size, 5, 50)
        end.files.take(file, data)
        end.files.forget(y)
        end.files.store.delete("$y.json")
        assertFalse(end.files.isWanted(file))
        end.files.unforget(y)
        assertTrue(end.files.isWanted(file))
    }

    @Test
    fun unsolicitedFileIsRejectedWithoutAllocatingPayload() = test {
        val one = End(x)
        val (lineA, lineB) = Line.pair()
        val (a, b) = seal(lineA, lineB)
        val talking = launch {
            try {
                PeerTalk(b, one.files, onReceived = {}).run(one.changes)
                fail("expected IOException for oversized FILE")
            } catch (_: IOException) {
            }
        }
        val oversized = SharedFile("$y.json", "0".repeat(64), 70 * 1024 * 1024, 9, 90)
        a.send(byteArrayOf(3) + SyncJson.encodeToString(SharedFile.serializer(), oversized).toByteArray())
        talking.join()
        assertTrue(one.names().isEmpty())
    }

    @Test
    fun unexpectedFileWithinLimitIsDiscardedAndConnectionContinues() = test {
        val one = End(x)
        val (lineA, lineB) = Line.pair()
        val (a, b) = seal(lineA, lineB)
        val talking = launch {
            try {
                PeerTalk(b, one.files, onReceived = {}).run(one.changes)
            } catch (_: IOException) {
            }
        }
        // Send an unsolicited FILE within size limit (e.g. race duplicate)
        val extra = state(y, 1)
        val extraFile = SharedFile("$y.json", PeerTalk.hashOf(extra), extra.size, 1, 10)
        a.send(byteArrayOf(3) + SyncJson.encodeToString(SharedFile.serializer(), extraFile).toByteArray())
        a.send(extra)
        // Connection must stay alive and accept a legitimately offered & wanted file
        val wanted = state(z, 2)
        val wantedFile = SharedFile("$z.json", PeerTalk.hashOf(wanted), wanted.size, 2, 20)
        a.send(byteArrayOf(1, 1) + SyncJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(SharedFile.serializer()), listOf(wantedFile)).toByteArray())
        a.receive() // WANT [z]
        a.send(byteArrayOf(3) + SyncJson.encodeToString(SharedFile.serializer(), wantedFile).toByteArray())
        a.send(wanted)
        until("wanted file received after discarding unsolicited one") { "$z.json" in one.names() }
        assertFalse("$y.json" in one.names())
        a.close()
        talking.join()
    }

    @Test
    fun duplicateHaveWithSameHashDoesNotAskTwice() = test {
        val one = End(x)
        val (lineA, lineB) = Line.pair()
        val (a, b) = seal(lineA, lineB)
        val talking = launch {
            try {
                PeerTalk(b, one.files, onReceived = {}).run(one.changes)
            } catch (_: IOException) {
            }
        }
        val dataZ = state(z, 2)
        val fZ = SharedFile("$z.json", PeerTalk.hashOf(dataZ), dataZ.size, 2, 20)
        val haveMsg = byteArrayOf(1, 1) + SyncJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(SharedFile.serializer()), listOf(fZ)).toByteArray()
        suspend fun nextWant(): ByteArray {
            while (true) {
                val msg = a.receive()
                if (msg[0] == 2.toByte()) return msg
            }
        }
        a.send(haveMsg)
        // First HAVE triggers WANT [z]
        assertEquals("""["$z.json"]""", String(nextWant().drop(1).toByteArray()))
        // Second identical HAVE while fZ is already in flight must NOT emit a second WANT
        a.send(haveMsg)
        val dataW = state("d".repeat(16), 3)
        val fW = SharedFile("${"d".repeat(16)}.json", PeerTalk.hashOf(dataW), dataW.size, 3, 30)
        a.send(byteArrayOf(1, 1) + SyncJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(SharedFile.serializer()), listOf(fZ, fW)).toByteArray())
        val secondWant = nextWant()
        assertEquals("""["${"d".repeat(16)}.json"]""", String(secondWant, 1, secondWant.size - 1))
        a.close()
        talking.join()
    }

    @Test
    fun olderOrForgottenFileRaceIsSkippedWithoutThrowing() {
        val end = End(x)
        val newer = state(y, 10)
        end.files.take(SharedFile("$y.json", PeerTalk.hashOf(newer), newer.size, 10, 100), newer)
        val older = state(y, 2)
        // Must skip silently instead of throwing and killing the connection
        end.files.take(SharedFile("$y.json", PeerTalk.hashOf(older), older.size, 2, 20), older)
        assertEquals(10L, end.revision(y))

        end.files.forget(y)
        end.files.store.delete("$y.json")
        val same = state(y, 10)
        end.files.take(SharedFile("$y.json", PeerTalk.hashOf(same), same.size, 10, 100), same)
        assertFalse("$y.json" in end.names())
    }

    @Test
    fun tieBreakExpiresSoReconnectingDeviceReplacesDeadPipe() {
        // Opposite direction within TIE_BREAK_MS: tie-break keeps existing on the losing side
        assertFalse(DirectSync.shouldReplaceConnection(existingIsCaller = false, existingOpenedAtMs = 1_000L, newIsCaller = true, carrierKey = "bbb", peerKey = "aaa", nowMs = 2_000L))
        assertTrue(DirectSync.shouldReplaceConnection(existingIsCaller = false, existingOpenedAtMs = 1_000L, newIsCaller = true, carrierKey = "aaa", peerKey = "bbb", nowMs = 2_000L))
        // After TIE_BREAK_MS (dead pipe after network change): new connection always wins
        assertTrue(DirectSync.shouldReplaceConnection(existingIsCaller = false, existingOpenedAtMs = 1_000L, newIsCaller = true, carrierKey = "bbb", peerKey = "aaa", nowMs = 1_000L + DirectSync.TIE_BREAK_MS))
        // Same direction: new connection always replaces old one immediately
        assertTrue(DirectSync.shouldReplaceConnection(existingIsCaller = true, existingOpenedAtMs = 1_000L, newIsCaller = true, carrierKey = "bbb", peerKey = "aaa", nowMs = 1_100L))
    }

    @Test
    fun pairingRejectsInvalidMeetingPointAndSameId() = test {
        for (bad in listOf(a.copy(meetingPoint = "http://127.0.0.1:8080/"), a.copy(meetingPoint = "https://" + "a".repeat(300)), a.copy(id = b.id))) {
            val (one, two) = Line.pair()
            coroutineScope {
                val asking = launch { runCatching { Pairing.ask(one, code, bad) {} } }
                try {
                    Pairing.answer(two, code.secret, b) { _, _ -> true }
                    fail("should have rejected $bad")
                } catch (_: IOException) {
                }
                two.close()
                asking.join()
            }
        }
    }

    @Test
    fun fourDevicesConvergeTransitively() = test {
        val w = "d".repeat(16)
        val one = End(x)
        val two = End(y)
        val three = End(z)
        val four = End(w)
        one.files.store.write("$x.json", state(x, 7))
        connected(one, two) { until("2 has 1") { "$x.json" in two.names() } }
        connected(two, three) { until("3 has 1") { "$x.json" in three.names() } }
        connected(three, four) { until("4 has 1") { "$x.json" in four.names() } }
        assertEquals(7L, four.revision(x))
    }

    @Test
    fun secondHaveDoesNotDropInFlightFiles() = test {
        val one = End(x)
        val two = End(y)
        val dataZ = state(z, 2)
        val dataW = state("d".repeat(16), 3)
        val w = "d".repeat(16)
        val (lineA, lineB) = Line.pair()
        val (a, b) = seal(lineA, lineB)
        val talking = launch {
            try {
                PeerTalk(b, two.files, onReceived = {}).run(two.changes)
            } catch (_: IOException) {
            }
        }
        val fZ = SharedFile("$z.json", PeerTalk.hashOf(dataZ), dataZ.size, 2, 20)
        val fW = SharedFile("$w.json", PeerTalk.hashOf(dataW), dataW.size, 3, 30)
        // First HAVE announces z; wait for WANT, send second HAVE announcing w BEFORE sending FILE z
        a.send(byteArrayOf(1, 1) + SyncJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(SharedFile.serializer()), listOf(fZ)).toByteArray())
        a.receive() // WANT [z]
        a.send(byteArrayOf(1, 1) + SyncJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(SharedFile.serializer()), listOf(fW)).toByteArray())
        a.receive() // WANT [w]
        a.send(byteArrayOf(3) + SyncJson.encodeToString(SharedFile.serializer(), fZ).toByteArray())
        a.send(dataZ)
        a.send(byteArrayOf(3) + SyncJson.encodeToString(SharedFile.serializer(), fW).toByteArray())
        a.send(dataW)
        until("both files accepted") { "$z.json" in two.names() && "$w.json" in two.names() }
        a.close()
        talking.join()
    }
}
