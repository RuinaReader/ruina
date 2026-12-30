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

/**
 * What changes when one version of an extension replaces another.
 *
 * Ids aren't signed, so anybody can make a file that replaces an extension. What the old one has carries over: files that
 * the user has chosen, which may be a private key, texts that may be a password, and its storage. They were given to code
 * that couldn't send them to where the new one can, so they don't carry over when the new version reaches more of the internet.
 */
object ExtensionUpdate {
    /**
     * Whether [new] can send data anywhere that [old] could not: it has the permission "network" and [old] hadn't, or it
     * has an entry in "hosts" or "downloads" that the same list of [old] doesn't cover. The two lists are compared each on
     * its own, as they are used for different things. The address of a link can carry data too, and to any server.
     */
    fun gainsNetworkReach(old: ExtensionManifest, new: ExtensionManifest): Boolean =
        (ExtensionPermission.NETWORK in new.permissions && ExtensionPermission.NETWORK !in old.permissions) ||
            (ExtensionPermission.LINKS in new.permissions && ExtensionPermission.LINKS !in old.permissions && ExtensionHosts.ANY !in old.hosts) ||
            widens(old.hosts, new.hosts) ||
            widens(old.downloads, new.downloads)

    /** Whether an entry of [new] reaches a server that no entry of [old] does. */
    fun widens(old: Set<String>, new: Set<String>): Boolean = new.any { entry -> old.none { covers(it, entry) } }

    /**
     * Whether every server that [new] allows is also allowed by [old]. "*" covers all, and "*.example.org" covers what is
     * below it. "fromTicket" can be any server, so only itself and "*" cover it.
     */
    fun covers(old: String, new: String): Boolean = when {
        old == ExtensionHosts.ANY || old == new -> true
        new == ExtensionHosts.ANY || new == ExtensionHosts.FROM_TICKET || old == ExtensionHosts.FROM_TICKET -> false
        old.startsWith(ExtensionHosts.BELOW) -> {
            // ".example.org", which "a.example.org" and "*.a.example.org" end with, but "example.org" doesn't
            val suffix = old.drop(1)
            val name = new.removePrefix(ExtensionHosts.BELOW)
            name.endsWith(suffix) && name.length > suffix.length
        }
        else -> false
    }
}
