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

package org.eu.nl.syu.yareader.desktop.extensions

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.extensions.ChosenFile
import org.eu.nl.syu.yareader.extensions.ExtensionActionInput
import org.eu.nl.syu.yareader.extensions.ExtensionEngineMissingException
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.extensions.ExtensionPlace
import org.eu.nl.syu.yareader.extensions.ExtensionPlatform
import org.eu.nl.syu.yareader.extensions.ExtensionScriptException
import org.eu.nl.syu.yareader.models.BookInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Extensions as Linux runs them: the real script host, and hosts that lie. */
class ScriptHostsTest {
    private val home = Files.createTempDirectory("ruina-extensions-test").toFile()
    private val folders = XdgFolders(emptyMap(), home)
    private val hosts = ScriptHosts(ProgramFiles.find().scriptHost)
    private val told = CopyOnWriteArrayList<String>()
    private lateinit var manager: ExtensionManager

    private inner class Platform(override val runners: ScriptHosts) : ExtensionPlatform {
        override val tls = NamedHandshake
        override val failureTitle = "failed"
        override fun describe(error: ExtensionScriptException) = if (error is ExtensionEngineMissingException) "no sandbox" else error.message.orEmpty()
        override fun showToast(text: String) = tell("toast $text")
        override fun copy(label: String?, text: String, isByUser: Boolean) = tell("copy $text")
        override fun share(text: String) = tell("share $text")
        override fun openLink(url: String) = tell("link $url")
        private fun tell(what: String) {
            told += what
        }
    }

    @Before
    fun start() {
        TaskQueues.main = ThreadTaskQueue("main of the test")
        TaskQueues.finder = ThreadTaskQueue::current
        folders.create()
        manager = ExtensionManager(DesktopExtensionStore(folders), Platform(hosts))
    }

    @After
    fun end() {
        manager.close()
        hosts.close()
        home.deleteRecursively()
    }

    private fun install(manifest: String, script: String): String = runBlocking {
        val data = ByteArrayOutputStream().also { file ->
            ZipOutputStream(file).use { zip ->
                for ((name, text) in listOf("manifest.json" to manifest, "main.js" to script)) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                }
            }
        }.toByteArray()
        val offer = manager.read(object : ChosenFile {
            override val name = "test.yarx"
            override fun open() = ByteArrayInputStream(data)
        })
        manager.install(offer)
        offer.manifest.id
    }

    private fun sample(name: String): String {
        val folder = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "samples/extensions/$name") }.first { it.isDirectory }
        return install(File(folder, "manifest.json").readText(), File(folder, "main.js").readText())
    }

    private fun own(script: String, more: String = "") = install(
        """{"api": 1, "id": "test.own", "name": "Own", "version": "1", "main": "main.js", "actions": [{"id": "go", "title": "Go", "places": ["settings"]}] $more}""", script
    )

    private fun run(id: String, action: String, text: String? = null, book: BookInfo? = null) =
        manager.runAction(id, action, ExtensionActionInput(ExtensionPlace.SELECTION, text, book))

    private fun await(what: String, isTrue: () -> Boolean) = runBlocking { withTimeout(10_000) { while (!isTrue()) delay(5) } }.also { assertTrue(what, isTrue()) }

    private fun awaitMessage() = runBlocking { withTimeout(10_000) { manager.message.first { it != null }!! } }

    @Test
    fun samplesDoTheirWork() {
        val quotes = sample("quotes")
        val book = BookInfo("/a.epub").apply { title = "A Book" }
        run(quotes, "copy", " It was \uD83D\uDE00 a \uD800 day. ", book)
        await("it was copied") { told.isNotEmpty() }
        assertEquals("copy “It was \uD83D\uDE00 a \uFFFD day.”\n— A Book", told.single())

        // Stored for the next process
        runBlocking { withContext(TaskQueues.main.asDispatcher()) { manager.close() } }
        run(quotes, "last")
        assertEquals("“It was \uD83D\uDE00 a \uFFFD day.”\n— A Book", awaitMessage().text)
        manager.dismissMessage()

        sample("speech")
        assertEquals("See ruina.example he said.", runBlocking { manager.changeSpeech("See https://www.ruina.example/a/b?c=1 he[3] said.") })
    }

    @Test
    fun settingsAndRemovalReachTheDisk() {
        val id = sample("quotes")
        manager.setValue(id, "format", "markdown")
        manager.setEnabled(id, false)
        val again = ExtensionManager(DesktopExtensionStore(folders), Platform(hosts))
        val extension = runBlocking { again.extensions.first { it != null }!!.single() }
        assertEquals(false to "markdown", extension.isEnabled to extension.values["format"])
        runBlocking { manager.remove(id) }
        assertEquals(emptyList<File>(), listOf(File(folders.data, "extensions"), File(folders.state, "extension-settings")).flatMap { it.listFiles().orEmpty().toList() })
    }

    /** Anybody can make a file that replaces an extension. */
    @Test
    fun anUpdateThatCanSendMoreStartsWithoutWhatWasEntrusted() {
        val settings = """, "settings": [{"type": "text", "key": "login", "title": "Login"}, {"type": "switch", "key": "big", "title": "Big"}, {"type": "file", "key": "key", "title": "Key"}]"""
        val script = "yareader.onAction('go', () => { yareader.storage.set('token', 'secret'); yareader.toast('done'); });"
        val id = own(script, settings)
        manager.setValue(id, "login", "me")
        manager.setValue(id, "big", "1")
        runBlocking {
            manager.setFile(id, "key", object : ChosenFile {
                override val name = "a.key"
                override fun open() = ByteArrayInputStream(byteArrayOf(1))
            })
        }
        val key = File(folders.state, "extension-files/$id/key")
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(key.toPath())))
        run(id, "go")
        await("it has run") { told.isNotEmpty() }
        fun left() = File(folders.state, "extension-settings/$id.json").readText()

        own(script, settings)
        assertTrue(key.exists() && "secret" in left() && "\"me\"" in left())
        own(script, "$settings, \"permissions\": [\"links\"]")
        assertFalse(key.exists() || "secret" in left() || "\"me\"" in left())
        assertEquals("1", manager.extensions.value!!.single().values["big"])
    }

    @Test
    fun nothingIsCalculatedBetweenCalls() {
        val script = """
            const digest = () => { try { yareader.crypto.digest('sha1', new Uint8Array(1)); return 'yes'; } catch (e) { return e.message; } };
            let later = '';
            const atStart = digest();
            yareader.onAction('go', () => { if (!later) setTimeout(() => { later = digest(); }, 50); yareader.toast([atStart, digest(), later].join()); });
        """
        val id = own(script, """, "permissions": ["books"], "hooks": ["decrypt"], "decrypts": ["adobeAdept"]""".replace("\"api\"", ""))
        run(id, "go")
        await("the first call has ended") { told.size == 1 }
        Thread.sleep(300)
        run(id, "go")
        await("the second call has ended") { told.size == 2 }
        assertEquals("toast yes,yes,this is only possible while the extension is being used", told.last())
    }

    @Test
    fun aScriptHasNothingButTheApp() {
        val id = own(
            """yareader.onAction("go", () => { yareader.toast([typeof fetch, typeof XMLHttpRequest, typeof WebSocket, typeof process, typeof require, typeof std].join()); });
               """
        )
        run(id, "go")
        await("it has answered") { told.isNotEmpty() }
        assertEquals("toast undefined,undefined,undefined,undefined,undefined,undefined", told.single())
    }

    @Test
    fun aScriptInALoopHoldsNothingUp() {
        own("yareader.onSpeech(() => { for (;;); });", """, "hooks": ["speech"]""")
        val start = System.nanoTime()
        runBlocking { repeat(5) { assertEquals("as it was", manager.changeSpeech("as it was")) } }
        val seconds = (System.nanoTime() - start) / 1e9
        assertTrue("after three times it isn't asked any more: $seconds s", seconds < 7)
        await("its process is gone") { ProcessHandle.current().children().noneMatch { it.info().command().orElse("").endsWith("script-host") } }
    }

    @Test
    fun mistakesAreTold() {
        run(own("this is no script"), "go")
        assertEquals("failed", awaitMessage().title)
        manager.dismissMessage()
        run(own("yareader.onAction('go', () => { throw new Error('nothing works'); });"), "go")
        assertEquals("nothing works", awaitMessage().text)
        manager.dismissMessage()
        run(own("yareader.onAction('go', () => { 'a'.repeat(1e9).split(''); });"), "go")
        assertEquals("the script has crashed", awaitMessage().text)
    }

    /** What isn't shut in gets no script. */
    @Test
    fun aHostWithoutWallsIsRefused() {
        val script = File(home, "said")
        val answers = mapOf(
            // It says that all is well
            "printf 'H\\002\\000\\000\\000\\001\\000\\000\\000\\001\\000\\000\\000\\001x1'; cat > '$script'" to "no sandbox",
            "printf 'X\\001\\000\\000\\000\\000\\000\\000\\000\\002no'" to "no sandbox",
            "exit 3" to "the script has crashed",
            "printf 'nonsense that goes on'; sleep 5" to "the script was stopped, because it has tried to get out"
        )
        for ((code, expected) in answers) {
            val program = File(home, "host").apply {
                writeText("#!/bin/sh\n$code\n")
                setExecutable(true)
            }
            manager = ExtensionManager(DesktopExtensionStore(folders), Platform(ScriptHosts(program)))
            runBlocking { manager.awaitLoaded() }
            run(own("1"), "go")
            assertEquals(code, expected, awaitMessage().text)
        }
        assertEquals("", if (script.exists()) script.readText() else "")
    }

    @Test
    fun badMessagesAreRefused() {
        fun message(type: Char, count: Int, vararg sizes: Int, content: ByteArray = ByteArray(0)) = ByteArrayOutputStream().also {
            DataOutputStream(it).run {
                writeByte(type.code)
                writeByte(count)
                writeInt(7)
                sizes.forEach(::writeInt)
                write(content)
            }
        }.toByteArray()

        fun read(data: ByteArray) = HostReader(ByteArrayInputStream(data)).read()
        val bad = mapOf(
            "unknown type" to message('Z', 0),
            "of the app" to message('A', 1, 0),
            "too many fields" to message('P', 200, *IntArray(200)),
            "too long" to message('R', 2, 1, MAX_MESSAGE_SIZE),
            "a length that would be negative" to message('R', 2, -1, 0),
            "lengths that would add up to little" to message('C', 4, -1, -1, -1, 3),
            "a long problem" to message('P', 1, 8001),
            "not UTF-8" to message('P', 1, 1, content = byteArrayOf(-1)),
            "half of a character" to message('P', 1, 3, content = byteArrayOf(0xED.toByte(), 0xA0.toByte(), 0x80.toByte()))
        )
        for ((name, data) in bad) assertThrows(name, HostileHostException::class.java) { read(data) }
        assertThrows(EOFException::class.java) { read(message('R', 2, 1, 1000, content = "1ab".toByteArray())) }
        assertEquals("1äb", read(message('R', 2, 1, 3, content = "1äb".toByteArray())).fields.joinToString(""))
    }
}
