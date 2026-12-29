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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.eu.nl.syu.yareader.sync.SyncJson
import java.io.IOException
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
    private val onSent: () -> Unit = {},
    private val onSettled: suspend () -> Unit = {}
) {
    private sealed interface Task {
        data object Tell : Task
        class Ask(val names: List<String>) : Task
        class Give(val name: String) : Task
    }

    // What there is to send. Receiving never waits for sending, or two devices could wait for each other forever
    private val tasks = Channel<Task>(Channel.UNLIMITED)

    /** @param changes emits when this device has something new. Ends when the connection does. */
    suspend fun run(changes: Flow<Unit>) = coroutineScope {
        tasks.trySend(Task.Tell)
        val sender = launch { for (task in tasks) send(task) }
        val listener = launch { changes.collect { tasks.trySend(Task.Tell) } }
        try {
            receive()
        } finally {
            listener.cancel()
            sender.cancel()
        }
    }

    private suspend fun send(task: Task) {
        when (task) {
            Task.Tell -> sendList(HAVE, files.list(), SharedFile.serializer())
            is Task.Ask -> pipe.send(byteArrayOf(WANT) + SyncJson.encodeToString(NAMES, task.names).toByteArray())
            is Task.Give -> {
                // It may have changed since it was offered, so it is described again
                val content = files.read(task.name) ?: return
                val file = files.list().firstOrNull { it.name == task.name && it.hash == hashOf(content) } ?: return
                pipe.send(byteArrayOf(FILE) + SyncJson.encodeToString(SharedFile.serializer(), file).toByteArray())
                for (start in content.indices step SealedPipe.MAX_DATA)
                    pipe.send(content.copyOfRange(start, minOf(content.size, start + SealedPipe.MAX_DATA)))
                onSent()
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
        var expected = emptySet<String>()
        while (true) {
            val message = pipe.receive()
            if (message.isEmpty()) throw IOException("an empty message")
            try {
                when (message[0]) {
                    HAVE -> {
                        offered += SyncJson.decodeFromString(ListSerializer(SharedFile.serializer()), message.text(2))
                        if (offered.size > MAX_FILES) throw IOException("too many files")
                        if (message[1].toInt() == 1) {
                            val wanted = offered.filter { it.size in 0..MAX_SIZE && files.isWanted(it) }
                            offered.clear()
                            expected = wanted.mapTo(HashSet()) { it.name }
                            if (wanted.isEmpty()) {
                                report()
                                onSettled()
                            }
                            else wanted.chunked(ITEMS_IN_PART).forEach { part -> tasks.trySend(Task.Ask(part.map { it.name })) }
                        }
                    }
                    WANT -> SyncJson.decodeFromString(NAMES, message.text(1)).forEach { tasks.trySend(Task.Give(it)) }
                    FILE -> {
                        val file = SyncJson.decodeFromString(SharedFile.serializer(), message.text(1))
                        val content = receiveContent(file.size)
                        if (hashOf(content) != file.hash) throw IOException("'${file.name}' has not arrived whole")
                        // Asked again: only what is known to be wanted is ever written
                        if (file.name in expected && files.isWanted(file)) {
                            files.take(file, content)
                            received += file
                        }
                        expected = expected - file.name
                        if (expected.isEmpty() && received.isNotEmpty()) {
                            report()
                            onSettled()
                        }
                    }
                    // A newer version may say more
                    else -> Unit
                }
            } catch (e: IllegalArgumentException) {
                throw IOException("a message that can't be read", e)
            }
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
        private const val ITEMS_IN_PART = 150
        private const val MAX_FILES = 20_000
        private const val MAX_SIZE = 64 * 1024 * 1024
        private val NAMES = ListSerializer(kotlinx.serialization.serializer<String>())

        fun hashOf(content: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }
    }
}
