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

import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.nio.file.Files
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** With a real certificate for "shop.test" that this test trusts, and a server on this computer. */
class NamedHandshakeTest {
    private val home = Files.createTempDirectory("ruina-tls").toFile()
    private val password = "secret".toCharArray()
    private val context: SSLContext by lazy {
        val file = File(home, "keys.p12")
        val keytool = File(System.getProperty("java.home"), "bin/keytool").path
        ProcessBuilder(
            keytool, "-genkeypair", "-keystore", file.path, "-storetype", "PKCS12", "-storepass", "secret", "-alias", "shop", "-keyalg", "EC",
            "-dname", "CN=shop.test", "-ext", "SAN=dns:shop.test", "-validity", "2"
        ).redirectErrorStream(true).start().also { it.inputStream.readBytes() }.waitFor()
        val keys = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, password) } }
        val trusted = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setCertificateEntry("shop", keys.getCertificate("shop"))
        }
        val own = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, password) }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trusted) }
        SSLContext.getInstance("TLS").apply { init(own.keyManagers, trust.trustManagers, null) }
    }
    private val server by lazy { context.serverSocketFactory.createServerSocket(0, 5, InetAddress.getLoopbackAddress()) as SSLServerSocket }

    @After
    fun end() {
        server.close()
        home.deleteRecursively()
    }

    private fun connectTo(host: String): String {
        thread(isDaemon = true) {
            try {
                server.accept().use { it.getOutputStream().write("hello".toByteArray()) }
            } catch (_: IOException) {
                // The other side has refused the certificate
            }
        }
        val socket = context.socketFactory.createSocket(Socket(server.inetAddress, server.localPort), host, 443, true) as SSLSocket
        return socket.use {
            NamedHandshake.shake(it, host)
            it.inputStream.readBytes().decodeToString()
        }
    }

    @Test
    fun theCertificateHasToBeForTheServer() {
        assertEquals("hello", connectTo("shop.test"))
        assertThrows(IOException::class.java) { connectTo("other.test") }
        assertThrows(IOException::class.java) { connectTo("93.184.216.34") }
    }
}
