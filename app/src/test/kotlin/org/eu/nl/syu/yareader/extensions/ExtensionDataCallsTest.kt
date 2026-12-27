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

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtensionDataCallsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun manifest(more: String = "") = ExtensionManifest.parse(
        """{"api": 2, "id": "org.example.test", "name": "Test", "version": "1", "main": "main.js",
            "settings": [{"type": "file", "key": "myKey", "title": "Key"}, {"type": "text", "key": "note", "title": "Note"}]$more}"""
    )

    private val withBooks = manifest(""", "permissions": ["books"], "hooks": ["decrypt"], "decrypts": ["schemeA"]""")

    private fun calls(manifest: ExtensionManifest = withBooks) = ExtensionDataCalls(manifest) { key ->
        if (key == "myKey") "abc".toByteArray() else throw IOException("/data/secret/path")
    }

    private fun ExtensionDataCalls.ask(name: String, options: String = "{}", data: String = "", book: ExtensionBookFile? = null) =
        answer(name, options, data) { id -> book.takeIf { id == "7" } }

    @Test
    fun answersSayWhatTheyAre() {
        assertEquals("=ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0=", calls().ask("digest", """{"algorithm": "sha256"}""", "YWJj"))
        assertEquals("=", calls().ask("inflateRaw", "{}", "AwA="))
        assertEquals("", calls().ask("inflateRaw", "{}", "/////w=="))
        assertEquals("!there is no \"nothing\"", calls().ask("nothing"))
    }

    @Test
    fun keysAndTheirAnswersComeThrough() {
        fun ask(name: String, options: String, data: String) = calls(manifest()).ask(name, options, data)
        val key = ExtensionToolkitTest.PKCS8
        assertEquals("=" + ExtensionToolkitTest.SIGNED_SHA1, ask("rsaSign", """{"key": "$key", "digest": "sha1"}""", "aGVsbG8="))
        val opened = ask("pkcs12", """{"password": "secret"}""", ExtensionToolkitTest.PKCS12)
        assertEquals(""":{"privateKeyDer":"$key","certificateDer":"${ExtensionToolkitTest.CERTIFICATE}"}""", opened)
        assertEquals("", ask("pkcs12", """{"password": "wrong"}""", ExtensionToolkitTest.PKCS12))
        assertEquals(173, ask("rsaEncrypt", """{"key": "${ExtensionToolkitTest.CERTIFICATE}"}""", "aGVsbG8=").length)
        assertEquals("=XYdJ4q91MbK/ZmHp5drwEg==", ask("aesCbcEncrypt", """{"key": "AAECAwQFBgcICQoLDA0ODw==", "padding": "pkcs5"}""", "aGVsbG8="))
        assertEquals("!the data has to have 128 bytes, as the modulus of the key", ask("rsaDecryptRaw", """{"key": "$key"}""", "aGVsbG8="))
        assertEquals(9, ask("random", """{"count": 6}""", "").length)
        assertEquals("!the answer isn't there any more", ask("taskBytes", """{"task": "1"}""", ""))
    }

    @Test
    fun badMessagesAreRefused() {
        for (options in listOf("", "[]", "{", "{\"algorithm\": 5}", "{}")) assertTrue(calls().ask("digest", options, "YWJj").startsWith("!"))
        assertEquals("!the message is not valid", calls().ask("digest", """{"algorithm": "md5"}""", "*"))
        assertEquals("!there is too much data", calls().ask("digest", " ".repeat(100_001)))
        assertEquals("!there is too much data", calls().ask("digest", """{"algorithm": "md5"}""", "A".repeat(ExtensionToolkit.MAX_BYTES / 3 * 4 + 8)))
    }

    @Test
    fun onlyFilesOfSettingsCanBeRead() {
        assertEquals("=YWJj", calls().ask("file", """{"key": "myKey"}"""))
        for (key in listOf("note", "../myKey", "/etc/hosts", "")) assertTrue(calls().ask("file", """{"key": "$key"}""").startsWith("!there is no file setting"))
        val failing = ExtensionDataCalls(withBooks) { throw IOException("/data/secret/path") }
        assertFalse("secret" in failing.ask("file", """{"key": "myKey"}"""))
    }

    @Test
    fun booksNeedThePermissionAndARunningCall() {
        val input = File(folder.root, "in").apply { writeText("hello") }
        ExtensionBookFile(input, File(folder.root, "out")).use { book ->
            for (name in listOf("read", "write", "zipOpen", "zipNames", "zipEntry", "zipRead", "zipCreate", "zipAdd", "zipCopy", "zipClose")) {
                val options = """{"book": "7", "offset": 0, "length": 5, "name": "a"}"""
                assertEquals("!the permission \"books\" is missing in manifest.json", calls(manifest()).ask(name, options, "", book))
                assertEquals("!the book is closed", calls().ask(name, options.replace("7", "8"), "", book))
                assertEquals("!the book is closed", calls().ask(name, options, "", null))
            }
            assertEquals("=aGVs", calls().ask("read", """{"book": "7", "offset": 0, "length": 3}""", "", book))
            // With only the other permission there are tickets, but the call still has to be there
            val withNetwork = calls(manifest(""", "permissions": ["network"], "hosts": ["*"]"""))
            assertEquals("!the book is closed", withNetwork.ask("read", """{"book": "8", "offset": 0, "length": 3}""", "", book))
            assertEquals("", withNetwork.ask("suggestName", """{"book": "7", "name": "../../a/b.epub"}""", "", book))
            assertEquals("a b.epub", book.suggestedName)
            for (offset in listOf("0.5", "\"0\"", "1e300", "null", "-1")) {
                assertTrue(calls().ask("read", """{"book": "7", "offset": $offset, "length": 3}""", "", book).startsWith("!"))
            }
        }
    }
}
