/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionPagePolicyTest {

    private val ways = listOf(
        "data:text/html,<script>new RTCPeerConnection()</script>",
        "data:text/html;base64,PHNjcmlwdD4=",
        "DATA:text/html,x",
        " data:text/html,x",
        "\u0000data:text/html,x",
        "about:blank",
        "about:srcdoc",
        "ABOUT:blank",
        "javascript:alert(1)",
        "blob:null/0b3a6d5e-0000-0000-0000-000000000000",
        "file:///data/data/org.eu.nl.syu.yareader/no_backup/extension_files/x/key",
        "content://org.eu.nl.syu.yareader.provider/x",
        "https://attacker.example/",
        "http://10.0.0.1/",
        "ws://attacker.example/",
        "intent://x#Intent;end",
        "filesystem:null/temporary/x",
        "chrome://version",
        "//attacker.example/",
        "relative",
        "",
        "d\nata:text/html,x"
    )

    @Test
    fun nothingLoadsOnceTheScriptRuns() {
        for (url in ways) assertFalse(url, ExtensionPagePolicy.allowsRequest(url, isPageReady = true))
        assertFalse(ExtensionPagePolicy.allowsRequest(null, isPageReady = true))
    }

    @Test
    fun beforeThatOnlyThePageItself() {
        for (url in listOf("data:text/html;charset=utf-8;base64,PCFET0NUWVBFIGh0bWw+", "about:blank", "Data:text/html,x")) {
            assertTrue(url, ExtensionPagePolicy.allowsRequest(url, isPageReady = false))
        }
        for (url in listOf("javascript:x", "blob:null/1", "file:///x", "content://x/y", "https://a.org/", "//a.org/", "", "d\nata:x")) {
            assertFalse(url, ExtensionPagePolicy.allowsRequest(url, isPageReady = false))
        }
        assertFalse(ExtensionPagePolicy.allowsRequest(null, isPageReady = false))
    }

    @Test
    fun theSchemeIsFoundAsABrowserFindsIt() {
        assertEquals("data", ExtensionPagePolicy.schemeOf("  DaTa:x"))
        assertEquals("view-source", ExtensionPagePolicy.schemeOf("view-source:https://a.org"))
        assertNull(ExtensionPagePolicy.schemeOf(":x"))
        assertNull(ExtensionPagePolicy.schemeOf("1data:x"))
        assertNull(ExtensionPagePolicy.schemeOf("no scheme"))
    }
}
