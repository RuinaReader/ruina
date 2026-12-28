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

import com.southernstorm.noise.protocol.CipherStatePair
import com.southernstorm.noise.protocol.HandshakeState
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable
import java.io.IOException
import java.security.GeneralSecurityException

/** The other side doesn't have the same secret, or something was changed on the way. */
class NotSealedException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Ruina's own encryption, inside of whatever the [Carrier] does. It is the pattern NN of the Noise protocol
 * (noiseprotocol.org) with a secret that both sides have to know: without it nobody gets past the first message. The keys
 * are new for each connection, so what was recorded can't be read later, even if the secret becomes known.
 */
class SealedPipe private constructor(private val pipe: Pipe, private val ciphers: CipherStatePair, private val handshake: ByteArray) : Closeable by pipe {
    private val sending = Mutex()
    private val receiving = Mutex()

    val remoteKey: String get() = pipe.remoteKey
    val isDirect: Boolean? get() = pipe.isDirect

    /**
     * Four digits that are the same on both sides of this connection, and only there. People compare them, to be sure that
     * the device that asks is the one in front of them.
     */
    val digits: String = run {
        val number = handshake.take(4).fold(0L) { sum, byte -> sum * 256 + (byte.toLong() and 0xff) }
        (number % 10_000).toString().padStart(4, '0')
    }

    /** @param data up to [MAX_DATA] bytes. */
    suspend fun send(data: ByteArray) {
        require(data.size <= MAX_DATA)
        sending.withLock {
            val cipher = ciphers.sender
            val message = ByteArray(2 + data.size + cipher.macLength)
            val size = cipher.encryptWithAd(null, data, 0, message, 2, data.size)
            putSize(message, size)
            pipe.write(message)
        }
    }

    /** @throws NotSealedException if it wasn't written by the other side, or not as the next one. */
    suspend fun receive(): ByteArray = receiving.withLock {
        val message = pipe.read(sizeOf(pipe.read(2)))
        val cipher = ciphers.receiver
        if (message.size < cipher.macLength) throw NotSealedException("a message that is too short")
        val data = ByteArray(message.size - cipher.macLength)
        try {
            cipher.decryptWithAd(null, message, 0, data, 0, message.size)
        } catch (e: GeneralSecurityException) {
            throw NotSealedException("a message that isn't from the other side", e)
        }
        data
    }

    companion object {
        /** A message of Noise has up to 65535 bytes, with 16 of them for the seal. */
        const val MAX_DATA = 60_000
        const val SECRET_SIZE = 32
        private const val PROTOCOL = "NoisePSK_NN_25519_ChaChaPoly_SHA256"

        /**
         * @param secret the one that both sides know.
         * @param purpose has to be the same on both sides: what was made for one purpose can't be used for another.
         * @param isCaller whether this side has opened the connection.
         */
        suspend fun open(pipe: Pipe, secret: ByteArray, purpose: String, isCaller: Boolean): SealedPipe {
            require(secret.size == SECRET_SIZE)
            val state = HandshakeState(PROTOCOL, if (isCaller) HandshakeState.INITIATOR else HandshakeState.RESPONDER)
            try {
                state.setPreSharedKey(secret, 0, secret.size)
                val prologue = "ruina/$purpose".toByteArray()
                state.setPrologue(prologue, 0, prologue.size)
                state.start()
                while (true) when (state.action) {
                    HandshakeState.WRITE_MESSAGE -> {
                        val message = ByteArray(2 + 256)
                        val size = state.writeMessage(message, 2, null, 0, 0)
                        putSize(message, size)
                        pipe.write(message.copyOf(2 + size))
                    }
                    HandshakeState.READ_MESSAGE -> {
                        val message = pipe.read(sizeOf(pipe.read(2)))
                        if (message.size > 256) throw NotSealedException("a beginning that is too long")
                        state.readMessage(message, 0, message.size, ByteArray(256), 0)
                    }
                    HandshakeState.SPLIT -> {
                        val hash = state.handshakeHash
                        return SealedPipe(pipe, state.split(), hash.copyOf())
                    }
                    else -> throw NotSealedException("the beginning has failed")
                }
            } catch (e: GeneralSecurityException) {
                throw NotSealedException("the other side doesn't know the secret", e)
            } finally {
                state.destroy()
            }
        }

        private fun putSize(message: ByteArray, size: Int) {
            message[0] = (size shr 8).toByte()
            message[1] = size.toByte()
        }

        private fun sizeOf(bytes: ByteArray) = (bytes[0].toInt() and 0xff shl 8) or (bytes[1].toInt() and 0xff)
    }
}
