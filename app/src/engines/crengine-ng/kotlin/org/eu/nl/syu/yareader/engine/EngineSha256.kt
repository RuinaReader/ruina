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

package org.eu.nl.syu.yareader.engine

import java.security.MessageDigest

/** With the instructions of the processor, which Java only uses after it has compiled its own in the best way. */
internal class EngineSha256 private constructor(private var state: ByteArray) : MessageDigest("SHA-256") {

    override fun engineUpdate(input: Byte) = engineUpdate(byteArrayOf(input), 0, 1)

    override fun engineUpdate(input: ByteArray, offset: Int, length: Int) = CREngineNGBinding.updateHash(state, input, offset, length)

    override fun engineDigest(): ByteArray = CREngineNGBinding.finishHash(state).also { engineReset() }

    override fun engineReset() {
        state = checkNotNull(CREngineNGBinding.startHash())
    }

    override fun engineGetDigestLength() = 32

    companion object {
        /** @return null if the processor has none */
        fun create(): MessageDigest? = CREngineNGBinding.startHash()?.let(::EngineSha256)
    }
}
