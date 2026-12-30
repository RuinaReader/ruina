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

import java.util.Locale

/** The entries of "hosts" and "downloads" in a manifest: the servers that an extension may contact, and for what. */
object ExtensionHosts {
    /** Any server on the internet. */
    const val ANY = "*"

    /** The servers that are named in the ticket that is being made into a book. */
    const val FROM_TICKET = "fromTicket"

    /** What an entry starts with that is for all names below another one, but not for that itself. */
    const val BELOW = "*."

    private const val SCHEME_END = "://"

    private const val LABEL = "[a-z0-9_](?:[a-z0-9_-]{0,61}[a-z0-9_])?"

    /** With a dot, as all names on the internet have one. */
    private val NAME = Regex("(?:$LABEL\\.)+$LABEL")

    /** @return the entry as it is compared, or null if it can't be one. */
    internal fun entryOf(text: String): String? {
        if (text == ANY || text == FROM_TICKET) return text
        val entry = text.lowercase(Locale.ROOT)
        val name = entry.removePrefix(BELOW)
        if (name.length > 253 || !NAME.matches(name)) return null
        // The end of an address in numbers is no domain
        if (entry != name && name.substringAfterLast('.').all { it.isDigit() }) return null
        return entry
    }

    /**
     * @param host as in [ExtensionUrl].
     * @param ticket gives the content of the ticket, or null if there is none now.
     */
    internal fun allows(entries: Set<String>, host: String, ticket: () -> ByteArray?): Boolean {
        // Names can end in a dot, which changes nothing
        val name = host.removeSuffix(".")
        return entries.any { entry ->
            when {
                entry == ANY -> true
                entry == FROM_TICKET -> ticket()?.let { isNamedIn(it, host) } ?: false
                entry.startsWith(BELOW) -> name.endsWith(entry.drop(1)) && name.length > entry.length - 1
                else -> name == entry
            }
        }
    }

    /** Whether there is an address with [host] somewhere in [data], in ASCII. Its bare name is not enough: "1.0" is in every XML file. */
    internal fun isNamedIn(data: ByteArray, host: String): Boolean {
        // A single word or number says nothing, as it can be there for any reason
        if ('.' !in host && ':' !in host) return false
        for (start in 0..data.size - host.length) {
            if (host.indices.all { lowerCase(data[start + it]) == host[it].code } &&
                isAfterScheme(data, start) &&
                (start + host.length == data.size || !isInName(data[start + host.length]))
            ) return true
        }
        return false
    }

    private fun isAfterScheme(data: ByteArray, start: Int): Boolean =
        start >= SCHEME_END.length && SCHEME_END.indices.all { data[start - SCHEME_END.length + it] == SCHEME_END[it].code.toByte() }

    private fun lowerCase(byte: Byte): Int = if (byte in 'A'.code..'Z'.code) byte + 32 else byte.toInt()

    /** Negative ones are parts of letters that aren't in ASCII. */
    private fun isInName(byte: Byte): Boolean = byte < 0 || byte.toInt().toChar().let { it.isLetterOrDigit() || it in "-_." }
}
