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

package org.eu.nl.syu.yareader.desktop.platform

import java.io.File
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.eu.nl.syu.yareader.desktop.OtherProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout

class SingleInstanceTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val timeout: Timeout = Timeout(30, TimeUnit.SECONDS)

    private lateinit var state: File

    @Before
    fun chooseFolder() {
        state = File(folder.root, "state")
    }

    private fun start(vararg files: File, state: File = this.state, runtime: File? = null, patience: Duration = 5.seconds) =
        SingleInstance.start(state, runtime, files.toList(), patience)

    private fun startFirst(state: File = this.state, runtime: File? = null) =
        (start(state = state, runtime = runtime, patience = Duration.ZERO) as SingleInstance.Result.Started).instance

    @Test
    fun `a second program hands over its files and ends`() {
        startFirst().use { first ->
            val opened = LinkedBlockingQueue<List<File>>()
            first.onOpen(opened::add)
            val other = File(folder.root, "other folder").apply { mkdirs() }
            OtherProgram(StartInstance, state.path, "Война.epub", "/b.fb2", folder = other).use { second ->
                assertEquals(listOf("HandedOver"), second.readAll())
                assertEquals(0, second.waitForStatus())
            }
            assertEquals(listOf(File(other, "Война.epub"), File("/b.fb2")), opened.take())
            start()
            assertEquals(emptyList<File>(), opened.take())
        }
    }

    @Test
    fun `of many programs that start together, one gets the lock`() {
        val programs = List(4) { OtherProgram(StartInstance, state.path, "$it.epub") }
        try {
            assertEquals(listOf("HandedOver", "HandedOver", "HandedOver", "Started"), programs.map { it.readLine() }.sortedBy { it })
        } finally {
            programs.forEach { it.close() }
        }
    }

    @Test
    fun `the lock of a program that was killed is free`() {
        OtherProgram(StartInstance, state.path).use {
            assertEquals("Started", it.readLine())
            it.kill()
        }
        assertTrue(File(state, "instance/lock").exists())
        assertTrue(File(state, "instance/socket").exists())
        startFirst().use { first ->
            assertTrue(first.isReachable)
            assertEquals(SingleInstance.Result.HandedOver, start())
        }
    }

    @Test
    fun `files that come before the app is ready are not lost`() {
        startFirst().use { first ->
            start(File("/a.epub"))
            start(File("/b.epub"))
            val opened = ArrayList<List<File>>()
            first.onOpen(opened::add)
            assertEquals(listOf(listOf(File("/a.epub")), listOf(File("/b.epub"))), opened)
        }
    }

    @Test
    fun `a start waits for an instance that is ending`() {
        val first = startFirst()
        first.stopListening()
        assertEquals(SingleInstance.Result.NotAnswering, start(patience = 300.milliseconds))
        thread {
            Thread.sleep(500)
            first.close()
        }
        (start() as SingleInstance.Result.Started).instance.close()
    }

    @Test
    fun `only the user can reach the socket`() {
        val instance = File(state, "instance").apply { mkdirs() }
        Files.setPosixFilePermissions(instance.toPath(), PosixFilePermissions.fromString("rwxrwxrwx"))
        startFirst().use {
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(instance.toPath())))
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(File(instance, "socket").toPath())))
        }
    }

    @Test
    fun `a path that is too long for a socket`() {
        val long = File(folder.root, "x".repeat(120))
        val runtime = File(folder.root, "run")
        startFirst(long, runtime).use { assertEquals(SingleInstance.Result.HandedOver, start(state = long, runtime = runtime)) }
        startFirst(long).use {
            assertFalse(it.isReachable)
            assertEquals(SingleInstance.Result.NotAnswering, start(state = long, patience = 200.milliseconds))
        }
    }

    @Test
    fun `nonsense and silence do no harm`() {
        startFirst().use { first ->
            val address = UnixDomainSocketAddress.of(File(state, "instance/socket").path)
            SocketChannel.open(StandardProtocolFamily.UNIX).use { silent ->
                silent.connect(address)
                SocketChannel.open(StandardProtocolFamily.UNIX).use {
                    it.connect(address)
                    it.write(java.nio.ByteBuffer.wrap(ByteArray(100) { 0x7f }))
                }
                assertEquals(SingleInstance.Result.HandedOver, start(File("/a.epub")))
            }
            val opened = ArrayList<List<File>>()
            first.onOpen(opened::add)
            assertEquals(listOf(listOf(File("/a.epub"))), opened)
        }
    }
}

/** Says how the start went. The one that got the lock stays until it is killed. */
object StartInstance {
    @JvmStatic
    fun main(args: Array<String>) {
        val result = SingleInstance.start(File(args[0]), null, args.drop(1).map(::File))
        println(if (result is SingleInstance.Result.Started) "Started" else result)
        if (result is SingleInstance.Result.Started) Thread.sleep(Long.MAX_VALUE)
    }
}
