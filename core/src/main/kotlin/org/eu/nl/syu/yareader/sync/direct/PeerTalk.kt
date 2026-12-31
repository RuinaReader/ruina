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

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.eu.nl.syu.yareader.sync.BookFile
import org.eu.nl.syu.yareader.sync.SharedBook
import org.eu.nl.syu.yareader.sync.SharedBooks
import org.eu.nl.syu.yareader.sync.SyncJson
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * One file that a device has: a status file or the picture of a series.
 *
 * @property revision how often its owner has written it; 0 in files of older versions.
 */
@Serializable
data class SharedFile(val name: String, val hash: String, val size: Int, val revision: Long = 0L, val updatedAt: Long = 0L)

/** The files that are exchanged. */
interface SharedFiles {
    fun list(): List<SharedFile>

    /** @return whether this device can use it: it is of another device, and newer than what is there. */
    fun isWanted(file: SharedFile): Boolean

    fun read(name: String): ByteArray?

    /** Its contents have been checked against the hash. */
    fun take(file: SharedFile, content: ByteArray)
}

/**
 * What two devices say to each other once they are connected. Both do the same: they say what they have, ask for what they
 * miss and send what they are asked for, for as long as the connection lasts.
 */
class PeerTalk(
    private val pipe: SealedPipe,
    private val files: SharedFiles,
    private val onReceived: suspend (List<SharedFile>) -> Unit,
    private val books: SharedBooks? = null,
    /** A book or a status file has gone to the other device as a whole. */
    private val onSent: (isBook: Boolean) -> Unit = {},
    private val onBookReceived: () -> Unit = {},
    private val onSettled: suspend () -> Unit = {},
    /** Everything that the other device has now, also what it has got from this one. */
    private val onOffered: (List<SharedFile>) -> Unit = {}
) {
    private sealed interface Task {
        data object Tell : Task
        class Ask(val names: List<String>) : Task
        class Give(val name: String) : Task
        data object TellBooks : Task
        class AskBook(val fingerprint: String) : Task
        class DescribeBook(val fingerprint: String) : Task
        class GetBook(val range: BookRange) : Task
        class GiveBook(val range: BookRange) : Task
    }

    @Serializable
    private data class BookRange(val file: BookFile, val from: Long)

    // What there is to send. Receiving never waits for sending, or two devices could wait for each other forever
    private val tasks = Channel<Task>(Channel.UNLIMITED)

    private val coming = Coming()

    /**
     * Ends when the connection does.
     *
     * @param changes emits when this device has something new.
     * @param bookChanges emits when other books than before can be sent, or are wanted.
     */
    suspend fun run(changes: Flow<Unit>, bookChanges: Flow<Unit> = emptyFlow()) = coroutineScope {
        tasks.trySend(Task.Tell)
        if (books != null) tasks.trySend(Task.TellBooks)
        val sender = launch { for (task in tasks) send(task) }
        val listener = launch { changes.collect { tasks.trySend(Task.Tell) } }
        val bookListener = launch {
            bookChanges.collect {
                tasks.trySend(Task.TellBooks)
                coming.consider()
            }
        }
        try {
            receive()
        } finally {
            coming.stop()
            listener.cancel()
            bookListener.cancel()
            sender.cancel()
        }
    }

    private var lastList: Map<String, SharedFile> = emptyMap()

    private suspend fun send(task: Task) {
        when (task) {
            Task.Tell -> {
                val list = files.list()
                lastList = list.associateBy { it.name }
                sendList(HAVE, list, SharedFile.serializer())
            }
            is Task.Ask -> pipe.send(byteArrayOf(WANT) + SyncJson.encodeToString(NAMES, task.names).toByteArray())
            is Task.Give -> {
                // It may have changed since it was offered, so its hash is checked
                val content = files.read(task.name) ?: return
                val hash = hashOf(content)
                var file = lastList[task.name]?.takeIf { it.hash == hash && it.size == content.size }
                if (file == null) {
                    lastList = files.list().associateBy { it.name }
                    file = lastList[task.name]?.takeIf { it.hash == hash } ?: return
                }
                pipe.send(byteArrayOf(FILE) + SyncJson.encodeToString(SharedFile.serializer(), file).toByteArray())
                for (start in content.indices step SealedPipe.MAX_DATA)
                    pipe.send(content.copyOfRange(start, minOf(content.size, start + SealedPipe.MAX_DATA)))
                onSent(false)
            }
            Task.TellBooks -> books?.let { sendList(BOOKS, it.offered(), SharedBook.serializer()) }
            is Task.AskBook -> pipe.send(byteArrayOf(ASK_BOOK) + task.fingerprint.toByteArray())
            is Task.DescribeBook -> books?.let { describe(it, task.fingerprint) }
            is Task.GetBook -> pipe.send(byteArrayOf(GET_BOOK) + SyncJson.encodeToString(BookRange.serializer(), task.range).toByteArray())
            is Task.GiveBook -> books?.let { books ->
                val range = task.range
                val data = books.read(range.file, range.from, RANGE) ?: return describe(books, range.file.fingerprint)
                for (start in data.indices step PART)
                    pipe.send(byteArrayOf(BOOK_PART) + headerOf(range.file, range.from + start) + data.copyOfRange(start, minOf(data.size, start + PART)))
                if (range.from + data.size == range.file.size) onSent(true)
            }
        }
    }

    private suspend fun describe(books: SharedBooks, fingerprint: String) =
        pipe.send(byteArrayOf(BOOK_FILE) + SyncJson.encodeToString(BookFile.serializer(), books.describe(fingerprint)).toByteArray())

    /** Which file a part belongs to, and where. */
    private fun headerOf(file: BookFile, at: Long): ByteArray =
        ByteBuffer.allocate(HEADER).put(file.hash.take(16).padEnd(16).toByteArray(Charsets.US_ASCII)).putLong(at).array()

    /** The book that is on its way to this device. One after the other, each in ranges that this device asks for. */
    private inner class Coming {
        private val lock = Mutex()
        private var offered = emptyList<SharedBook>()

        /** Not again as long as the connection lasts. */
        private val failed = HashSet<String>()
        private var book: SharedBook? = null
        private var file: BookFile? = null
        private var at = 0L
        private var asked = 0L
        private var left = 0
        private var hasStopped = false

        suspend fun offer(offered: List<SharedBook>) {
            lock.withLock { this.offered = offered }
            consider()
        }

        /** Whether something else is wanted than before. */
        suspend fun consider() = lock.withLock {
            val books = books ?: return@withLock
            val wanted = wanted(books)
            left = wanted.size
            if (book != null && wanted.none { it.fingerprint == book?.fingerprint }) drop()
            if (book == null) next(books, wanted)
        }

        private fun wanted(books: SharedBooks) = if (hasStopped) emptyList() else books.wanted(offered).filter { it.fingerprint !in failed }

        private fun next(books: SharedBooks, wanted: List<SharedBook> = wanted(books)) {
            left = wanted.size
            book = wanted.firstOrNull(books::claim) ?: return
            tasks.trySend(Task.AskBook(book!!.fingerprint))
        }

        private fun drop() {
            book?.let { books?.release(it) }
            book = null
            file = null
        }

        private fun fail(books: SharedBooks) {
            failed += book!!.fingerprint
            drop()
            next(books)
        }

        suspend fun describe(described: BookFile) = lock.withLock {
            val books = books ?: return@withLock
            if (described.fingerprint != book?.fingerprint) return@withLock
            // If it became another file in the meantime, it begins again. A device where that goes on and on isn't asked
            if (file != null && (described == file || failed.contains(CHANGED + described.fingerprint))) return@withLock fail(books)
            if (file != null) failed += CHANGED + described.fingerprint
            val from = books.begin(described) ?: return@withLock fail(books)
            file = described
            at = from
            asked = from
            goOn(books, described)
        }

        suspend fun add(message: ByteArray) = lock.withLock {
            val books = books ?: return@withLock
            val file = file ?: return@withLock
            // What was still on its way of another file, or was asked for before
            if (message.size <= 1 + HEADER || !message.copyOfRange(1, 1 + HEADER).contentEquals(headerOf(file, at))) return@withLock
            val data = message.copyOfRange(1 + HEADER, message.size)
            if (at + data.size > file.size) throw IOException("more of a book than was announced")
            books.append(file, at, data)
            at += data.size
            goOn(books, file)
        }

        private suspend fun goOn(books: SharedBooks, file: BookFile) {
            val book = book!!
            if (at < file.size) {
                books.show(book, at.toFloat() / file.size, left)
                while (asked < file.size && asked < at + AHEAD) {
                    tasks.trySend(Task.GetBook(BookRange(file, asked)))
                    asked += RANGE
                }
                return
            }
            if (!books.finish(book, file)) return fail(books)
            onBookReceived()
            // The library doesn't know it yet, but it knows that it was taken
            drop()
            next(books)
        }

        suspend fun stop() = withContext(NonCancellable) {
            lock.withLock {
                hasStopped = true
                drop()
            }
        }
    }

    /** A long list goes in several parts. */
    private suspend fun <T> sendList(type: Byte, items: List<T>, serializer: KSerializer<T>) {
        val parts = items.chunked(ITEMS_IN_PART).ifEmpty { listOf(emptyList()) }
        for ((i, part) in parts.withIndex()) {
            val isLast: Byte = if (i == parts.lastIndex) 1 else 0
            pipe.send(byteArrayOf(type, isLast) + SyncJson.encodeToString(ListSerializer(serializer), part).toByteArray())
        }
    }

    private suspend fun receive() {
        val offered = ArrayList<SharedFile>()
        val received = ArrayList<SharedFile>()
        suspend fun report() {
            if (received.isEmpty()) return
            onReceived(received.toList())
            received.clear()
        }
        try {
            receive(offered, received, ::report)
        } finally {
            // What came before the connection broke isn't offered again
            withContext(NonCancellable) { report() }
        }
    }

    private suspend fun receive(offered: MutableList<SharedFile>, received: MutableList<SharedFile>, report: suspend () -> Unit) {
        val expected = HashMap<String, String>()
        val offeredBooks = ArrayList<SharedBook>()
        while (true) {
            val message = pipe.receive()
            if (message.isEmpty()) throw IOException("an empty message")
            try {
                when (message[0]) {
                    HAVE -> {
                        offered += SyncJson.decodeFromString(ListSerializer(SharedFile.serializer()), message.text(2))
                        if (offered.size > MAX_FILES) throw IOException("too many files")
                        if (message[1].toInt() == 1) {
                            onOffered(offered.toList())
                            val wanted = offered.filter { it.size in 0..maxSizeFor(it.name) && expected[it.name] != it.hash && files.isWanted(it) }
                            offered.clear()
                            for (item in wanted) expected[item.name] = item.hash
                            if (wanted.isEmpty()) {
                                if (expected.isEmpty()) {
                                    report()
                                    onSettled()
                                }
                            }
                            else wanted.chunked(ITEMS_IN_PART).forEach { part -> tasks.trySend(Task.Ask(part.map { it.name })) }
                        }
                    }
                    WANT -> SyncJson.decodeFromString(NAMES, message.text(1)).forEach { tasks.trySend(Task.Give(it)) }
                    FILE -> {
                        val file = SyncJson.decodeFromString(SharedFile.serializer(), message.text(1))
                        if (file.size !in 0..maxSizeFor(file.name)) {
                            throw IOException("a file '${file.name}' of ${file.size} bytes")
                        }
                        if (file.name !in expected || !files.isWanted(file)) {
                            // Normal race (duplicate HAVE or Syncthing arrived first): drain without buffering in memory
                            discardContent(file.size)
                            expected.remove(file.name)
                            if (expected.isEmpty() && received.isNotEmpty()) {
                                report()
                                onSettled()
                            }
                            continue
                        }
                        val content = receiveContent(file.size)
                        if (hashOf(content) != file.hash) throw IOException("'${file.name}' has not arrived whole")
                        files.take(file, content)
                        received += file
                        expected.remove(file.name)
                        if (expected.isEmpty() && received.isNotEmpty()) {
                            report()
                            onSettled()
                        }
                    }
                    BOOKS -> {
                        offeredBooks += SyncJson.decodeFromString(ListSerializer(SharedBook.serializer()), message.text(2))
                        if (offeredBooks.size > MAX_BOOKS) throw IOException("too many books")
                        if (message[1].toInt() == 1) {
                            coming.offer(offeredBooks.toList())
                            offeredBooks.clear()
                        }
                    }
                    ASK_BOOK -> tasks.trySend(Task.DescribeBook(message.text(1)))
                    BOOK_FILE -> coming.describe(SyncJson.decodeFromString(BookFile.serializer(), message.text(1)))
                    GET_BOOK -> tasks.trySend(Task.GiveBook(SyncJson.decodeFromString(BookRange.serializer(), message.text(1))))
                    BOOK_PART -> coming.add(message)
                    // A newer version may say more
                    else -> Unit
                }
            } catch (e: IllegalArgumentException) {
                throw IOException("a message that can't be read", e)
            }
        }
    }

    private suspend fun discardContent(size: Int) {
        var at = 0
        while (at < size) {
            val part = pipe.receive()
            if (part.isEmpty() || part.size > size - at) throw IOException("more than was announced")
            at += part.size
        }
    }

    private suspend fun receiveContent(size: Int): ByteArray {
        if (size !in 0..MAX_SIZE) throw IOException("a file of $size bytes")
        val content = ByteArray(size)
        var at = 0
        while (at < size) {
            val part = pipe.receive()
            if (part.isEmpty() || part.size > size - at) throw IOException("more than was announced")
            part.copyInto(content, at)
            at += part.size
        }
        return content
    }

    private fun ByteArray.text(from: Int) = String(this, from, size - from, Charsets.UTF_8)

    companion object {
        private const val HAVE: Byte = 1
        private const val WANT: Byte = 2
        private const val FILE: Byte = 3
        private const val BOOKS: Byte = 4
        private const val ASK_BOOK: Byte = 5
        private const val BOOK_FILE: Byte = 6
        private const val GET_BOOK: Byte = 7
        private const val BOOK_PART: Byte = 8
        private const val MAX_BOOKS = 100_000
        private const val HEADER = 24
        private const val PART = SealedPipe.MAX_DATA - HEADER - 1

        /** Small enough that a new status file doesn't have to wait long, and enough of it that the line is never idle. */
        private const val RANGE = 8 * PART
        private const val AHEAD = 3L * RANGE
        private const val CHANGED = "changed:"
        private const val ITEMS_IN_PART = 150
        private const val MAX_FILES = 20_000
        private const val MAX_SIZE = 64 * 1024 * 1024
        private const val MAX_PICTURE_SIZE = 1_500_000
        private val NAMES = ListSerializer(kotlinx.serialization.serializer<String>())

        private fun maxSizeFor(name: String) = if (name.endsWith(".jpg")) MAX_PICTURE_SIZE else MAX_SIZE

        private val HEX = "0123456789abcdef".toCharArray()

        fun toHex(bytes: ByteArray): String {
            val out = CharArray(bytes.size * 2)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xff
                out[i * 2] = HEX[v ushr 4]
                out[i * 2 + 1] = HEX[v and 0x0f]
            }
            return String(out)
        }

        fun hashOf(content: ByteArray): String = toHex(MessageDigest.getInstance("SHA-256").digest(content))
    }
}
