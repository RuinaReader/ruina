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

package org.eu.nl.syu.yareader.extensions

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.security.KeyStore
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import kotlin.concurrent.thread
import kotlin.io.encoding.Base64

/**
 * A server on this computer that pretends to be on the internet: [http] connects to it whatever public address a name
 * has, and does everything else as it does in the app. Names that aren't in [names] are looked up for real if they are
 * numbers, and don't exist otherwise.
 *
 * @param answer gives what is sent back for a request, as it is.
 */
internal class ExtensionTestServer(
    isSecure: Boolean = false,
    private val names: Map<String, List<String>> = mapOf("shop.test" to listOf("93.184.216.34"), "books.test" to listOf("93.184.216.35")),
    private val answer: (request: Request) -> ByteArray?
) : Closeable {
    class Request(val line: String, val headers: Map<String, String>, val body: ByteArray) {
        val path get() = line.split(' ')[1]
    }

    private val keys by lazy {
        val store = KeyStore.getInstance("PKCS12").apply { load(ByteArrayInputStream(Base64.decode(ExtensionToolkitTest.PKCS12)), "secret".toCharArray()) }
        KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, "secret".toCharArray()) }.keyManagers
    }
    private val loopback = InetAddress.getLoopbackAddress()
    private val server: ServerSocket =
        if (isSecure) SSLContext.getInstance("TLS").apply { init(keys, null, null) }.serverSocketFactory.createServerSocket(0, 50, loopback)
        else ServerSocket(0, 50, loopback)
    private val open = CopyOnWriteArrayList<Socket>()

    val requests = CopyOnWriteArrayList<Request>()

    /** Where connections were meant to go. */
    val targets = CopyOnWriteArrayList<InetSocketAddress>()

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (_: IOException) {
                    break
                }
                open += socket
                thread(isDaemon = true) {
                    try {
                        serve(socket)
                    } catch (_: IOException) {
                        // The client has gone
                    }
                }
            }
        }
    }

    private fun serve(socket: Socket) {
        val input = socket.getInputStream().buffered()
        fun line(): String {
            val text = StringBuilder()
            while (true) {
                val byte = input.read()
                if (byte < 0) throw IOException()
                if (byte == '\n'.code) return text.removeSuffix("\r").toString()
                text.append(byte.toChar())
            }
        }
        val first = line()
        val headers = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(": ") to it.substringAfter(": ") }
        val request = Request(first, headers, input.readNBytes(headers["Content-Length"]?.toInt() ?: 0))
        requests += request
        // Without an answer the connection stays open
        val bytes = answer(request) ?: return
        socket.getOutputStream().run {
            write(bytes)
            flush()
        }
        socket.close()
    }

    fun lookUp(host: String): List<InetAddress> = names[host]?.map { InetAddress.getByName(it) }
        ?: if (host.all { it.isDigit() || it in "abcdefABCDEFx.:" }) InetAddress.getAllByName(host).asList() else emptyList()

    fun socket(): Socket = object : Socket() {
        override fun connect(endpoint: SocketAddress, timeout: Int) {
            targets += endpoint as InetSocketAddress
            super.connect(server.localSocketAddress, timeout)
        }
    }

    val http = ExtensionHttp(lookUp = ::lookUp, createSocket = ::socket, handshake = VerifiedHandshake { _, _ -> false })

    override fun close() {
        server.close()
        open.forEach { it.close() }
    }
}
