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

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionPackageTest {

    private fun manifest(vararg more: String) =
        (listOf(""""api": 1""", """"id": "org.example.test"""", """"name": "Test"""", """"version": "1"""") + more).joinToString(", ", "{", "}")

    private fun setting(json: String) =
        ExtensionManifest.parse(manifest(""""settings": [$json]""")).settings.single() as ExtensionSetting.Value

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, content) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun assertRefused(reason: String, block: () -> Unit) {
        val message = assertThrows(ExtensionFormatException::class.java, block).message.orEmpty()
        assertTrue("\"$message\" doesn't say \"$reason\"", reason in message)
    }

    @Test
    fun aManifestNeedsLittle() {
        val manifest = ExtensionManifest.parse(manifest())
        assertEquals("org.example.test", manifest.id)
        assertEquals("Test", manifest.name.get(Locale.FRENCH))
        assertTrue(manifest.settings.isEmpty() && manifest.actions.isEmpty() && manifest.hooks.isEmpty())
    }

    @Test
    fun textsAreInTheLanguageOfTheApp() {
        val name = ExtensionManifest.parse(manifest().replace("\"Test\"", """{"en": "Quotes", "ru": "Цитаты", "pt-BR": "Citações"}""")).name
        assertEquals("Цитаты", name.get(Locale.forLanguageTag("ru-RU")))
        assertEquals("Citações", name.get(Locale.forLanguageTag("pt-BR")))
        assertEquals("Quotes", name.get(Locale.GERMAN))
        val other = ExtensionManifest.parse(manifest().replace("\"Test\"", """{"en": "Quotes", "zh-CN": "引文", "zh-Hant": "引文集", "he": "ציטוטים"}""")).name
        assertEquals("引文", other.get(Locale.forLanguageTag("zh-Hans-CN")))
        assertEquals("引文集", other.get(Locale.forLanguageTag("zh-Hant-TW")))
        assertEquals("ציטוטים", other.get(Locale.forLanguageTag("iw-IL")))
        assertEquals("Citações", name.get(Locale.forLanguageTag("pt-BR-u-mu-celsius")))
    }

    @Test
    fun settingsHaveDefaultsThatTheyAccept() {
        assertEquals("0", setting("""{"type": "switch", "key": "a", "title": "A"}""").default)
        assertEquals("1", setting("""{"type": "switch", "key": "a", "title": "A", "default": true}""").default)
        assertEquals("5", setting("""{"type": "number", "key": "a", "title": "A", "min": 5, "max": 9}""").default)
        assertEquals("x", setting("""{"type": "choice", "key": "a", "title": "A", "options": [{"value": "x", "title": "X"}]}""").default)
        assertRefused("can't have the default") { setting("""{"type": "number", "key": "a", "title": "A", "default": 200}""") }
        assertRefused("can't have the default") { setting("""{"type": "choice", "key": "a", "title": "A", "default": "y", "options": [{"value": "x", "title": "X"}]}""") }
        assertRefused("true or false") { setting("""{"type": "switch", "key": "a", "title": "A", "default": "on"}""") }
    }

    @Test
    fun numbersStayInTheirRange() {
        val number = setting("""{"type": "number", "key": "a", "title": "A", "min": -2, "max": 9}""")
        assertTrue(number.accepts("-2") && number.accepts("9"))
        assertFalse(number.accepts("10") || number.accepts("1.5") || number.accepts("") || number.accepts("+5") || number.accepts("٥"))
    }

    @Test
    fun mistakesInAManifestAreNamed() {
        assertRefused("not valid JSON") { ExtensionManifest.parse("{") }
        assertRefused("JSON object") { ExtensionManifest.parse("[]") }
        assertRefused("\"api\" is missing") { ExtensionManifest.parse("{}") }
        assertRefused("newer version") { ExtensionManifest.parse(manifest().replace("\"api\": 1", "\"api\": 99")) }
        for (id in listOf("test", "Org.Example", "../../databases", "org..test", ".new-org.example")) {
            assertRefused("\"id\"") { ExtensionManifest.parse(manifest().replace("org.example.test", id)) }
        }
        assertRefused("no permission \"internet\"") { ExtensionManifest.parse(manifest(""""permissions": ["internet"]""")) }
        assertRefused("\"main\" is missing") { ExtensionManifest.parse(manifest(""""hooks": ["speech"]""")) }
        assertRefused("not a path") { ExtensionManifest.parse(manifest(""""main": "../main.js"""")) }
        assertRefused("not a switch") { setting("""{"type": "text", "key": "a", "title": "A", "dependsOn": "b"}""") }
        assertRefused("two of setting") {
            ExtensionManifest.parse(manifest(""""settings": [{"type": "text", "key": "a", "title": "A"}, {"type": "switch", "key": "a", "title": "B"}]"""))
        }
    }

    @Test
    fun aFileIsASettingWithoutAValue() {
        val manifest = ExtensionManifest.parse(
            manifest(""""settings": [{"type": "switch", "key": "a", "title": "A"}, {"type": "file", "key": "b", "title": "B", "dependsOn": "a"}, {"type": "file", "key": "c", "title": "C", "maxBytes": 1048576}]""")
        )
        assertEquals(listOf("a"), manifest.values.map { it.key })
        assertEquals(listOf("b" to 65536, "c" to 1048576), manifest.files.map { it.key to it.maxBytes })
        assertEquals("a", manifest.files.first().dependsOn)

        fun file(more: String) = ExtensionManifest.parse(manifest(""""settings": [{"type": "file", "title": "A", $more}]"""))
        for (size in listOf("0", "-1", "1048577")) assertRefused("\"maxBytes\"") { file(""""key": "a", "maxBytes": $size""") }
        assertRefused("whole number") { file(""""key": "a", "maxBytes": "big"""") }
        assertRefused("can't have a default") { file(""""key": "a", "default": "x"""") }
        for (key in listOf("../a", "a/b", ".a", "")) assertThrows(ExtensionFormatException::class.java) { file(""""key": "$key"""") }
        assertRefused("two of setting") {
            ExtensionManifest.parse(manifest(""""settings": [{"type": "file", "key": "a", "title": "A"}, {"type": "text", "key": "a", "title": "B"}]"""))
        }
        assertRefused("not a switch") {
            ExtensionManifest.parse(manifest(""""settings": [{"type": "file", "key": "a", "title": "A"}, {"type": "text", "key": "b", "title": "B", "dependsOn": "a"}]"""))
        }
    }

    @Test
    fun decryptingNeedsThePermissionForBooks() {
        val hook = """"main": "main.js", "hooks": ["decrypt"]"""
        assertRefused("needs the permission \"books\"") { ExtensionManifest.parse(manifest(hook)) }
        assertRefused("needs the permission \"books\"") { ExtensionManifest.parse(manifest(hook, """"permissions": ["share"]""")) }
        val manifest = ExtensionManifest.parse(manifest(hook, """"permissions": ["books"]""", """"decrypts": ["schemeA", "schemeB"]"""))
        assertEquals(setOf(ExtensionHook.DECRYPT), manifest.hooks)
        assertEquals(setOf(ExtensionPermission.BOOKS), manifest.permissions)
        assertEquals(setOf("schemeA", "schemeB"), manifest.decrypts)
        // Whatever version of the interface it names
        for (api in 1..EXTENSION_API_VERSION) {
            for (list in listOf(""""x": 1""", """"decrypts": []""")) {
                assertRefused("the hook \"decrypt\" needs \"decrypts\", a list with at least one kind of encryption") {
                    ExtensionManifest.parse(manifest(hook, """"permissions": ["books"]""", list).replace("\"api\": 1", "\"api\": $api"))
                }
            }
        }
        assertRefused("needs the hook") { ExtensionManifest.parse(manifest(""""permissions": ["books"]""", """"decrypts": ["schemeA"]""")) }
        assertRefused("kind of encryption") { ExtensionManifest.parse(manifest(hook, """"permissions": ["books"]""", """"decrypts": ["a b"]""")) }
    }

    @Test
    fun ticketsNeedThePermissionForTheNetwork() {
        val hook = """"main": "main.js", "hooks": ["fulfill"]"""
        val network = """"permissions": ["network"], "hosts": ["fromTicket"]"""
        val downloads = """"downloads": ["*"]"""
        assertRefused("\"fulfill\" needs the permission \"network\"") { ExtensionManifest.parse(manifest(hook)) }
        assertRefused("\"fulfill\" needs the permission \"network\"") { ExtensionManifest.parse(manifest(hook, """"permissions": ["books", "links"]""")) }
        val manifest = ExtensionManifest.parse(manifest(hook, network, downloads, """"fulfills": ["acsm"]""").replace("\"api\": 1", "\"api\": 3"))
        assertEquals(setOf(ExtensionHook.FULFILL), manifest.hooks)
        assertEquals(setOf(ExtensionPermission.NETWORK), manifest.permissions)
        assertEquals(setOf("acsm"), manifest.fulfills)
        assertEquals(setOf("fromTicket"), manifest.hosts)
        assertEquals(setOf("*"), manifest.downloads)
        for (list in listOf(""""x": 1""", """"downloads": []""")) {
            assertRefused("the hook \"fulfill\" needs \"downloads\", a list with at least one server") {
                ExtensionManifest.parse(manifest(hook, network, """"fulfills": ["acsm"]""", list))
            }
        }
        assertRefused("\"downloads\" needs the hook \"fulfill\"") { ExtensionManifest.parse(manifest(network, downloads)) }
        assertRefused("\"*.com\" can't be in \"downloads\"") { ExtensionManifest.parse(manifest(hook, network, """"fulfills": ["acsm"]""", """"downloads": ["*.com"]""")) }
        for (list in listOf(""""x": 1""", """"fulfills": []""")) {
            assertRefused("the hook \"fulfill\" needs \"fulfills\", a list with at least one kind of ticket") { ExtensionManifest.parse(manifest(hook, network, downloads, list)) }
        }
        assertRefused("\"fulfills\" needs the hook \"fulfill\"") { ExtensionManifest.parse(manifest(network, """"fulfills": ["acsm"]""")) }
        assertRefused("kind of ticket") { ExtensionManifest.parse(manifest(hook, network, downloads, """"fulfills": ["../acsm"]""")) }
        // An action can use the network without any hook
        assertEquals(setOf(ExtensionPermission.NETWORK), ExtensionManifest.parse(manifest(network)).permissions)
    }

    @Test
    fun theNetworkNeedsItsHosts() {
        val network = """"permissions": ["network"]"""
        fun hosts(vararg hosts: String) = ExtensionManifest.parse(manifest(network, hosts.joinToString(prefix = "\"hosts\": [", postfix = "]") { "\"$it\"" })).hosts
        for (api in 1..EXTENSION_API_VERSION) {
            for (list in listOf(""""x": 1""", """"hosts": []""")) {
                assertRefused("the permission \"network\" needs \"hosts\", a list with at least one server") {
                    ExtensionManifest.parse(manifest(network, list).replace("\"api\": 1", "\"api\": $api"))
                }
            }
        }
        assertRefused("\"hosts\" needs the permission \"network\"") { ExtensionManifest.parse(manifest(""""hosts": ["example.org"]""")) }
        assertRefused("\"hosts\" has to be a list") { ExtensionManifest.parse(manifest(network, """"hosts": "*"""")) }
        assertEquals(setOf("*"), hosts("*"))
        assertEquals(
            setOf("fromTicket", "*.adobe.com", "activate.dtsbytebooks.com", "a_b.example.org", "93.184.216.34"),
            hosts("fromTicket", "*.Adobe.com", "Activate.DTSbytebooks.com", "activate.dtsbytebooks.com", "a_b.example.org", "93.184.216.34")
        )
        val bad = listOf(
            "", " ", "**", "*.", "*.*", "*.com", "a.*", "a.*.org", "*a.org", "*.*.org", "example.org:80", "https://example.org", "example.org/", "user@example.org",
            ".example.org", "example.org.", "example..org", "-a.org", "a-.org", "a b.org", "bücher.de", "[::1]", "localhost", "FromTicket", "fromticket",
            "*.216.34", "${"a".repeat(64)}.org", "a.".repeat(130) + "org"
        )
        for (host in bad) assertRefused("\"$host\" can't be in \"hosts\"") { hosts("example.org", host) }
    }

    @Test
    fun aNameCanNotFillTheScreen() {
        assertRefused("longer than 60") { ExtensionManifest.parse(manifest().replace("Test", "x".repeat(61))) }
        assertRefused("one line") { ExtensionManifest.parse(manifest().replace("Test", "a\\nb")) }
        assertRefused("one line") { ExtensionManifest.parse(manifest().replace("Test", "a\u2028b")) }
        assertRefused("direction") { ExtensionManifest.parse(manifest().replace("Test", "a\u202Eb")) }
    }

    @Test
    fun aPackageHasAManifestAndItsScript() {
        val manifest = manifest(""""main": "main.js"""")
        assertEquals(setOf("manifest.json", "main.js"), ExtensionPackage.parse(zip("manifest.json" to manifest, "main.js" to "")).files.keys)
        assertRefused("is missing") { ExtensionPackage.parse(zip("manifest.json" to manifest)) }
        assertRefused("no manifest.json") { ExtensionPackage.parse(zip("main.js" to "")) }
        assertRefused("not a zip file") { ExtensionPackage.parse("hello".toByteArray()) }
    }

    @Test
    fun theFolderMayBeInThePackageToo() {
        val content = ExtensionPackage.parse(
            zip("test/manifest.json" to manifest(""""main": "src/main.js""""), "test/src/main.js" to "", "__MACOSX/test/._main.js" to "")
        )
        assertEquals(setOf("manifest.json", "src/main.js"), content.files.keys)
    }

    @Test
    fun filesStayInTheirFolder() {
        for (path in listOf("../evil.js", "a/../../evil.js", "/evil.js", "a\\..\\evil.js", "a//b.js")) {
            assertRefused("a file with the name") { ExtensionPackage.parse(zip("manifest.json" to manifest(), path to "")) }
        }
    }

    @Test
    fun aManifestCanNotExhaustTheParser() {
        assertRefused("too many levels") { ExtensionManifest.parse(manifest(""""x": ${"[".repeat(100_000)}${"]".repeat(100_000)}""")) }
        assertRefused("manifest.json is too big") { ExtensionManifest.parse(manifest(""""x": [${"0,".repeat(200_000)}0]""")) }
        ExtensionManifest.parse(manifest(""""description": "${"[".repeat(500)} \" {{{""""))
    }

    @Test
    fun aScriptHasALimit() {
        val manifest = manifest(""""main": "main.js"""")
        assertRefused("bigger than 1 MB") { ExtensionPackage.parse(zip("manifest.json" to manifest, "main.js" to " ".repeat(1024 * 1024 + 1))) }
    }

    @Test
    fun aSmallFileCanNotBecomeAHugeOne() {
        val bomb = zip("manifest.json" to manifest(), "zeros" to "0".repeat(11 * 1024 * 1024))
        assertTrue(bomb.size < 100_000)
        assertRefused("too big") { ExtensionPackage.parse(bomb) }
    }

    @Test
    fun theSamplesCanBeInstalled() {
        val samples = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "samples/extensions") }.first { it.isDirectory }
        val folders = samples.listFiles().orEmpty().filter { it.isDirectory }
        assertTrue(folders.isNotEmpty())
        for (folder in folders) {
            val files = folder.walk().filter { it.isFile }.map { it.relativeTo(folder).path to it.readText() }.toList()
            ExtensionPackage.parse(zip(*files.toTypedArray()))
        }
    }
}
