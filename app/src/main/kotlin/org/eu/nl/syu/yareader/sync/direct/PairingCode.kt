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
import kotlin.io.encoding.Base64

/**
 * What the QR code says, by which a new device finds the one that shows it and proves that it has seen it. It is a
 * link, so that the camera of a phone without Ruina leads to a page that explains it. The part after the # is never sent
 * to a server.
 */
class PairingCode(val address: Address, val secret: ByteArray) {
    @Serializable
    private data class Content(val k: String, val s: String, val m: String? = null, val n: List<String> = emptyList())

    override fun toString(): String {
        val content = Content(address.key, encode(secret), address.meetingPoint, address.nearby.take(MAX_NEARBY))
        return LINK + encode(SyncJson.encodeToString(Content.serializer(), content).toByteArray())
    }

    companion object {
        const val LINK = "https://ruina.syu.nl.eu.org/pair#1."
        private const val MAX_NEARBY = 4
        private const val MAX_LENGTH = 2000

        /** @return null if it isn't a code of Ruina, or one that this version doesn't understand. */
        fun parse(text: String): PairingCode? = try {
            val content = text.trim().takeIf { it.startsWith(LINK) && it.length <= MAX_LENGTH }?.removePrefix(LINK)?.let {
                SyncJson.decodeFromString(Content.serializer(), decode(it).toString(Charsets.UTF_8))
            }
            content?.let { PairingCode(Address(it.k, it.m, it.n.take(MAX_NEARBY)), decode(it.s)) }?.takeIf { it.secret.size == SealedPipe.SECRET_SIZE }
        } catch (_: IllegalArgumentException) {
            null
        }

        private val BASE64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
        internal fun encode(bytes: ByteArray) = BASE64.encode(bytes)
        internal fun decode(text: String) = BASE64.decode(text)
    }
}
