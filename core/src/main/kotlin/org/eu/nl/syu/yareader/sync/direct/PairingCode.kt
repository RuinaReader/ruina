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

import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * What the QR code says, by which a new device finds the one that shows it and proves that it has seen it. It is a
 * link, so that the camera of a phone without Ruina leads to a page that explains it. The part after the # is never sent
 * to a server.
 *
 * It is as short as possible: the fewer squares there are, the easier a camera reads them. A QR code needs less room for
 * capital letters and digits than for small letters.
 *
 * @param address with a key of 32 bytes in hexadecimal digits.
 * @param seed 16 random bytes.
 */
class PairingCode(val address: Address, private val seed: ByteArray) {
    /** For [SealedPipe]. */
    val secret: ByteArray get() = MessageDigest.getInstance("SHA-256").digest("ruina/code/1".toByteArray() + seed)

    override fun toString(): String {
        val meetingPoint = address.meetingPoint?.removePrefix(HTTPS).orEmpty().toByteArray()
        require(meetingPoint.size < 128)
        // Those of IPv4 are the ones of a home network, and the short ones
        val nearby = address.nearby.mapNotNull(::pack).sortedBy { it.size }.take(MAX_NEARBY)
        val parts = listOf(address.key.hexToByteArray(), seed, byteArrayOf(meetingPoint.size.toByte()), meetingPoint) + nearby
        return LINK + encode(parts.reduce(ByteArray::plus))
    }

    companion object {
        const val LINK = "https://ruina.syu.nl.eu.org/pair#1."
        const val SEED_SIZE = 16
        private const val HTTPS = "https://"
        private const val KEY_SIZE = 32
        private const val MAX_NEARBY = 2
        private const val MAX_LENGTH = 500
        private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        private val PLACE = Regex("""\[?([0-9.]+|[0-9a-fA-F:.]+)]?:(\d{1,5})""")

        /** @return null if it isn't a code of Ruina, or one that this version doesn't understand. */
        fun parse(text: String): PairingCode? = try {
            text.trim().takeIf { it.startsWith(LINK) && it.length <= MAX_LENGTH }?.removePrefix(LINK)?.let { read(ByteBuffer.wrap(decode(it))) }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: BufferUnderflowException) {
            null
        } catch (_: IOException) {
            null
        }

        private fun read(bytes: ByteBuffer): PairingCode {
            fun take(size: Int) = ByteArray(size).also { bytes.get(it) }
            val key = take(KEY_SIZE).toHexString()
            val seed = take(SEED_SIZE)
            val meetingPoint = take(bytes.get().toInt().also { require(it >= 0) }).toString(Charsets.UTF_8).ifEmpty { null }?.let { HTTPS + it }
            val nearby = ArrayList<String>()
            while (bytes.hasRemaining() && nearby.size < MAX_NEARBY) {
                val host = InetAddress.getByAddress(take(bytes.get().toInt().also { require(it == 4 || it == 16) }))
                val port = bytes.short.toInt() and 0xffff
                nearby += if (host is Inet4Address) "${host.hostAddress}:$port" else "[${host.hostAddress}]:$port"
            }
            return PairingCode(Address(key, meetingPoint, nearby), seed)
        }

        /** Its length, the address in the network and the port. */
        private fun pack(place: String): ByteArray? {
            val (host, port) = PLACE.matchEntire(place)?.destructured ?: return null
            // It is only made of digits, so no server is asked for a name
            val address = runCatching { InetAddress.getByName(host).address }.getOrNull() ?: return null
            val number = port.toInt().takeIf { it in 1..65535 } ?: return null
            return byteArrayOf(address.size.toByte()) + address + byteArrayOf((number shr 8).toByte(), number.toByte())
        }

        /** Base32: five bits in each character. */
        private fun encode(bytes: ByteArray): String = buildString {
            var bits = 0
            var count = 0
            for (byte in bytes) {
                bits = (bits shl 8) or (byte.toInt() and 0xff)
                count += 8
                while (count >= 5) {
                    count -= 5
                    append(LETTERS[bits shr count and 31])
                }
                bits = bits and ((1 shl count) - 1)
            }
            if (count > 0) append(LETTERS[bits shl (5 - count) and 31])
        }

        private fun decode(text: String): ByteArray {
            val bytes = ByteArray(text.length * 5 / 8)
            var bits = 0
            var count = 0
            var at = 0
            for (letter in text) {
                val value = LETTERS.indexOf(letter.uppercaseChar())
                require(value >= 0)
                bits = (bits shl 5) or value
                count += 5
                if (count >= 8) {
                    count -= 8
                    bytes[at++] = (bits shr count).toByte()
                    bits = bits and ((1 shl count) - 1)
                }
            }
            return bytes
        }
    }
}
