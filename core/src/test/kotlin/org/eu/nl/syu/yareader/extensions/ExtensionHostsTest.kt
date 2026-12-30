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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionHostsTest {

    private fun allows(entry: String, host: String, ticket: String? = null) = ExtensionHosts.allows(setOf(entry), host) { ticket?.toByteArray() }

    @Test
    fun anEntryIsForOneHostOrForAllBelow() {
        assertTrue(allows("adobe.com", "adobe.com"))
        assertTrue(allows("adobe.com", "adobe.com."))
        for (host in listOf("www.adobe.com", "evil-adobe.com", "adobe.com.attacker.net", "com", "")) assertFalse(host, allows("adobe.com", host))
        for (host in listOf("a.adobe.com", "a.b.adobe.com", "a.adobe.com.")) assertTrue(host, allows("*.adobe.com", host))
        for (host in listOf("adobe.com", "adobe.com.", ".adobe.com", "evil-adobe.com", "a.adobe.com.attacker.net", "com")) assertFalse(host, allows("*.adobe.com", host))
        for (host in listOf("a.org", "1.1.1.1", "[2606:4700::1111]")) assertTrue(host, allows("*", host))
        assertFalse(ExtensionHosts.allows(emptySet(), "a.org") { null })
    }

    @Test
    fun aTicketNamesAHostAsAWhole() {
        val named = listOf(
            "http://adobe.com/x", "<url>HTTPS://ADOBE.com</url>", "x=http://adobe.com:80", "\"http://adobe.com\"", "http://adobe.com\n",
            // A longer name before it doesn't hide it
            "http://www.adobe.com http://adobe.com"
        )
        for (ticket in named) assertTrue(ticket, allows("fromTicket", "adobe.com", ticket))
        val others = listOf(
            "", "adobe", "adobe.co", "evil-adobe.com.attacker.net", "adobe.com.attacker.net", "www.adobe.com", "evil-adobe.com", "my_adobe.com", "adobe.community",
            "adobe.com-x", "xadobe.com", "adobe.com2", "éadobe.com", "adobe.comé", "adobe com", "a d o b e . c o m"
        ).flatMap { listOf(it, "http://$it") } + listOf("adobe.com", "by adobe.com", "://adobe.com.", "http://a.org/adobe.com", "http://a.org/?http//adobe.com")
        for (ticket in others) assertFalse(ticket, allows("fromTicket", "adobe.com", ticket))
        assertFalse(allows("fromTicket", "adobe.com", null))
        // In two bytes for each letter it isn't there in ASCII
        assertFalse(ExtensionHosts.isNamedIn("adobe.com".toByteArray(Charsets.UTF_16LE), "adobe.com"))
        assertTrue(allows("fromTicket", "93.184.216.34", "http://93.184.216.34/"))
        assertTrue(allows("fromTicket", "[2606:4700::1111]", "http://[2606:4700::1111]/"))
        assertFalse(allows("fromTicket", "1.0", "<?xml version=\"1.0\"?>"))
        // Any word or number could be a host otherwise
        assertFalse(allows("fromTicket", "1572395042", "<id>1572395042</id>"))
        assertFalse(allows("fromTicket", "ai", "<a>ai</a>"))
    }

    @Test
    fun aBigTicketIsSearchedQuickly() {
        val start = System.nanoTime()
        assertFalse(allows("fromTicket", "aaaaaaaaaaaaaaaa.com", "a".repeat(1024 * 1024)))
        assertTrue((System.nanoTime() - start) / 1_000_000 < 5_000)
        assertEquals("*.adobe.com", ExtensionHosts.entryOf("*.ADOBE.com"))
    }
}
