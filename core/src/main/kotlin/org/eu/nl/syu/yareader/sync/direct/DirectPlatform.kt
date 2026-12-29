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
import java.io.File
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.sync.BookMode

/** What the direct connection needs from the system around the app. */
interface DirectPlatform {
    /** For what is remembered. It must not get into a backup: two devices with the same key would be taken for one. */
    val folder: File

    val storage: BookStorage

    /** What the user has chosen about the files of books. */
    val bookMode: BookMode

    /** Whether the user may have to pay for what is sent now. */
    val isMetered: Boolean

    /** Looks for the user's other devices in the same network, until it is closed. See [Nearby]. */
    fun lookNearby(key: String, port: Int, onFound: (key: String, address: String) -> Unit): Closeable

    /** @param onChange the device has another network now, or this one has another price. */
    fun watchNetwork(onChange: () -> Unit): Closeable
}

/** How devices call themselves in their own network, on all systems. */
object Nearby {
    const val SERVICE = "_ruina._udp"
    private const val PREFIX = "ruina-"
    const val KEY_LENGTH = 16

    fun nameOf(key: String) = PREFIX + key.take(KEY_LENGTH)

    /** @return the beginning of the key of a device, or null if it is none of ours. */
    fun keyIn(name: String): String? = if (name.startsWith(PREFIX)) name.removePrefix(PREFIX).take(KEY_LENGTH) else null
}
