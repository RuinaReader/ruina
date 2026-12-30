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
import java.net.InetAddress
import java.security.cert.X509Certificate
import java.util.zip.GZIPOutputStream
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionHttpTest {

    private fun assertRefused(reason: String, block: () -> Unit) {
        val message = assertThrows(ExtensionDataException::class.java, block).message.orEmpty()
        assertTrue("\"$message\" doesn't say \"$reason\"", reason in message)
    }

    private class Answer(val status: Int, val headers: Map<String, String>, val url: String, val body: ByteArray)

    private fun ExtensionHttp.get(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String = "", timeout: Long = 20_000) =
        runBlocking {
            send(ExtensionRequest.of(url, method, headers, body.toByteArray()), timeout, checkHost = {}) { Answer(it.status, it.headers, it.url, it.body.readBytes()) }
        }

    private fun answer(body: String, vararg headers: String, status: String = "200 OK") =
        "HTTP/1.1 $status\r\n${headers.joinToString("") { "$it\r\n" }}\r\n$body".toByteArray()

    private fun redirect(location: String, status: Int = 302) = answer("", "Location: $location", status = "$status Found")

    @Test
    fun addressesAreReadInOneWay() {
        val urls = mapOf(
            "http://Example.org" to "http://example.org/",
            " https://example.org:443/a/../b/./c?x=1#y " to "https://example.org/b/c?x=1",
            "http://example.org:8080?x" to "http://example.org:8080/?x",
            "http://example.org/a b/ü?q=\"<>" to "http://example.org/a%20b/%C3%BC?q=%22%3C%3E",
            "http://example.org/%2e%41" to "http://example.org/%2e%41",
            "http://example.org/a\r\nHost: evil" to "http://example.org/a%0D%0AHost:%20evil",
            "http://example.org/../../a/.." to "http://example.org/",
            "HTTP://[2606:4700::1111]:81/" to "http://[2606:4700::1111]:81/"
        )
        for ((text, expected) in urls) assertEquals(expected, ExtensionUrl.parse(text).toString())
        for (text in listOf("", "example.org", "ftp://example.org/", "file:///etc/hosts", "javascript:1", "content://a/b", "http:/example.org", "//example.org")) {
            assertRefused("only addresses with http or https") { ExtensionUrl.parse(text) }
        }
        val badHosts = listOf(
            "http://", "http:///a", "http://user@example.org/", "http://user:pass@example.org/", "http://example.org\\@evil.org/",
            "http://exa mple.org/", "http://bücher.de/", "http://example.org:/", "http://example.org:x/", "http://[::1", "http://[fe80::1%25eth0]/"
        )
        for (text in badHosts) assertRefused("no host") { ExtensionUrl.parse(text) }
        for (port in listOf("0", "65536", "99999")) assertRefused("no port") { ExtensionUrl.parse("http://example.org:$port/") }
        assertRefused("too long") { ExtensionUrl.parse("http://example.org/" + "a".repeat(8000)) }
    }

    @Test
    fun redirectsAreRelativeToWhereTheyComeFrom() {
        val base = ExtensionUrl.parse("https://example.org:8443/a/b?c")
        val locations = mapOf(
            "x" to "https://example.org:8443/a/x",
            "../x?y" to "https://example.org:8443/x?y",
            "/x" to "https://example.org:8443/x",
            "//other.org/x" to "https://other.org/x",
            "http://other.org" to "http://other.org/",
            "?d" to "https://example.org:8443/a/b?d",
            "#e" to "https://example.org:8443/a/b?c"
        )
        for ((location, expected) in locations) assertEquals(expected, base.resolve(location).toString())
        for (location in listOf("file:///etc/hosts", "javascript:1", "http:x")) assertThrows(ExtensionDataException::class.java) { base.resolve(location) }
    }

    @Test
    fun theNetworkOfTheUserIsClosed() {
        val closed = listOf(
            "127.0.0.1", "127.255.0.1", "0.0.0.0", "0.1.2.3", "10.0.0.1", "10.255.255.255", "172.16.0.1", "172.31.255.255", "192.168.0.1",
            "192.168.255.255", "169.254.169.254", "100.64.0.1", "100.127.255.255", "192.0.0.1", "198.18.0.1", "198.19.255.255", "224.0.0.1",
            "239.255.255.250", "240.0.0.1", "255.255.255.255",
            "::", "::1", "fe80::1", "febf::1", "fec0::1", "fc00::1", "fdff::1", "ff02::1", "ff0e::1", "::ffff:127.0.0.1", "::ffff:192.168.1.1",
            "::127.0.0.1", "::7f00:1", "64:ff9b::192.168.1.1", "64:ff9b::7f00:1", "64:ff9b:1::1", "2002:c0a8:0101::1", "2001::1", "2001:db8::1", "3fff::1", "100::1"
        )
        for (address in closed) assertFalse(address, ExtensionAddresses.isPublic(InetAddress.getByName(address)))
        val open = listOf(
            "1.1.1.1", "8.8.8.8", "9.255.255.255", "11.0.0.0", "172.15.255.255", "172.32.0.0", "192.167.255.255", "192.169.0.0", "169.253.0.1",
            "169.255.0.1", "100.63.255.255", "100.128.0.0", "126.0.0.1", "128.0.0.1", "223.255.255.255",
            "2606:4700:4700::1111", "2001:4860:4860::8888", "2a00:1450::1", "64:ff9b::8.8.8.8"
        )
        for (address in open) assertTrue(address, ExtensionAddresses.isPublic(InetAddress.getByName(address)))
        // This form is only kept when it is made of its bytes
        val mapped = ByteArray(10) + byteArrayOf(-1, -1, 10, 0, 0, 1)
        assertFalse(ExtensionAddresses.isPublic(InetAddress.getByAddress(mapped)))
    }

    @Test
    fun noConnectionIsMadeToAClosedAddress() {
        val names = mapOf(
            "router.test" to listOf("192.168.1.1"),
            // One good address doesn't help
            "mixed.test" to listOf("93.184.216.34", "10.0.0.1"),
            "six.test" to listOf("fd00::1")
        )
        ExtensionTestServer(names = names) { answer("secret") }.use { server ->
            val hosts = listOf("router.test", "mixed.test", "six.test", "nowhere.test", "127.0.0.1", "[::1]", "[::ffff:127.0.0.1]", "0.0.0.0", "169.254.169.254")
            for (host in hosts) assertRefused("there is no server \"$host\" on the internet") { server.http.get("http://$host/") }
            assertTrue(server.targets.isEmpty())
        }
    }

    @Test
    fun aRedirectCanNotLeadIntoTheNetworkOfTheUser() {
        val names = mapOf("shop.test" to listOf("93.184.216.34"), "router.test" to listOf("192.168.1.1"))
        ExtensionTestServer(names = names) { redirect(it.path.substringAfter("?")) }.use { server ->
            for (location in listOf("http://127.0.0.1:631/", "http://router.test/reboot", "//[::1]/", "https://10.0.0.1/", "http://169.254.169.254/latest")) {
                assertRefused("on the internet") { server.http.get("http://shop.test/?$location") }
            }
            assertRefused("only addresses with http") { server.http.get("http://shop.test/?file:///etc/hosts") }
            assertEquals(setOf("93.184.216.34"), server.targets.map { it.address.hostAddress }.toSet())
            assertEquals(6, server.requests.size)
        }
    }

    @Test
    fun aNameIsOnlyLookedUpOnce() {
        var count = 0
        ExtensionTestServer { answer("hello") }.use { server ->
            // The second answer would lead into the home of the user
            val http = ExtensionHttp({ listOf(InetAddress.getByName(if (count++ == 0) "93.184.216.34" else "192.168.1.1")) }, server::socket, handshake = { _, _ -> error("not secure") })
            assertEquals("hello", http.get("http://rebind.test/").body.decodeToString())
            assertEquals(1, count)
            assertEquals("93.184.216.34", server.targets.single().address.hostAddress)
            // It is checked anew for each request
            assertRefused("on the internet") { http.get("http://rebind.test/") }
        }
    }

    @Test
    fun aRequestSaysNothingAboutTheUser() {
        ExtensionTestServer { answer("ok") }.use { server ->
            server.http.get("http://shop.test:8080/a?b", "POST", mapOf("Content-Type" to "text/xml"), "<a/>")
            val request = server.requests.single()
            assertEquals("POST /a?b HTTP/1.1", request.line)
            assertEquals("<a/>", request.body.decodeToString())
            assertEquals(
                mapOf(
                    "Host" to "shop.test:8080", "User-Agent" to "Mozilla/5.0 (compatible)", "Accept" to "*/*", "Accept-Encoding" to "identity",
                    "Connection" to "close", "Content-Length" to "4", "Content-Type" to "text/xml"
                ),
                request.headers
            )
            server.http.get("http://shop.test/", headers = mapOf("user-agent" to "mine"))
            assertEquals("mine", server.requests.last().headers["user-agent"])
            assertNull(server.requests.last().headers["User-Agent"])
        }
    }

    @Test
    fun someHeadersBelongToTheApp() {
        fun with(name: String, value: String = "x") = ExtensionRequest.of("http://a.org", "GET", mapOf(name to value), ByteArray(0))
        val closed = listOf("Host", "content-length", "Cookie", "COOKIE", "Proxy-Authorization", "proxy-connection", "Transfer-Encoding", "Connection", "Upgrade", "Expect")
        for (name in closed) assertRefused("can't be set") { with(name) }
        for (name in listOf("", "a b", "a:b", "a\r\nHost", "ü", "Host ", " Cookie")) assertRefused("name of a header") { with(name) }
        for (value in listOf("a\r\nHost: evil", "a\nb", "ü", "\u0000")) assertRefused("ASCII") { with("x-a", value) }
        assertRefused("two of header") { ExtensionRequest.of("http://a.org", "GET", mapOf("X-A" to "1", "x-a" to "2"), ByteArray(0)) }
        assertRefused("too many") { with("x-a", "x".repeat(20_000)) }
        assertRefused("GET or POST") { ExtensionRequest.of("http://a.org", "PUT", emptyMap(), ByteArray(0)) }
        assertRefused("only POST") { ExtensionRequest.of("http://a.org", "GET", emptyMap(), ByteArray(1)) }
        assertRefused("more than 8 MB") { ExtensionRequest.of("http://a.org", "POST", emptyMap(), ByteArray(8 * 1024 * 1024 + 1)) }
        with("Authorization", "Bearer x")
    }

    @Test
    fun redirectsAreFollowedAsBrowsersDo() {
        ExtensionTestServer {
            when (it.path) {
                "/303" -> redirect("/end", 303)
                "/307" -> redirect("/end", 307)
                "/other" -> redirect("http://books.test/end", 307)
                "/round" -> redirect("/round")
                "/1", "/2", "/3", "/4", "/5" -> redirect("/${it.path.last().digitToInt() - 1}")
                "/bare" -> answer("no location", status = "302 Found")
                else -> answer("end")
            }
        }.use { server ->
            val headers = mapOf("Content-Type" to "text/xml", "Authorization" to "Bearer x")
            val answer = server.http.get("http://shop.test/303", "POST", headers, "body")
            assertEquals("http://shop.test/end", answer.url)
            server.requests.last().let {
                assertEquals("GET /end HTTP/1.1", it.line)
                assertNull(it.headers["Content-Type"])
                assertEquals("Bearer x", it.headers["Authorization"])
            }
            server.http.get("http://shop.test/307", "POST", headers, "body")
            assertEquals("body", server.requests.last().body.decodeToString())
            server.http.get("http://shop.test/other", "POST", headers, "body")
            assertNull(server.requests.last().headers["Authorization"])
            assertEquals("books.test", server.requests.last().headers["Host"])
            assertEquals(200, server.http.get("http://shop.test/5").status)
            assertEquals(302, server.http.get("http://shop.test/bare").status)
            server.requests.clear()
            assertRefused("from one address to the next") { server.http.get("http://shop.test/round") }
            assertEquals(6, server.requests.size)
        }
        val secure = ExtensionRequest.of("https://shop.test/", "GET", emptyMap(), ByteArray(0))
        assertRefused("from https to http") { secure.redirected(301, "http://shop.test/") }
        assertEquals("https://b.test/", secure.redirected(301, "https://b.test")!!.url.toString())
        assertNull(secure.redirected(200, "https://b.test"))
    }

    @Test
    fun bodiesComeInAllForms() {
        val zipped = ByteArrayOutputStream().also { bytes -> GZIPOutputStream(bytes).use { it.write("hello".toByteArray()) } }.toByteArray()
        ExtensionTestServer {
            when (it.path) {
                "/length" -> answer("hello and more", "Content-Length: 5")
                "/chunked" -> answer("3;x=y\r\nhel\r\n2\r\nlo\r\n0\r\nTrailer: x\r\n\r\n", "Transfer-Encoding: chunked", "Content-Length: 99")
                "/gzip" -> answer("", "Content-Encoding: gzip", "Content-Length: ${zipped.size}") + zipped
                "/continue" -> "HTTP/1.1 100 Continue\r\n\r\n".toByteArray() + answer("hello")
                else -> answer("hello", "X-A: 1", "x-a: 2")
            }
        }.use { server ->
            for (path in listOf("length", "chunked", "gzip", "continue", "")) assertArrayEquals(path, "hello".toByteArray(), server.http.get("http://shop.test/$path").body)
            assertEquals(mapOf("x-a" to "1, 2"), server.http.get("http://shop.test/").headers)
            assertNull(server.http.get("http://shop.test/gzip").headers["content-encoding"])
        }
    }

    @Test
    fun aBodyThatBreaksOffIsAnError() {
        val answers = listOf(
            answer("hel", "Content-Length: 5"), answer("5\r\nhel", "Transfer-Encoding: chunked"), answer("3\r\nhel\r\n", "Transfer-Encoding: chunked"),
            answer("3\r\nhello\r\n0\r\n\r\n", "Transfer-Encoding: chunked"), answer("-1\r\n", "Transfer-Encoding: chunked"), answer("x", "Content-Length: -1"),
            answer("x", "Content-Length: 1", "Content-Length: 2"), "HTTP/1.1 200 OK\r\nA: b".toByteArray(), "SSH-2.0\r\n\r\n".toByteArray(), ByteArray(0),
            "HTTP/1.1 200 OK\r\nA: ${"b".repeat(70_000)}\r\n\r\n".toByteArray()
        )
        ExtensionTestServer { answers[it.path.drop(1).toInt()] }.use { server ->
            for (i in answers.indices) assertRefused("connection was lost") { server.http.get("http://shop.test/$i") }
        }
    }

    @Test
    fun aServerCanNotHoldUpARequest() {
        ExtensionTestServer { null }.use { server ->
            assertRefused("takes too long") { server.http.get("http://shop.test/", timeout = 300) }
        }
    }

    @Test
    fun certificatesAreChecked() {
        val everybody = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        val careless = SSLContext.getInstance("TLS").apply { init(null, arrayOf(everybody), null) }.socketFactory
        ExtensionTestServer(isSecure = true) { answer("hello") }.use { server ->
            val url = "https://shop.test/"
            // The certificate is one that nobody has signed
            assertRefused("no secure connection") { server.http.get(url) }
            assertRefused("no secure connection") { ExtensionHttp(server::lookUp, server::socket, { careless }, VerifiedHandshake { _, _ -> false }).get(url) }
            assertTrue(server.requests.isEmpty())
            var checked = ""
            val http = ExtensionHttp(server::lookUp, server::socket, { careless }, VerifiedHandshake { host, _ -> true.also { checked = host } })
            assertEquals("hello", http.get(url).body.decodeToString())
            assertEquals("shop.test", checked)
            assertEquals(443, server.targets.last().port)
        }
    }
}
