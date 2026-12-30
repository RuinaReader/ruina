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

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionUpdateTest {

    /** A manifest that reads aloud and, with [hosts], may use the network, and with [downloads] may redeem tickets. */
    private fun manifest(hosts: List<String>? = null, downloads: List<String>? = null, hasLinks: Boolean = false): ExtensionManifest {
        val parts = mutableListOf(""""api": 3""", """"id": "org.example.key"""", """"name": "Key"""", """"version": "1"""", """"main": "main.js"""")
        val permissions = mutableListOf("\"books\"")
        val hooks = mutableListOf("\"decrypt\"")
        if (hasLinks) permissions += "\"links\""
        if (hosts != null) {
            permissions += "\"network\""
            parts += """"hosts": [${hosts.joinToString { "\"$it\"" }}]"""
        }
        if (downloads != null) {
            hooks += "\"fulfill\""
            parts += """"downloads": [${downloads.joinToString { "\"$it\"" }}]"""
            parts += """"fulfills": ["acsm"]"""
        }
        parts += """"permissions": [${permissions.joinToString()}]"""
        parts += """"hooks": [${hooks.joinToString()}]"""
        parts += """"decrypts": ["adobeAdept"]"""
        parts += """"settings": [{"type": "file", "key": "key", "title": "Key"}]"""
        return ExtensionManifest.parse(parts.joinToString(", ", "{", "}"))
    }

    @Test
    fun aLinkCanCarryDataToAnyServer() {
        assertTrue(gains(manifest(), manifest(hasLinks = true)))
        assertTrue(gains(manifest(listOf("a.org")), manifest(listOf("a.org"), hasLinks = true)))
        assertFalse(gains(manifest(hasLinks = true), manifest(hasLinks = true)))
        assertFalse(gains(manifest(hasLinks = true), manifest()))
        assertFalse(gains(manifest(listOf("*")), manifest(listOf("*"), hasLinks = true)))
    }

    private fun gains(old: ExtensionManifest, new: ExtensionManifest) = ExtensionUpdate.gainsNetworkReach(old, new)

    @Test
    fun theSameReachKeepsTheFiles() {
        assertFalse(gains(manifest(), manifest()))
        assertFalse(gains(manifest(listOf("a.org")), manifest(listOf("a.org"))))
        assertFalse(gains(manifest(listOf("fromTicket"), listOf("*")), manifest(listOf("fromTicket"), listOf("*"))))
        // The order of the entries says nothing
        assertFalse(gains(manifest(listOf("a.org", "b.org")), manifest(listOf("b.org", "a.org"))))
    }

    @Test
    fun theNetworkWhereThereWasNoneDropsTheFiles() {
        assertTrue(gains(manifest(), manifest(listOf("a.org"))))
        assertTrue(gains(manifest(), manifest(listOf("fromTicket"), listOf("fromTicket"))))
    }

    @Test
    fun aNewHostDropsTheFiles() {
        assertTrue(gains(manifest(listOf("a.org")), manifest(listOf("a.org", "b.org"))))
        assertTrue(gains(manifest(listOf("a.org")), manifest(listOf("b.org"))))
        // A name and the names below it are different servers
        assertTrue(gains(manifest(listOf("a.org")), manifest(listOf("*.a.org"))))
        assertTrue(gains(manifest(listOf("*.a.org")), manifest(listOf("a.org"))))
        assertTrue(gains(manifest(listOf("*.a.org")), manifest(listOf("*.b.a.org", "evil-a.org"))))
        // A ticket can name any server
        assertTrue(gains(manifest(listOf("a.org")), manifest(listOf("a.org", "fromTicket"))))
        assertTrue(gains(manifest(listOf("*.a.org")), manifest(listOf("fromTicket"))))
    }

    @Test
    fun aNewDownloadDropsTheFiles() {
        assertTrue(gains(manifest(listOf("a.org"), listOf("a.org")), manifest(listOf("a.org"), listOf("a.org", "b.org"))))
        assertTrue(gains(manifest(listOf("a.org"), listOf("a.org")), manifest(listOf("a.org"), listOf("fromTicket"))))
        assertTrue(gains(manifest(listOf("a.org")), manifest(listOf("a.org"), listOf("a.org"))))
        // A host doesn't cover a download, nor the other way round
        assertTrue(gains(manifest(listOf("b.org"), listOf("a.org")), manifest(listOf("a.org"), listOf("a.org"))))
        assertTrue(gains(manifest(listOf("a.org"), listOf("b.org")), manifest(listOf("a.org"), listOf("a.org"))))
    }

    @Test
    fun anyServerDropsTheFiles() {
        assertTrue(gains(manifest(listOf("a.org")), manifest(listOf("*"))))
        assertTrue(gains(manifest(listOf("fromTicket")), manifest(listOf("*"))))
        assertTrue(gains(manifest(listOf("*.b.org")), manifest(listOf("*"))))
        assertTrue(gains(manifest(listOf("a.org"), listOf("fromTicket")), manifest(listOf("a.org"), listOf("*"))))
    }

    @Test
    fun lessReachKeepsTheFiles() {
        assertFalse(gains(manifest(listOf("a.org")), manifest()))
        assertFalse(gains(manifest(listOf("a.org", "b.org")), manifest(listOf("a.org"))))
        assertFalse(gains(manifest(listOf("*")), manifest(listOf("a.org", "fromTicket", "*.b.org"))))
        assertFalse(gains(manifest(listOf("*.a.org")), manifest(listOf("b.a.org", "*.c.a.org"))))
        assertFalse(gains(manifest(listOf("a.org"), listOf("*")), manifest(listOf("a.org"), listOf("fromTicket", "b.org"))))
        assertFalse(gains(manifest(listOf("a.org"), listOf("a.org")), manifest(listOf("a.org"))))
        assertFalse(gains(manifest(listOf("*"), listOf("*")), manifest()))
    }

    @Test
    fun anEntryCoversOnlyWhatItAllows() {
        assertTrue(ExtensionUpdate.covers("*", "fromTicket"))
        assertTrue(ExtensionUpdate.covers("*.a.org", "b.c.a.org"))
        assertFalse(ExtensionUpdate.covers("*.a.org", "a.org"))
        assertFalse(ExtensionUpdate.covers("*.a.org", "ba.org"))
        assertFalse(ExtensionUpdate.covers("*.a.org", "*"))
        assertFalse(ExtensionUpdate.covers("fromTicket", "a.org"))
        assertFalse(ExtensionUpdate.covers("a.org", "*.a.org"))
        assertFalse(ExtensionUpdate.widens(setOf("a.org"), emptySet()))
        // Nothing never covers something: an empty list is no server, not every one
        assertTrue(ExtensionUpdate.widens(emptySet(), setOf("a.org")))
    }
}
