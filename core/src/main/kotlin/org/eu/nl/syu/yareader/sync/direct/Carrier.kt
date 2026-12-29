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

import java.io.Closeable

/**
 * Brings two devices together and carries bytes between them. It is not trusted: everything it gets has been
 * encrypted by [SealedPipe] before, so it can be replaced by another one at any time.
 */
interface Carrier : Closeable {
    /** Where this device can be reached at the moment. */
    val address: Address

    /** @throws java.io.IOException if the device can't be reached. */
    suspend fun connect(to: Address): Pipe

    /** Waits for another device. @return null when the carrier has been closed. */
    suspend fun accept(): Pipe?
}

/**
 * @property key what the carrier knows the device by.
 * @property meetingPoint the server that can introduce the two, if there is one.
 * @property nearby addresses in the same network.
 */
data class Address(val key: String, val meetingPoint: String? = null, val nearby: List<String> = emptyList())

/** One connection. Reading and writing may happen at the same time, but each only once at a time. */
interface Pipe : Closeable {
    /** The key of the other device, which the carrier has checked. */
    val remoteKey: String

    /** Whether nobody in between passes the data on; null if that isn't known. */
    val isDirect: Boolean?

    /** @throws java.io.IOException if the connection ends before that many bytes have arrived. */
    suspend fun read(size: Int): ByteArray

    suspend fun write(data: ByteArray)
}
