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
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.eu.nl.syu.yareader.desktop.OtherProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout

class JsonFileStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val timeout: Timeout = Timeout(30, TimeUnit.SECONDS)

    private lateinit var file: File

    @Before
    fun chooseFile() {
        file = File(folder.root, "config/settings.json")
    }

    /** As after a new start of the app. */
    private fun read(from: File = file) = JsonFileStore(from)

    @Test
    fun `values keep their kinds`() {
        val values = mapOf(
            "text" to "Straße \"q\" \n 📚", "empty" to "", "number as text" to "5", "yes" to true, "int" to -5, "long" to 5L,
            "float" to 1.1f, "not a number" to Float.NaN, "set" to linkedSetOf("b", "a"), "empty set" to emptySet<String>()
        )
        assertTrue(read().change(values))
        assertEquals(values, read().all)
        assertEquals("5", read().getString("number as text"))
        assertNull(read().getString("int"))
        assertTrue("yes" in read())
        assertFalse("no" in read())
    }

    @Test
    fun `a change touches only the given keys`() {
        val store = read()
        store.change("a" to "1", "b" to "2", "c" to "3")
        val older = store.all
        store.change("b" to "new")
        store.change("c" to null)
        assertEquals(mapOf("a" to "1", "b" to "2", "c" to "3"), older)
        assertEquals(mapOf("a" to "1", "b" to "new"), read().all)
    }

    @Test
    fun `there is one store for each file`() {
        val store = JsonFileStore.open(file)
        assertSame(store, JsonFileStore.open(File(folder.root, "config/../config/settings.json")))
        val threads = (0 until 4).map { n -> thread { repeat(25) { JsonFileStore.open(file).change("$n-$it" to it) } } }
        threads.forEach { it.join() }
        assertEquals(100, read().all.size)
    }

    @Test
    fun `listeners hear what has really changed, after it was saved`() {
        val store = read()
        store.change("a" to "1", "b" to "2")
        val heard = ArrayList<Set<String>>()
        val listening = store.addListener {
            heard += it
            assertEquals(store.all, read().all)
        }
        store.change("a" to "1", "b" to "new", "c" to null)
        store.change("a" to "1")
        listening.close()
        store.change("a" to "2")
        assertEquals(listOf(setOf("b")), heard)
    }

    @Test
    fun `a damaged file is kept aside`() {
        file.parentFile.mkdirs()
        for (damaged in listOf("", "{\"a\": \"1", "[]", "{\"a\": 1} x", "{\"a\": nonsense}", "\u0000\u0000")) {
            file.writeText(damaged)
            val store = read()
            assertEquals(emptyMap<String, Any?>(), store.all)
            assertEquals(damaged, store.damagedFile!!.readText())
            assertFalse(file.exists())
            store.change("a" to "new")
            assertEquals(damaged, store.damagedFile!!.readText())
            assertNull(read().damagedFile)
        }
        assertEquals(6, file.parentFile.list()!!.count { "damaged" in it })
    }

    @Test
    fun `a file that can't be read is not an empty store`() {
        assumeFalse("root can read everything", System.getProperty("user.name") == "root")
        read().change("a" to "1")
        file.setReadable(false)
        assertThrows(IOException::class.java) { read() }
        file.setReadable(true)
        assertEquals(mapOf("a" to "1"), read().all)
    }

    @Test
    fun `a change that can't be written is reported and written later`() {
        assumeFalse("root can write everywhere", System.getProperty("user.name") == "root")
        val store = read()
        store.change("a" to "1")
        file.parentFile.setWritable(false)
        assertFalse(store.change("b" to "2"))
        assertFalse(store.change("b" to "2"))
        assertEquals("2", store.getString("b"))
        assertEquals(mapOf("a" to "1"), read().all)
        file.parentFile.setWritable(true)
        assertTrue(store.change("b" to "2"))
        assertEquals(mapOf("a" to "1", "b" to "2"), read().all)
    }

    @Test
    fun `values of a newer version are kept`() {
        file.parentFile.mkdirs()
        file.writeText("""{"new": {"kind": [1, 2]}, "a": "1"}""")
        val store = read()
        assertEquals(mapOf("a" to "1"), store.all)
        store.change("a" to "2")
        assertTrue(file.readText().replace(Regex("\\s"), "").contains(""""new":{"kind":[1,2]}"""))
    }

    @Test
    fun `a link stays a link, and only the user can read the file`() {
        val real = File(folder.root, "real.json").apply { writeText("""{"a": "1"}""") }
        file.parentFile.mkdirs()
        Files.createSymbolicLink(file.toPath(), real.toPath())
        read().change("a" to "2")
        assertTrue(Files.isSymbolicLink(file.toPath()))
        assertEquals(mapOf("a" to "2"), read(real).all)
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(real.toPath())))
    }

    @Test
    fun `killed in the middle of a save, either the old or the new state is there`() {
        var last = 0
        repeat(6) { round ->
            OtherProgram(ChangeUntilKilled, file.path, "${last + 1}").use { program ->
                repeat(3 + 4 * round) { last = program.readLine()!!.toInt() }
                Thread.sleep(round * 2L)
                program.kill()
                generateSequence { program.readLine() }.forEach { line -> line.toIntOrNull()?.let { last = it } }
            }
            val store = read()
            assertNull(store.damagedFile)
            val number = store.all["number"] as Int
            assertTrue("$number, $last reported", number >= last)
            assertEquals("$number".repeat(20_000), store.getString("text"))
            last = number
        }
    }
}

object ChangeUntilKilled {
    @JvmStatic
    fun main(args: Array<String>) {
        val store = JsonFileStore.open(File(args[0]))
        for (number in args[1].toInt()..Int.MAX_VALUE) {
            check(store.change("number" to number, "text" to "$number".repeat(20_000)))
            println(number)
        }
    }
}
