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

import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Speaks the protocol of speech-dispatcher but makes no sound. What it should do wrong is said by [behaviour] for each text. */
internal class FakeSpeechService(
    socket: Path,
    private val voices: List<String> = listOf("English\ten\tnone", "English+Adam\ten\tAdam", "Russian\tru\tnone"),
    private val behaviour: (String) -> Behaviour = { Behaviour.Normal },
) : AutoCloseable {
    sealed interface Behaviour {
        data object Normal : Behaviour
        data object NoEnd : Behaviour
        data object NoBegin : Behaviour
        data object Dies : Behaviour
        data object Interrupted : Behaviour
        data class Takes(val millis: Long) : Behaviour
    }

    /** Commands and texts of all clients, in their order. */
    val received = CopyOnWriteArrayList<String>()
    val texts = CopyOnWriteArrayList<String>()
    private val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
    private val clients = CopyOnWriteArrayList<SocketChannel>()
    private var messages = 0L

    init {
        Files.createDirectories(socket.parent)
        server.bind(UnixDomainSocketAddress.of(socket))
        thread(isDaemon = true, name = "fake speech service") {
            try {
                while (true) server.accept().let { client ->
                    clients += client
                    thread(isDaemon = true) { runCatching { serve(client) } }
                }
            } catch (_: IOException) {
            }
        }
    }

    private fun serve(client: SocketChannel) {
        val out = Channels.newOutputStream(client)
        val lines = Channels.newInputStream(client).bufferedReader()
        fun say(vararg reply: String) = synchronized(out) { out.write(reply.joinToString("") { "$it\r\n" }.toByteArray()) }
        fun event(code: String, message: Long) = say("${code.take(3)}-$message", "${code.take(3)}-1", code)
        var current: Long? = null
        while (true) {
            val command = lines.readLine() ?: return
            received += command
            when {
                command == "SPEAK" -> {
                    say("230 OK RECEIVING DATA")
                    val text = generateSequence { lines.readLine() }.takeWhile { it != "." }.joinToString("\n") { it.removePrefix(".") }
                    texts += text
                    val message = synchronized(this) { ++messages }
                    say("225-$message", "225 OK MESSAGE QUEUED")
                    val behaviour = behaviour(text)
                    if (behaviour == Behaviour.Dies) return client.close()
                    current = message
                    if (behaviour == Behaviour.NoBegin) continue
                    event("701 BEGIN", message)
                    when (behaviour) {
                        Behaviour.NoEnd -> Unit
                        Behaviour.Interrupted -> event("703 CANCELED", message)
                        else -> thread(isDaemon = true) {
                            Thread.sleep((behaviour as? Behaviour.Takes)?.millis ?: 5)
                            if (current == message) runCatching { event("702 END", message) }
                        }
                    }
                }
                command == "STOP self" -> {
                    say("210 OK STOPPED")
                    current?.let { event("703 CANCELED", it) }
                    current = null
                }
                command.startsWith("LIST SYNTHESIS_VOICES") -> say(*voices.map { "249-$it" }.toTypedArray(), "249 OK VOICE LIST SENT")
                command == "LIST OUTPUT_MODULES" -> say("250 OK MODULE LIST SENT")
                command.startsWith("SET self") -> say("200 OK SET")
                else -> say("500 ERR INVALID COMMAND")
            }
        }
    }

    override fun close() {
        server.close()
        clients.forEach { it.close() }
    }

    /** As a program that takes the arguments of speech-dispatcher: the app's own service in tests. */
    companion object {
        @JvmStatic
        fun main(arguments: Array<String>) {
            val mode = System.getenv("FAKE_MODE").orEmpty()
            when {
                "--version" in arguments -> return println("speech-dispatcher ${System.getenv("FAKE_VERSION") ?: "1.0"}")
                "--spawn" in arguments -> {
                    println("Autospawn requested but disabled in configuration")
                    System.exit(1)
                }
            }
            fun value(name: String) = arguments[arguments.indexOf(name) + 1]
            check("AudioOutputMethod \"pipewire\"" in Files.readString(Path.of(value("--config-dir"), "speechd.conf")))
            val log = Path.of(value("--socket-path")).parent.parent.resolve("own-texts")
            FakeSpeechService(Path.of(value("--socket-path"))) { text ->
                Files.writeString(log, "$text\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND)
                when (mode) {
                    "stalls" -> Behaviour.NoEnd
                    "no sound" -> Behaviour.NoEnd.also { println("[date] speechd: Opening audio failed: Cannot open plugin pipewire") }
                    else -> Behaviour.Normal
                }
            }
            Thread.sleep(60_000)
        }
    }
}
