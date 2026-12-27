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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtensionTasksTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val ticket by lazy { ExtensionBookFile(File(folder.root, "in").apply { writeText(TICKET) }, File(folder.root, "out"), ExtensionTasks.MAX_BOOK_BYTES) }
    private val messages = LinkedBlockingQueue<String>()

    /** What the script is doing. */
    private val work = object : ExtensionWork {
        @Volatile
        var isActionRunning = false

        @Volatile
        var isTicketOpen = true

        override fun mayUseNetwork() = isActionRunning || isTicketOpen
        override fun mayTakeLong() = mayUseNetwork()
        override fun findTicket(id: String) = ticket.takeIf { isTicketOpen && id == "7" }
        override fun currentTicket() = ticket.takeIf { isTicketOpen }
    }

    private val server = ExtensionTestServer { request ->
        val length = request.path.substringAfter("?", "").toLongOrNull()
        when (request.path.substringBefore("?")) {
            "/silent" -> null
            "/error" -> "HTTP/1.1 403 Forbidden\r\nContent-Length: 4\r\n\r\npage".toByteArray()
            "/says" -> "HTTP/1.1 200 OK\r\nContent-Length: $length\r\n\r\n".toByteArray()
            "/has" -> "HTTP/1.1 200 OK\r\n\r\n".toByteArray() + ByteArray(length!!.toInt())
            "/to" -> "HTTP/1.1 302 Found\r\nLocation: ${request.path.substringAfter("?")}\r\n\r\n".toByteArray()
            "/half" -> "HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nhalf".toByteArray()
            else -> "HTTP/1.1 200 OK\r\nETag: \"1\"\r\n\r\nhello ${request.body.decodeToString()}".toByteArray()
        }
    }

    /** @param more is what else the manifest has. */
    private fun tasksWith(more: String) = ExtensionTasks(
        ExtensionManifest.parse("""{"api": 3, "id": "org.example.test", "name": "Test", "version": "1", "main": "main.js", $more}"""),
        work, server.http
    ) { messages.add(it) }

    private fun listOfTexts(entries: List<String>) = entries.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }

    private fun tasks(hosts: List<String> = listOf("*"), downloads: List<String> = listOf("*")) = tasksWith(
        """"permissions": ["network"], "hooks": ["fulfill"], "fulfills": ["acsm"], "hosts": ${listOfTexts(hosts)}, "downloads": ${listOfTexts(downloads)}"""
    )

    private val tasks by lazy { tasks() }

    private fun ExtensionTasks.fetch(id: Any, path: String = "/", more: String = "") = start("fetch", """{"task": "$id", "url": "http://shop.test$path"$more}""", "")

    private fun ExtensionTasks.download(id: Any, path: String, book: String = "7") =
        start("download", """{"task": "$id", "book": "$book", "url": "http://shop.test$path"}""", "")

    private fun nextMessage(): JsonObject = Json.parseToJsonElement(messages.poll(20, TimeUnit.SECONDS) ?: error("no message")).jsonObject

    private fun nextError() = nextMessage()["error"]?.jsonPrimitive?.content.orEmpty()

    private fun assertContains(part: String, text: String) = assertTrue("\"$text\" doesn't say \"$part\"", part in text)

    @After
    fun close() {
        tasks.close()
        server.close()
        ticket.close()
    }

    @Test
    fun aRequestIsAnsweredLater() {
        assertEquals("", tasks.start("fetch", """{"task": "1", "url": "http://shop.test/", "method": "POST", "headers": {"x-a": "b"}}""", Base64.encode("you".toByteArray())))
        val message = nextMessage()
        assertEquals("1", message["task"]!!.jsonPrimitive.content)
        assertEquals("""{"status":200,"headers":{"etag":"\"1\""},"url":"http://shop.test/"}""", message["value"].toString())
        assertEquals("b", server.requests.single().headers["x-a"])
        assertArrayEquals("hello you".toByteArray(), tasks.takeBytes("1"))
        assertNull(tasks.takeBytes("1"))
        assertNull(tasks.takeBytes("2"))
    }

    @Test
    fun theNetworkNeedsItsPermissionAndARunningCall() {
        val without = tasksWith(""""permissions": ["books", "links"]""")
        assertContains("\"network\" is missing", without.fetch(1))
        assertContains("\"network\" is missing", without.download(1, "/"))
        work.isTicketOpen = false
        assertContains("only possible while", tasks.fetch(1))
        assertContains("only possible while", tasks.start("rsaKey", """{"task": "1", "bits": 1024}""", ""))
        assertEquals("the ticket is closed", tasks.download(1, "/"))
        work.isActionRunning = true
        assertEquals("the ticket is closed", tasks.download(1, "/"))
        assertEquals("", tasks.fetch(1))
        nextMessage()
        assertEquals(1, server.requests.size)
        work.isTicketOpen = true
        assertEquals("the ticket is closed", tasks.download(2, "/", book = "8"))
    }

    private fun ExtensionTasks.assertHost(isAllowed: Boolean, url: String, name: String = "fetch") {
        assertEquals("", start(name, """{"task": "1", "book": "7", "url": "$url"}""", ""))
        val message = nextMessage()
        assertEquals("$message", isAllowed, "value" in message)
        val list = if (name == "fetch") "hosts" else "downloads"
        if (!isAllowed) assertContains("in \"$list\" of manifest.json", message["error"]!!.jsonPrimitive.content)
        takeBytes("1")
    }

    private val redirect = "http://shop.test/to?http://books.test/"

    @Test
    fun onlyTheHostsOfTheManifestAreContacted() {
        for (name in listOf("fetch", "download")) {
            // The other list is for something else
            fun only(vararg entries: String) = if (name == "fetch") tasks(entries.toList(), listOf("*")) else tasks(listOf("*"), entries.toList())
            val named = only("shop.test")
            named.assertHost(true, "http://shop.test/", name)
            named.assertHost(true, "http://SHOP.test:8080/", name)
            named.assertHost(true, "http://shop.test/to?/", name)
            server.requests.clear()
            for (host in listOf("books.test", "a.shop.test", "shop.test.books.test")) named.assertHost(false, "http://$host/", name)
            assertTrue(server.requests.isEmpty())
            // Nor by a redirect
            named.assertHost(false, redirect, name)
            assertEquals(listOf("shop.test"), server.requests.map { it.headers["Host"] })
            only("shop.test", "books.test").assertHost(true, redirect, name)
            // This doesn't open the network of the user
            for (entry in listOf("*", "10.0.0.1")) {
                assertEquals("", only(entry).start(name, """{"task": "1", "book": "7", "url": "http://10.0.0.1/"}""", ""))
                assertContains("on the internet", nextError())
            }
        }
    }

    @Test
    fun aTicketOpensItsHostsWhileItIsFulfilled() {
        for (name in listOf("fetch", "download")) {
            fun only(vararg entries: String) = if (name == "fetch") tasks(entries.toList(), listOf("*")) else tasks(listOf("*"), entries.toList())
            only("fromTicket").assertHost(true, "http://shop.test/", name)
            only("fromTicket").assertHost(false, "http://books.test/", name)
            only("fromTicket").assertHost(false, redirect, name)
            only("fromTicket", "books.test").assertHost(true, redirect, name)
            // Another entry doesn't open the ticket's
            only("books.test").assertHost(false, "http://shop.test/", name)
        }
        work.isActionRunning = true
        work.isTicketOpen = false
        server.requests.clear()
        tasks(listOf("fromTicket")).assertHost(false, "http://shop.test/")
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun aDownloadOnlyGetsSomething() {
        for (more in listOf(""""method": "POST"""", """"headers": {"x-a": "b"}""", """"method": "POST", "headers": {}""")) {
            assertContains("GET without headers", tasks.start("download", """{"task": "1", "book": "7", "url": "http://shop.test/", $more}""", ""))
        }
        assertContains("only POST can have a body", tasks.start("download", """{"task": "1", "book": "7", "url": "http://shop.test/"}""", "YWJj"))
        assertEquals("", tasks.start("download", """{"task": "1", "book": "7", "url": "http://shop.test/", "method": "GET", "headers": {}}""", ""))
        assertEquals(setOf("status", "bytes"), nextMessage()["value"]!!.jsonObject.keys)
        assertTrue(server.requests.single().body.isEmpty())
    }

    @Test
    fun badRequestsAreRefusedAtOnce() {
        assertContains("only addresses with http", tasks.start("fetch", """{"task": "1", "url": "file:///etc/hosts"}""", ""))
        assertContains("url is missing", tasks.start("fetch", """{"task": "1"}""", ""))
        assertContains("task is missing", tasks.start("fetch", """{"url": "http://shop.test/"}""", ""))
        assertContains("can't be set", tasks.fetch(1, more = """, "headers": {"Cookie": "a"}"""))
        assertContains("headers has to be", tasks.fetch(1, more = """, "headers": ["a"]"""))
        assertContains("GET or POST", tasks.fetch(1, more = """, "method": "TRACE""""))
        assertContains("there is no", tasks.start("other", """{"task": "1"}""", ""))
        assertContains("not valid", tasks.start("fetch", "[", ""))
        assertTrue(server.requests.isEmpty())
        assertEquals("", tasks.start("fetch", """{"task": "1", "url": "http://192.168.0.1/"}""", ""))
        assertContains("on the internet", nextError())
    }

    @Test
    fun anAnswerForTheScriptHasALimit() {
        val limit = 8 * 1024 * 1024
        assertEquals("", tasks.fetch(1, "/has?$limit"))
        assertTrue("value" in nextMessage())
        assertEquals(limit, tasks.takeBytes("1")!!.size)
        for ((id, path) in listOf(2 to "/has?${limit + 1}", 3 to "/says?${limit + 1}")) {
            assertEquals("", tasks.fetch(id, path))
            assertContains("more than 8 MB", nextError())
            assertNull(tasks.takeBytes("$id"))
        }
    }

    @Test
    fun aDownloadGoesStraightIntoTheBook() {
        assertEquals("", tasks.download(1, "/has?10000000"))
        assertEquals("""{"status":200,"bytes":10000000}""", nextMessage()["value"].toString())
        assertNull(tasks.takeBytes("1"))
        ticket.finish()
        assertEquals(10_000_000L, File(folder.root, "out").length())
    }

    @Test
    fun onlyABookGoesIntoTheBook() {
        assertEquals("", tasks.download(1, "/error"))
        assertEquals("""{"status":403,"bytes":0}""", nextMessage()["value"].toString())
        assertEquals("", tasks.download(2, "/says?${256L * 1024 * 1024 + 1}"))
        assertContains("bigger than 256 MB", nextError())
        assertEquals("", tasks.download(3, "/"))
        assertTrue("value" in nextMessage())
        assertEquals("", tasks.download(4, "/half"))
        assertContains("connection was lost", nextError())
        assertContains("could not be written", runCatching { ticket.finish() }.exceptionOrNull()!!.message!!)
    }

    @Test
    fun aTaskEndsWithItsCall() {
        work.isActionRunning = true
        assertEquals("", tasks.fetch(1, "/silent"))
        assertEquals("", tasks.download(2, "/silent"))
        work.isTicketOpen = false
        tasks.endUnneeded()
        // The action still goes on, and so does its request
        nextMessage().let {
            assertEquals("2", it["task"]!!.jsonPrimitive.content)
            assertContains("has ended", it["error"]!!.jsonPrimitive.content)
        }
        assertNull(messages.poll(200, TimeUnit.MILLISECONDS))
        work.isActionRunning = false
        tasks.endUnneeded()
        assertContains("has ended", nextError())
    }

    @Test
    fun whatNobodyTakesIsDropped() {
        assertEquals("", tasks.fetch(1))
        nextMessage()
        work.isTicketOpen = false
        tasks.endUnneeded()
        assertNull(tasks.takeBytes("1"))
    }

    @Test
    fun nothingGoesOnAfterTheEnd() {
        assertEquals("", tasks.fetch(1, "/silent"))
        tasks.close()
        assertContains("has ended", nextError())
        assertContains("has ended", tasks.fetch(2))
        assertNull(messages.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test
    fun requestsAreCounted() {
        for (id in 1..4) assertEquals("", tasks.fetch(id, "/silent"))
        assertContains("already is a task", tasks.fetch(1, "/silent"))
        assertContains("more than 4 requests at once", tasks.fetch(5))
        val others = tasks()
        for (id in 1..100) {
            assertEquals("", others.fetch(id))
            nextMessage()
            others.takeBytes("$id")
        }
        assertContains("too many requests", others.fetch(101))
        others.refill()
        assertEquals("", others.fetch(102))
        nextMessage()
    }

    @Test
    fun aKeyIsMadeInItsOwnTime() {
        assertEquals("", tasks.start("rsaKey", """{"task": "1", "bits": 1024}""", ""))
        val value = nextMessage()["value"]!!.jsonObject
        val private = Base64.decode(value["privateKeyDer"]!!.jsonPrimitive.content)
        val public = Base64.decode(value["publicKeyDer"]!!.jsonPrimitive.content)
        assertEquals("a", ExtensionToolkit.rsaDecrypt(private, ExtensionToolkit.rsaEncrypt(public, "a".toByteArray())).decodeToString())
        assertEquals("", tasks.start("rsaKey", """{"task": "2", "bits": 100000}""", ""))
        assertContains("a key can have", nextError())
    }

    private companion object {
        const val TICKET = "<a><url>http://Shop.Test/fulfil</url>other.books.test</a>"
    }
}
