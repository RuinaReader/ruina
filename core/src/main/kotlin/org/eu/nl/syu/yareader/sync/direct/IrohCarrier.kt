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

import computer.iroh.Connection
import computer.iroh.Endpoint
import computer.iroh.EndpointAddr
import computer.iroh.EndpointBuilder
import computer.iroh.EndpointId
import computer.iroh.IrohException
import computer.iroh.RecvStream
import computer.iroh.RelayMode
import computer.iroh.SecretKey
import computer.iroh.SendStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.core.SRLog
import java.io.EOFException
import java.io.IOException

/** With iroh: devices find each other by their keys, directly wherever possible. */
internal class IrohCarrier private constructor(private val endpoint: Endpoint) : Carrier {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val incoming = Channel<Pipe>(MAX_WAITING)

    init {
        scope.launch {
            while (true) {
                val call = calling { endpoint.acceptNext() } ?: break
                // The servers of iroh appear here too, when they answer a question about our address. They never get further
                launch {
                    try {
                        val connection = withTimeout(HANDSHAKE_MS) { calling { call.accept().connect() } }
                        val pipe = try {
                            withTimeout(HANDSHAKE_MS) { calling { connection.acceptBi() } }.let { IrohPipe(connection, it.send(), it.recv()) }
                        } catch (e: Exception) {
                            connection.close(0L, ByteArray(0))
                            throw e
                        }
                        if (incoming.trySend(pipe).isFailure) pipe.close()
                    } catch (e: IOException) {
                        log.debug("a call that came to nothing: ${e.message?.take(120)}")
                    } catch (e: CancellationException) {
                        log.debug("a call that took too long")
                    }
                }
            }
            incoming.close()
        }
    }

    override val address: Address
        get() = endpoint.addr().let { Address(it.id().toString(), it.relayUrl(), it.directAddresses()) }

    override suspend fun connect(to: Address): Pipe = withTimeout(CONNECT_MS) {
        calling {
            val id = try {
                EndpointId.fromString(to.key)
            } catch (e: IrohException) {
                throw IOException("not a key", e)
            }
            val connection = endpoint.connect(EndpointAddr(id, to.meetingPoint, to.nearby), ALPN)
            try {
                connection.openBi().let { IrohPipe(connection, it.send(), it.recv()) }
            } catch (e: Exception) {
                connection.close(0L, ByteArray(0))
                throw e
            }
        }
    }

    override suspend fun accept(): Pipe? = incoming.receiveCatching().getOrNull()

    override fun close() {
        incoming.close()
        scope.launch(NonCancellable) {
            runCatching { endpoint.shutdown() }
            scope.cancel()
        }
    }

    private class IrohPipe(private val connection: Connection, private val out: SendStream, private val inp: RecvStream) : Pipe {
        override val remoteKey: String = connection.remoteId().toString()

        override val isDirect: Boolean?
            get() = runCatching { connection.paths().firstOrNull { it.isSelected }?.isIp }.getOrNull()

        override suspend fun read(size: Int): ByteArray {
            if (size == 0) return ByteArray(0)
            val data = calling { inp.readExact(size.toUInt()) }
            if (data.size != size) throw EOFException()
            return data
        }

        override suspend fun write(data: ByteArray) = calling { out.writeAll(data) }

        override fun close() {
            runCatching { connection.close(0L, ByteArray(0)) }
        }
    }

    companion object {
        private val log = SRLog.create("iroh")
        private val ALPN = "ruina/1".toByteArray()
        private const val MAX_WAITING = 8
        private const val HANDSHAKE_MS = 15_000L
        private const val CONNECT_MS = 25_000L

        /** @return the secret by which this device is known from now on. */
        fun newKey(): ByteArray = SecretKey.generate().toBytes()

        /** @return what others know a device by that has this secret key. */
        suspend fun nameOf(key: ByteArray): String = withContext(Dispatchers.IO) { calling { SecretKey.fromBytes(key).public().toString() } }

        /** @param onlyNearby no server is asked for anything. Devices only meet in the same network. */
        suspend fun open(key: ByteArray, onlyNearby: Boolean): Carrier = withContext(Dispatchers.IO) {
            calling {
                val builder = EndpointBuilder()
                if (onlyNearby) {
                    builder.applyMinimal()
                    builder.relayMode(RelayMode.disabled())
                } else {
                    builder.applyN0()
                }
                builder.secretKey(key)
                builder.alpns(listOf(ALPN))
                IrohCarrier(builder.bind())
            }
        }

        private suspend fun <T> calling(block: suspend () -> T): T = try {
            block()
        } catch (e: IrohException) {
            throw IOException(e.toString().take(300), e)
        }
    }
}
