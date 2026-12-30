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

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** The address of something on the web. It is taken apart only here, so what is checked is also what is used. */
class ExtensionUrl private constructor(val isSecure: Boolean, val host: String, val port: Int, val target: String) {
    /** The host as the server wants to hear it. */
    val authority: String get() = if (port == defaultPort(isSecure)) host else "$host:$port"

    override fun toString() = "${if (isSecure) "https" else "http"}://$authority$target"

    fun hasSameOrigin(other: ExtensionUrl) = isSecure == other.isSecure && host == other.host && port == other.port

    /** @param location what a server says about where to go from here. */
    fun resolve(location: String): ExtensionUrl {
        val text = location.trim().substringBefore('#')
        val path = target.substringBefore('?')
        return parse(
            when {
                SCHEME.containsMatchIn(text) -> text
                text.startsWith("//") -> (if (isSecure) "https:" else "http:") + text
                text.startsWith('/') -> origin + text
                text.startsWith('?') -> origin + path + text
                text.isEmpty() -> origin + target
                else -> origin + path.substringBeforeLast('/') + "/" + text
            }
        )
    }

    private val origin get() = "${if (isSecure) "https" else "http"}://$authority"

    companion object {
        private const val MAX_LENGTH = 8000
        private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
        private val PARTS = Regex("^(https?)://([^/?#]*)([^?#]*)(\\?[^#]*)?(#.*)?$", RegexOption.IGNORE_CASE)
        private val AUTHORITY = Regex("^([A-Za-z0-9_](?:[A-Za-z0-9_.-]{0,252})|\\[[0-9A-Fa-f:.]{2,45}])(?::([0-9]{1,5}))?$")

        private fun defaultPort(isSecure: Boolean) = if (isSecure) 443 else 80

        /** @throws ExtensionDataException if it isn't the address of something on the web. */
        fun parse(text: String): ExtensionUrl {
            if (text.length > MAX_LENGTH) throw ExtensionDataException("the address is too long")
            val parts = PARTS.matchEntire(encode(text.trim())) ?: throw ExtensionDataException("only addresses with http or https can be used")
            val (scheme, authority, path, query) = parts.destructured
            // A name and a password before the host don't match either
            val host = AUTHORITY.matchEntire(authority) ?: throw ExtensionDataException("the address has no host that can be used")
            val isSecure = scheme.equals("https", ignoreCase = true)
            val port = host.groupValues[2].let { if (it.isEmpty()) defaultPort(isSecure) else it.toInt() }
            if (port !in 1..65535) throw ExtensionDataException("the address has no port that can be used")
            return ExtensionUrl(isSecure, host.groupValues[1].lowercase(Locale.ROOT), port, withoutDots(path) + query)
        }

        /** Servers and tickets aren't careful with these. Nothing that ends a line can stay as it is. */
        private fun encode(text: String): String {
            if (text.none(::isEncoded)) return text
            val result = StringBuilder()
            for (byte in text.toByteArray()) {
                val char = (byte.toInt() and 0xFF).toChar()
                if (isEncoded(char)) result.append('%').append("%02X".format(Locale.ROOT, char.code)) else result.append(char)
            }
            return result.toString()
        }

        private fun isEncoded(char: Char) = char <= ' ' || char >= '\u007F' || char in "\"<>\\^`{|}"

        private fun withoutDots(path: String): String {
            if (path.isEmpty()) return "/"
            val parts = path.split('/').drop(1)
            val kept = ArrayList<String>()
            for (part in parts) {
                when (part) {
                    "." -> Unit
                    ".." -> kept.removeLastOrNull()
                    else -> kept += part
                }
            }
            if (parts.last() == "." || parts.last() == "..") kept += ""
            return "/" + kept.joinToString("/")
        }
    }
}

/** Tells the internet from the network of the user, which no extension has anything to do with. */
internal object ExtensionAddresses {
    /** What isn't on the internet, or has a purpose of its own there. */
    private val CLOSED_V4 = listOf(
        "0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8", "169.254.0.0/16", "172.16.0.0/12", "192.0.0.0/24", "192.0.2.0/24",
        "192.88.99.0/24", "192.168.0.0/16", "198.18.0.0/15", "198.51.100.0/24", "203.0.113.0/24", "224.0.0.0/4", "240.0.0.0/4"
    ).map { range ->
        val (start, bits) = range.split('/')
        val mask = -1 shl (32 - bits.toInt())
        start.split('.').fold(0) { all, part -> (all shl 8) or part.toInt() } to mask
    }

    fun isPublic(address: InetAddress): Boolean {
        val bytes = address.address
        return if (bytes.size == 4) isPublicV4(bytes, 0) else isPublicV6(bytes)
    }

    private fun isPublicV4(bytes: ByteArray, start: Int): Boolean {
        val value = (start until start + 4).fold(0) { all, i -> (all shl 8) or (bytes[i].toInt() and 0xFF) }
        return CLOSED_V4.none { (range, mask) -> value and mask == range }
    }

    private fun isPublicV6(bytes: ByteArray): Boolean {
        fun part(i: Int) = ((bytes[2 * i].toInt() and 0xFF) shl 8) or (bytes[2 * i + 1].toInt() and 0xFF)
        // Two forms stand for an address of IPv4: that of networks with only IPv6, and that of systems
        val isTranslated = part(0) == 0x64 && part(1) == 0xFF9B && (2..5).all { part(it) == 0 }
        val isMapped = (0..4).all { part(it) == 0 } && part(5) == 0xFFFF
        if (isTranslated || isMapped) return isPublicV4(bytes, 12)
        return when {
            // Loopback, link-local, unique-local, multicast and all that isn't given out
            part(0) !in 0x2000..0x3FFF -> false
            // Tunnels that hide another address, and special purposes
            part(0) == 0x2001 && part(1) < 0x200 -> false
            part(0) == 0x2002 -> false
            // Examples in documents
            part(0) == 0x2001 && part(1) == 0xDB8 -> false
            part(0) == 0x3FFF && part(1) < 0x1000 -> false
            else -> true
        }
    }
}

/** What a script wants to have sent. */
class ExtensionRequest private constructor(
    val url: ExtensionUrl,
    val method: String,
    val headers: Map<String, String>,
    val body: ByteArray
) {
    /** @return where to go next, or null if [status] is an answer in itself. */
    fun redirected(status: Int, location: String?): ExtensionRequest? {
        if (location == null || status !in setOf(301, 302, 303, 307, 308)) return null
        val next = url.resolve(location)
        if (url.isSecure && !next.isSecure) throw ExtensionDataException("the server leads from https to http")
        // As browsers do it
        val losesBody = method == "POST" && status != 307 && status != 308
        val kept = headers.filterKeys { name ->
            (!losesBody || !name.startsWith("content-", ignoreCase = true)) &&
                (url.hasSameOrigin(next) || !name.equals("authorization", ignoreCase = true))
        }
        return ExtensionRequest(next, if (losesBody) "GET" else method, kept, if (losesBody) ByteArray(0) else body)
    }

    companion object {
        /** The most that is sent, and the most that a script gets back. */
        const val MAX_BYTES = 8 * 1024 * 1024
        private const val MAX_HEADERS = 50
        private const val MAX_HEADERS_LENGTH = 16 * 1024
        private val NAME = Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]{1,100}")

        /** They say who the user is, or how the message is sent, which isn't for a script to decide. */
        private val CLOSED = setOf(
            "host", "content-length", "cookie", "cookie2", "connection", "keep-alive", "transfer-encoding", "te", "trailer", "upgrade",
            "expect", "accept-encoding"
        )

        /** @throws ExtensionDataException if it can't be sent like that. */
        fun of(url: String, method: String, headers: Map<String, String>, body: ByteArray): ExtensionRequest {
            if (method != "GET" && method != "POST") throw ExtensionDataException("the method has to be GET or POST")
            if (method == "GET" && body.isNotEmpty()) throw ExtensionDataException("only POST can have a body")
            if (body.size > MAX_BYTES) throw ExtensionDataException("the body can't have more than ${MAX_BYTES / 1024 / 1024} MB")
            checkHeaders(headers)
            return ExtensionRequest(ExtensionUrl.parse(url), method, headers, body)
        }

        private fun checkHeaders(headers: Map<String, String>) {
            if (headers.size > MAX_HEADERS || headers.entries.sumOf { it.key.length + it.value.length } > MAX_HEADERS_LENGTH) {
                throw ExtensionDataException("there are too many headers")
            }
            val names = HashSet<String>()
            for ((name, value) in headers) {
                if (!NAME.matches(name)) throw ExtensionDataException("\"${name.take(50)}\" can't be the name of a header")
                val lower = name.lowercase(Locale.ROOT)
                if (lower in CLOSED || lower.startsWith("proxy-")) throw ExtensionDataException("the header \"$lower\" can't be set")
                if (!names.add(lower)) throw ExtensionDataException("there are two of header \"$lower\"")
                if (value.any { it != '\t' && it !in ' '..'~' }) throw ExtensionDataException("the header \"$lower\" can only have ASCII characters in one line")
            }
        }
    }
}

/** What a server answers. */
class ExtensionResponse(
    val status: Int,
    /** With names in lower case. */
    val headers: Map<String, String>,
    /** Where the answer has come from in the end. */
    val url: String,
    /** The length of [body], if the server says it. */
    val length: Long?,
    val body: InputStream
)

/**
 * Begins a connection and checks the certificate, also for whom it is: Java leaves that out if nobody asks for it. How to
 * ask differs, as Android only has the way of newer Javas since version 7, and Java refuses everything in the old way.
 */
fun interface TlsHandshake {
    /** @throws java.io.IOException if the server isn't [host] */
    fun shake(socket: SSLSocket, host: String)
}

/** The old way. */
class VerifiedHandshake(private val verifier: HostnameVerifier) : TlsHandshake {
    override fun shake(socket: SSLSocket, host: String) {
        socket.startHandshake()
        if (!verifier.verify(host, socket.session)) throw SSLException("the certificate is for another server")
    }
}

/**
 * Makes requests for extensions. Their addresses come out of files that nobody has checked, so this only goes to the
 * internet and never into the network of the user, whatever a name or a server says.
 *
 * It speaks HTTP itself, because what Android has for that looks names up again when it connects, and the answer may
 * have changed since the check. It also has nothing that could be sent by accident: no cookies, no accounts, no cache.
 */
class ExtensionHttp(
    private val lookUp: (host: String) -> List<InetAddress> = { InetAddress.getAllByName(it).asList() },
    private val createSocket: () -> Socket = { Socket(Proxy.NO_PROXY) },
    private val tls: () -> SSLSocketFactory = { SSLSocketFactory.getDefault() as SSLSocketFactory },
    private val handshake: TlsHandshake
) {
    /** The connection of a request, so that it can be cut off from another thread. */
    private class Line {
        private var socket: Socket? = null

        @Volatile
        private var isCut = false

        @Synchronized
        fun use(next: Socket) {
            closeSocket()
            socket = next
            if (isCut) {
                closeSocket()
                throw IOException("the request has been cancelled")
            }
        }

        fun cut() {
            isCut = true
            closeSocket()
        }

        @Synchronized
        private fun closeSocket() {
            try {
                socket?.close()
            } catch (_: IOException) {
                // It is of no use any more
            }
            socket = null
        }
    }

    /**
     * Sends a request and follows where the server leads. When the caller is cancelled, the connection is cut.
     *
     * @param timeout in milliseconds for all of it, or null if only the caller sets an end.
     * @param checkHost throws an [ExtensionDataException] if the host may not be contacted. It is called for the first one
     *   and for each that a server leads to, before anything is done with it.
     * @param read gets the answer, on a thread that may wait.
     * @throws ExtensionDataException if there is no answer.
     */
    suspend fun <T : Any> send(request: ExtensionRequest, timeout: Long?, checkHost: (host: String) -> Unit, read: (ExtensionResponse) -> T): T {
        val line = Line()
        // A thread that waits for the network can't be stopped, so nobody waits for that thread
        suspend fun run() = runDetached(onCancel = line::cut) {
            try {
                follow(request, line, checkHost, read)
            } finally {
                line.cut()
            }
        }
        if (timeout == null) return run()
        return withTimeoutOrNull(timeout) { run() } ?: throw ExtensionDataException(TOO_SLOW)
    }

    private fun <T> follow(first: ExtensionRequest, line: Line, checkHost: (String) -> Unit, read: (ExtensionResponse) -> T): T = try {
        var request = first
        repeat(MAX_REDIRECTS + 1) {
            checkHost(request.url.host)
            val response = exchange(request, line)
            request = request.redirected(response.status, response.headers["location"]) ?: return read(response)
        }
        throw ExtensionDataException("the server leads from one address to the next")
    } catch (e: SocketTimeoutException) {
        throw ExtensionDataException(TOO_SLOW, e)
    } catch (e: SSLException) {
        throw ExtensionDataException("there is no secure connection to the server", e)
    } catch (e: IOException) {
        throw ExtensionDataException("the server can't be reached, or the connection was lost", e)
    } catch (e: SecurityException) {
        throw ExtensionDataException("the app has no access to the internet", e)
    }

    private fun exchange(request: ExtensionRequest, line: Line): ExtensionResponse {
        val url = request.url
        val socket = connect(url, line)
        val head = StringBuilder("${request.method} ${url.target} HTTP/1.1\r\nHost: ${url.authority}\r\n")
        if (request.headers.keys.none { it.equals("user-agent", ignoreCase = true) }) head.append("User-Agent: $USER_AGENT\r\n")
        if (request.headers.keys.none { it.equals("accept", ignoreCase = true) }) head.append("Accept: */*\r\n")
        head.append("Accept-Encoding: identity\r\nConnection: close\r\n")
        if (request.method == "POST") head.append("Content-Length: ${request.body.size}\r\n")
        for ((name, value) in request.headers) head.append("$name: $value\r\n")
        head.append("\r\n")
        socket.getOutputStream().run {
            write(head.toString().toByteArray(Charsets.ISO_8859_1) + request.body)
            flush()
        }
        return readResponse(url, BufferedInputStream(socket.getInputStream(), 64 * 1024))
    }

    private fun connect(url: ExtensionUrl, line: Line): Socket {
        val addresses = publicAddresses(url.host)
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(CONNECT_TIMEOUT)
        var failure: IOException? = null
        for (address in addresses) {
            val left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime())
            if (left <= 0) break
            val socket = createSocket()
            line.use(socket)
            try {
                // To the address that was checked: the name isn't looked up again
                socket.connect(InetSocketAddress(address, url.port), left.toInt())
            } catch (e: IOException) {
                failure = e
                continue
            }
            socket.soTimeout = READ_TIMEOUT
            return if (url.isSecure) secure(socket, url) else socket
        }
        throw failure ?: SocketTimeoutException()
    }

    /** All have to be public. A name that also leads elsewhere is not one of an honest server. */
    private fun publicAddresses(host: String): List<InetAddress> {
        val addresses = try {
            lookUp(host.removeSurrounding("[", "]"))
        } catch (_: UnknownHostException) {
            emptyList()
        }
        // The same answer for both, or a script could find out which names there are at the user's home
        if (addresses.isEmpty() || !addresses.all(ExtensionAddresses::isPublic)) throw ExtensionDataException("there is no server \"$host\" on the internet")
        return addresses.take(MAX_ADDRESSES)
    }

    private fun secure(socket: Socket, url: ExtensionUrl): Socket {
        val host = url.host.removeSurrounding("[", "]")
        val secured = tls().createSocket(socket, host, url.port, true) as SSLSocket
        handshake.shake(secured, host)
        return secured
    }

    private fun readResponse(url: ExtensionUrl, input: InputStream): ExtensionResponse {
        val lines = LineReader(input, MAX_HEAD_LENGTH)
        var status: Int
        var headers: LinkedHashMap<String, String>
        do {
            status = STATUS.matchEntire(lines.next())?.groupValues?.get(1)?.toInt() ?: throw IOException("this is not HTTP")
            headers = LinkedHashMap()
            while (true) {
                val text = lines.next()
                if (text.isEmpty()) break
                val name = text.substringBefore(':', "").trim().lowercase(Locale.ROOT)
                if (name.isEmpty()) continue
                val value = text.substringAfter(':').trim()
                headers[name] = headers[name]?.let { "$it, $value" } ?: value
            }
            // Those before 200 come ahead of the answer
        } while (status in 100..199)

        val encoding = headers["transfer-encoding"]?.lowercase(Locale.ROOT) ?: "identity"
        val size = headers["content-length"]
        var length: Long? = null
        var body = when {
            status == 204 || status == 304 -> ByteArrayInputStream(ByteArray(0)).also { length = 0 }
            encoding == "chunked" -> ChunkedBody(input)
            encoding != "identity" -> throw IOException("transfer encoding \"$encoding\"")
            size != null -> {
                // Some servers say it twice
                length = size.split(',').map { it.trim().toLongOrNull()?.takeIf { count -> count >= 0 } }.distinct().singleOrNull() ?: throw IOException("the length is not valid")
                SizedBody(input, length)
            }
            else -> input
        }
        // It wasn't asked for, but some servers do it anyway
        if (headers["content-encoding"]?.lowercase(Locale.ROOT) in setOf("gzip", "x-gzip") && length != 0L) {
            body = GZIPInputStream(body)
            length = null
            headers -= "content-encoding"
            headers -= "content-length"
        }
        return ExtensionResponse(status, headers, url.toString(), length, body)
    }

    private class LineReader(private val input: InputStream, private var left: Int) {
        fun next(): String {
            val text = StringBuilder()
            while (true) {
                if (--left < 0) throw IOException("a line is too long")
                when (val byte = input.read()) {
                    -1 -> throw EOFException()
                    '\n'.code -> return text.removeSuffix("\r").toString()
                    else -> text.append(byte.toChar())
                }
            }
        }
    }

    /** A body with a known length. An end before that is an error, and not a short book. */
    private class SizedBody(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int = readOne()

        override fun read(data: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (left == 0L) return -1
            val count = input.read(data, offset, minOf(length.toLong(), left).toInt())
            if (count < 0) throw EOFException()
            left -= count
            return count
        }
    }

    /** A body in parts, each with its length before it. */
    private class ChunkedBody(private val input: InputStream) : InputStream() {
        private var left = 0L
        private var isFirst = true
        private var isDone = false

        override fun read(): Int = readOne()

        override fun read(data: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (left == 0L && !isDone) startPart()
            if (isDone) return -1
            val count = input.read(data, offset, minOf(length.toLong(), left).toInt())
            if (count < 0) throw EOFException()
            left -= count
            return count
        }

        private fun startPart() {
            val lines = LineReader(input, 1000)
            if (!isFirst && lines.next().isNotEmpty()) throw IOException("a part of the body has the wrong length")
            isFirst = false
            val size = lines.next().substringBefore(';').trim()
            if (!SIZE.matches(size)) throw IOException("a part of the body has no length")
            left = size.toLong(16)
            // What may follow the last part is of no interest
            isDone = left == 0L
        }

        private companion object {
            val SIZE = Regex("[0-9A-Fa-f]{1,15}")
        }
    }

    internal companion object {
        /** It says nothing about the app or the user. */
        const val USER_AGENT = "Mozilla/5.0 (compatible)"
        const val MAX_REDIRECTS = 5
        private const val MAX_ADDRESSES = 8
        private const val CONNECT_TIMEOUT = 30_000L

        /** The longest silence of a server. */
        private const val READ_TIMEOUT = 120_000
        private const val MAX_HEAD_LENGTH = 64 * 1024
        private const val TOO_SLOW = "the server takes too long"
        private val STATUS = Regex("HTTP/1\\.[01] ([1-5][0-9]{2})(?: .*)?")

        private fun InputStream.readOne(): Int {
            val data = ByteArray(1)
            return if (read(data, 0, 1) < 0) -1 else data[0].toInt() and 0xFF
        }
    }
}

/** Runs [block] on a thread that may wait. A caller that is cancelled goes on at once, and what comes of it is lost. */
internal suspend fun <T> runDetached(onCancel: () -> Unit = {}, block: () -> T): T = suspendCancellableCoroutine { continuation ->
    val threads = Dispatchers.IO.asExecutor()
    // Not on the thread that cancels, which can be the main thread
    continuation.invokeOnCancellation { threads.execute(onCancel) }
    threads.execute { continuation.resumeWith(runCatching(block)) }
}
