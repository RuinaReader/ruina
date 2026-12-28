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

package org.eu.nl.syu.yareader.desktop.sound

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.nio.file.Path

/** What speech-dispatcher tells about a message on its own account. */
internal data class SsipEvent(val type: Type, val message: Long, val nanos: Long = System.nanoTime()) {
    enum class Type {
        BEGIN, END, CANCELED, OTHER,

        /** Not from the protocol: the app's own service has written that it can't open the sound output. */
        NO_SOUND,
    }
}

/**
 * The text protocol of speech-dispatcher (SSIP) over its socket. A lost connection shows as an [IOException] in [send], and
 * by [events] being closed.
 */
internal class SsipConnection private constructor(private val channel: SocketChannel) : AutoCloseable {
    val events = Channel<SsipEvent>(Channel.UNLIMITED)
    private val replies = Channel<List<String>>(Channel.UNLIMITED)
    private val turn = Mutex()

    @Volatile
    var isOpen = true
        private set

    init {
        Thread(::read, "speech events").apply {
            isDaemon = true
            start()
        }
    }

    private fun read() {
        try {
            val lines = Channels.newInputStream(channel).bufferedReader()
            var block = ArrayList<String>()
            while (true) {
                val line = lines.readLine() ?: break
                block += line
                // "250-more", and "250 the last line"
                if (line.length < 4 || line[3] != ' ') continue
                if (line[0] == '7') events.trySend(eventOf(block)) else replies.trySend(block)
                block = ArrayList()
            }
        } catch (_: IOException) {
        } finally {
            close()
        }
    }

    private fun eventOf(block: List<String>): SsipEvent {
        val type = when (block[0].take(3)) {
            "701" -> SsipEvent.Type.BEGIN
            "702" -> SsipEvent.Type.END
            "703" -> SsipEvent.Type.CANCELED
            else -> SsipEvent.Type.OTHER
        }
        return SsipEvent(type, block[0].drop(4).toLongOrNull() ?: -1)
    }

    /**
     * The whole reply, whose last line begins with its code. Isn't interrupted by cancelling, or the reply would be taken for
     * the one to the next command.
     */
    suspend fun send(command: String): List<String> = turn.withLock { withContext(NonCancellable) { exchange(command) } }

    /** Sends a command that the app can do without if this version of the service doesn't know it. */
    suspend fun set(what: String): Boolean = send("SET self $what").last().startsWith("2")

    /** The lines of a list, or null if the service can't give it. */
    suspend fun list(what: String): List<String>? {
        val reply = send("LIST $what")
        return if (reply.last().startsWith("2")) reply.dropLast(1).map { it.drop(4) } else null
    }

    /** Hands over a text and returns the number of the message. */
    suspend fun speak(text: String): Long = turn.withLock {
        withContext(NonCancellable) {
            exchange("SPEAK").requireOk("SPEAK")
            // A line with only a dot ends the text, so every dot at the beginning of a line is doubled
            val lines = text.replace("\r\n", "\n").replace('\r', '\n').replace('\u0000', ' ').split('\n')
            val reply = exchange(lines.joinToString("\r\n") { if (it.startsWith('.')) ".$it" else it } + "\r\n.")
            reply.requireOk("text")
            reply[0].drop(4).toLongOrNull() ?: throw IOException("no message number in $reply")
        }
    }

    private suspend fun exchange(command: String): List<String> {
        val reply = withTimeoutOrNull(REPLY_MILLIS) {
            withContext(Dispatchers.IO) {
                val bytes = ByteBuffer.wrap("$command\r\n".toByteArray())
                while (bytes.hasRemaining()) channel.write(bytes)
            }
            replies.receiveCatching().getOrNull() ?: throw IOException("the speech service has closed the connection")
        }
        if (reply == null) {
            // From here on nobody knows which reply belongs to which command
            close()
            throw IOException("the speech service doesn't answer")
        }
        return reply
    }

    private fun List<String>.requireOk(what: String) {
        if (!last().startsWith("2")) throw IOException("$what: ${last()}")
    }

    override fun close() {
        isOpen = false
        runCatching { channel.close() }
        replies.close()
        events.close()
    }

    companion object {
        private const val REPLY_MILLIS = 10_000L

        suspend fun open(socket: Path): SsipConnection = withContext(Dispatchers.IO) {
            val channel = SocketChannel.open(StandardProtocolFamily.UNIX)
            try {
                channel.connect(UnixDomainSocketAddress.of(socket))
            } catch (e: Exception) {
                channel.close()
                throw if (e is IOException) e else IOException("can't use $socket", e)
            }
            SsipConnection(channel)
        }
    }
}
