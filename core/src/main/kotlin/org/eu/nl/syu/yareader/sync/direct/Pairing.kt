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

import kotlinx.serialization.Serializable
import org.eu.nl.syu.yareader.sync.SyncJson
import java.io.IOException
import java.security.SecureRandom

/**
 * A device that this one is connected with.
 *
 * @property id the same as in its status file.
 * @property key what the carrier knows it by.
 * @property secret only these two devices have it; in hexadecimal digits.
 */
@Serializable
data class Peer(
    val id: String,
    val name: String,
    val key: String,
    val secret: String,
    val meetingPoint: String? = null,
    val nearby: List<String> = emptyList(),
    val since: Long = 0L,
    val lastMet: Long = 0L
) {
    val address: Address get() = Address(key, meetingPoint, nearby)
}

/** What a device says about itself. */
@Serializable
data class Introduction(val id: String, val name: String, val key: String, val meetingPoint: String? = null)

/** How two devices get to know each other, after one has seen the [PairingCode] of the other. */
object Pairing {
    @Serializable
    private data class Welcome(val isAccepted: Boolean, val device: Introduction? = null, val secret: String? = null)

    private const val PURPOSE = "pair/1"
    private const val MAX_NAME = 40
    private const val MAX_MEETING_POINT = 256
    private val ID = Regex("[0-9a-f]{8,64}")
    private val SECRET = Regex("[0-9a-f]{64}")

    fun random(size: Int) = ByteArray(size).also { SecureRandom().nextBytes(it) }

    /**
     * On the device that has scanned the code.
     *
     * @param onDigits shows what has to be the same on the other device.
     * @return null if the other side said no.
     */
    suspend fun ask(pipe: Pipe, code: PairingCode, me: Introduction, onDigits: (String) -> Unit): Peer? {
        val sealed = SealedPipe.open(pipe, code.secret, PURPOSE, isCaller = true)
        sealed.send(SyncJson.encodeToString(Introduction.serializer(), me).toByteArray())
        onDigits(sealed.digits)
        val welcome = read(sealed, Welcome.serializer())
        val device = welcome.device
        if (!welcome.isAccepted || device == null || welcome.secret == null) return null
        return peer(device, sealed.remoteKey, welcome.secret, me.id)
    }

    /**
     * On the device that shows the code. The secret of the code must not be used a second time, whatever comes out here.
     *
     * @param decide asks the user whether this is the right device.
     */
    suspend fun answer(pipe: Pipe, secret: ByteArray, me: Introduction, decide: suspend (Introduction, String) -> Boolean): Peer? {
        val sealed = SealedPipe.open(pipe, secret, PURPOSE, isCaller = false)
        val device = read(sealed, Introduction.serializer())
        val own = random(SealedPipe.SECRET_SIZE).toHexString()
        val peer = peer(device, sealed.remoteKey, own, me.id)
        val isAccepted = decide(device.copy(name = peer.name), sealed.digits)
        val welcome = if (isAccepted) Welcome(true, me, own) else Welcome(false)
        sealed.send(SyncJson.encodeToString(Welcome.serializer(), welcome).toByteArray())
        return peer.takeIf { isAccepted }
    }

    private fun peer(device: Introduction, remoteKey: String, secret: String, ownId: String): Peer {
        if (!SECRET.matches(secret)) throw IOException("a device without a proper secret")
        if (device.key != remoteKey) throw IOException("a device with the key of another one")
        if (!ID.matches(device.id)) throw IOException("a device without a proper id")
        if (device.id == ownId) throw IOException("a device with the same id as this one")
        val meetingPoint = device.meetingPoint?.takeIf { it.isNotEmpty() }
        if (meetingPoint != null && (meetingPoint.length > MAX_MEETING_POINT || !meetingPoint.startsWith("https://") || meetingPoint.any { it.isISOControl() || it.isWhitespace() }))
            throw IOException("a device with an invalid meeting point")
        val name = device.name.filterNot { it.isISOControl() }.trim().take(MAX_NAME).ifEmpty { "?" }
        return Peer(device.id, name, device.key, secret, meetingPoint, since = System.currentTimeMillis())
    }

    private suspend fun <T> read(pipe: SealedPipe, serializer: kotlinx.serialization.KSerializer<T>): T = try {
        SyncJson.decodeFromString(serializer, pipe.receive().toString(Charsets.UTF_8))
    } catch (e: IllegalArgumentException) {
        throw IOException("a message that can't be read", e)
    }
}
