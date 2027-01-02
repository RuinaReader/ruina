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

package org.eu.nl.syu.yareader.desktop.db

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.eu.nl.syu.yareader.db.NewerDatabaseException
import org.eu.nl.syu.yareader.db.OnConflict
import org.eu.nl.syu.yareader.db.SqlDatabase
import org.eu.nl.syu.yareader.db.SqlException
import org.eu.nl.syu.yareader.db.transaction
import org.eu.nl.syu.yareader.desktop.OtherProgram
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout

class DesktopDatabaseTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val timeout: Timeout = Timeout(40, TimeUnit.SECONDS)

    private lateinit var file: File
    private lateinit var database: DesktopDatabase

    @Before
    fun open() {
        file = File(folder.root, "base.db")
        database = openTestDatabase(file)
    }

    @After
    fun close() = database.close()

    private fun add(title: String) = database.insert("book", mapOf("title" to title))

    private fun reopen(schema: TestSchema = TestSchema()) {
        database.close()
        database = openTestDatabase(file, schema)
    }

    // Opening

    @Test
    fun `a new file is like one of Android`() {
        fun value(name: String) = database.texts("PRAGMA $name").single()
        assertEquals("2", value("user_version"))
        assertEquals("1", value("foreign_keys"))
        assertEquals("wal", value("journal_mode"))
        assertEquals("2", value("synchronous"))
        assertEquals("2500", value("busy_timeout"))
        assertEquals("1", value("auto_vacuum"))
        assertEquals("4096", value("page_size"))
        assertEquals("UTF-8", value("encoding"))
        assertEquals(1, database.texts("SELECT locale FROM android_metadata").size)
        assertEquals(listOf("icon"), database.texts("SELECT name FROM sqlite_master WHERE name='icon'"))
    }

    @Test
    fun `what was saved without waiting is in the file soon, and alone if the log is lost`() {
        val data = ByteArray(100_000) { it.toByte() }
        database.withoutWaiting {
            assertEquals("1", database.texts("PRAGMA synchronous").single())
            database.transaction {
                repeat(100) { database.insert("book", mapOf("title" to "a$it", "cover" to data)) }
                commit()
            }
        }
        assertEquals("2", database.texts("PRAGMA synchronous").single())
        assertThrows(IllegalStateException::class.java) { database.transaction { database.withoutWaiting { } } }
        val end = System.nanoTime() + 20_000_000_000
        while (file.length() < 10_000_000 && System.nanoTime() < end) Thread.sleep(20)
        // The next one begins the log again, which is small then
        while (File("${file.path}-wal").length() > 5_000_000 && System.nanoTime() < end) {
            Thread.sleep(50)
            add("more")
        }
        assertTrue(File("${file.path}-wal").length() <= 5_000_000)
        val copy = File(folder.root, "alone.db").apply { writeBytes(file.readBytes()) }
        openTestDatabase(copy).use { assertTrue(it.titles().containsAll(List(100) { i -> "a$i" })) }
    }

    @Test
    fun `an old file is upgraded and keeps its rows`() {
        val old = File(folder.root, "old.db")
        openTestDatabase(old, TestSchema(version = 1)).use { it.insert("book", mapOf("title" to "old")) }
        openTestDatabase(old).use {
            it.update("book", mapOf("year" to 1869), "title=?", listOf("old"))
            assertEquals(listOf("1869"), it.texts("SELECT year FROM book"))
            assertEquals(listOf("2"), it.texts("PRAGMA user_version"))
        }
    }

    @Test
    fun `an upgrade that fails leaves the file as it was`() {
        val old = File(folder.root, "old.db")
        openTestDatabase(old, TestSchema(version = 1)).use { it.insert("book", mapOf("title" to "old")) }
        val before = old.readBytes()
        assertThrows(IllegalStateException::class.java) { openTestDatabase(old, TestSchema(onUpgrade = { error("no") })) }
        assertArrayEquals(before, old.readBytes())
    }

    @Test
    fun `a creation that fails is done again at the next start`() {
        val new = File(folder.root, "new.db")
        assertThrows(IllegalStateException::class.java) { openTestDatabase(new, TestSchema(onCreate = { error("no") })) }
        openTestDatabase(new).use { assertEquals(emptyList<String>(), it.titles()) }
    }

    @Test
    fun `a file of a newer version is refused and not changed`() {
        add("a")
        database.execute("PRAGMA user_version=3")
        database.close()
        val before = file.readBytes()
        assertThrows(NewerDatabaseException::class.java) { openTestDatabase(file) }
        assertArrayEquals(before, file.readBytes())
    }

    @Test
    fun `a damaged file is refused and not changed`() {
        val damaged = File(folder.root, "damaged.db").apply { writeText("not a database ".repeat(1000)) }
        val before = damaged.readBytes()
        assertThrows(SqlException::class.java) { openTestDatabase(damaged) }
        assertArrayEquals(before, damaged.readBytes())
    }

    @Test
    fun `foreign keys are obeyed`() {
        val author = database.insert("author", mapOf("name" to "A"))
        database.insert("book", mapOf("title" to "a", "author_fk" to author))
        assertThrows(SqlException::class.java) { database.insert("book", mapOf("author_fk" to 99)) }
        database.delete("author", "_id=?", listOf(author))
        assertEquals(emptyList<String>(), database.titles())
    }

    @Test
    fun `SQLite's library is unpacked into the app's folder only`() {
        val maps = File("/proc/self/maps").readLines().filter { "sqliteJni" in it }.map { it.substring(it.indexOf('/')) }.toSet()
        assertEquals(1, maps.size)
        // It is loaded once, by whichever test was the first. Left to itself, SQLite would use a random name in /tmp
        val library = File(maps.single().removeSuffix(" (deleted)"))
        assertEquals("libsqliteJni.so", library.name)
        assertNotEquals(File(System.getProperty("java.io.tmpdir")), library.parentFile)
    }

    // Values

    @Test
    fun `values come back as they were`() {
        val bytes = ByteArray(3_000_000) { it.toByte() }
        database.insert("book", mapOf("title" to "ß 📚 'q'", "cover" to bytes, "year" to Long.MIN_VALUE))
        database.query("SELECT title, cover, year AS y FROM book").use {
            assertTrue(it.next())
            assertEquals("ß 📚 'q'", it.text(0))
            assertArrayEquals(bytes, it.blob(1))
            assertEquals(Long.MIN_VALUE, it.long(it.columnIndex("Y")))
            assertEquals(-1, it.columnIndex("z"))
            assertEquals(3, it.columnCount)
            assertFalse(it.next())
            assertFalse(it.next())
        }
    }

    @Test
    fun `nothing is not the same as empty`() {
        database.query("SELECT NULL, '', x'', 0, 1.5").use {
            it.next()
            assertTrue(it.isNull(0))
            assertNull(it.text(0))
            assertNull(it.blob(0))
            assertEquals(0L, it.long(0))
            assertEquals(0.0, it.double(0), 0.0)
            assertFalse(it.isNull(1))
            assertEquals("", it.text(1))
            assertArrayEquals(ByteArray(0), it.blob(2))
            assertFalse(it.isNull(3))
            assertEquals(1.5, it.double(4), 0.0)
        }
    }

    @Test
    fun `changes are counted, and a row that is left out has no id`() {
        assertEquals(1L, database.insert("author", mapOf("name" to "A")))
        assertEquals(-1L, database.insert("author", mapOf("name" to "A"), OnConflict.IGNORE))
        assertEquals(2L, database.insert("author", mapOf("name" to "A"), OnConflict.REPLACE))
        assertThrows(SqlException::class.java) { database.insert("author", mapOf("name" to "A")) }
        database.insert("author", mapOf("name" to "B"))
        assertEquals(2, database.executeUpdate("UPDATE author SET name=name || ?", listOf("!")))
        assertEquals(1, database.delete("author", "name=?", listOf("A!")))
        assertEquals(0, database.delete("author", "name=?", listOf("A!")))
    }

    @Test
    fun `rows can be read while others are asked for`() {
        repeat(3) { add("$it") }
        val seen = ArrayList<String?>()
        database.query("SELECT title FROM book ORDER BY _id").use { outer ->
            while (outer.next()) database.query("SELECT title FROM book ORDER BY _id").use { it.next(); seen += outer.text(0) + it.text(0) }
        }
        assertEquals(listOf("00", "10", "20"), seen)
    }

    // Transactions

    @Test
    fun `a transaction is saved only with commit`() {
        database.transaction { add("a"); commit() }
        database.transaction { add("b") }
        reopen()
        assertEquals(listOf("a"), database.titles())
    }

    private fun leaveEarly(): Boolean {
        database.transaction {
            add("a")
            return true
        }
    }

    @Test
    fun `leaving the block early undoes it`() {
        assertTrue(leaveEarly())
        assertEquals(emptyList<String>(), database.titles())
        database.transaction { add("b"); commit() }
        assertEquals(listOf("b"), database.titles())
    }

    @Test
    fun `an exception undoes it and gets out`() {
        val error = assertThrows(IllegalStateException::class.java) { database.transaction { add("a"); error("no") } }
        assertEquals("no", error.message)
        assertEquals(emptyList<String>(), database.titles())
    }

    @Test
    fun `nested transactions are saved together`() {
        database.transaction {
            add("a")
            database.transaction { add("b"); commit() }
            commit()
        }
        assertEquals(listOf("a", "b"), database.titles())
    }

    @Test
    fun `an inner transaction without commit undoes all`() {
        database.transaction {
            add("a")
            database.transaction { add("b") }
            add("c")
            database.transaction { add("d"); commit() }
            commit()
        }
        assertEquals(emptyList<String>(), database.titles())
    }

    @Test
    fun `an outer transaction without commit undoes the inner one`() {
        database.transaction { database.transaction { add("a"); commit() } }
        assertEquals(emptyList<String>(), database.titles())
    }

    @Test
    fun `an inner exception that was caught undoes all`() {
        database.transaction {
            add("a")
            try {
                database.transaction { add("b"); error("no") }
            } catch (_: IllegalStateException) {
            }
            commit()
        }
        assertEquals(emptyList<String>(), database.titles())
    }

    @Test
    fun `a broken rule does not end the transaction`() {
        database.transaction {
            database.insert("author", mapOf("name" to "A"))
            assertThrows(SqlException::class.java) { database.insert("author", mapOf("name" to "A")) }
            add("a")
            commit()
        }
        assertEquals(listOf("a"), database.titles())
        assertEquals(listOf("A"), database.texts("SELECT name FROM author"))
    }

    @Test
    fun `nothing can follow a commit in the same transaction`() {
        database.transaction {
            commit()
            assertThrows(IllegalStateException::class.java) { commit() }
            assertThrows(IllegalStateException::class.java) { database.transaction { } }
        }
        assertThrows(IllegalStateException::class.java) { database.endTransaction() }
        assertThrows(IllegalStateException::class.java) { database.setTransactionSuccessful() }
    }

    private fun limitSpace() {
        val pages = database.texts("PRAGMA page_count").single()!!.toInt()
        database.execute("PRAGMA max_page_count=${pages + 5}")
    }

    @Test
    fun `nothing is saved after the disk was full, even if the error is caught`() {
        add("before")
        limitSpace()
        assertThrows(SqlException::class.java) {
            database.transaction {
                add("a")
                assertThrows(SqlException::class.java) { database.insert("book", mapOf("cover" to ByteArray(1_000_000))) }
                assertThrows(SqlException::class.java) { add("b") }
                assertThrows(SqlException::class.java) { database.titles() }
                assertThrows(SqlException::class.java) { database.transaction { add("c"); commit() } }
                commit()
            }
        }
        assertEquals(listOf("before"), database.titles())
        // It works again as soon as there is room
        database.execute("PRAGMA max_page_count=100000")
        database.transaction { add("after"); commit() }
        reopen()
        assertEquals(listOf("before", "after"), database.titles())
    }

    @Test
    fun `a full disk without a transaction changes nothing`() {
        limitSpace()
        assertThrows(SqlException::class.java) { database.insert("book", mapOf("cover" to ByteArray(1_000_000))) }
        assertEquals(emptyList<String>(), database.titles())
    }

    @Test
    fun `other threads wait for a transaction`() {
        var other: Thread? = null
        database.transaction {
            add("a")
            other = thread { add("b") }
            Thread.sleep(200)
            assertEquals(listOf("a"), database.titles())
            commit()
        }
        other!!.join()
        assertEquals(listOf("a", "b"), database.titles())
    }

    @Test
    fun `another program sees nothing unfinished, and waits two and a half seconds before it gives up saving`() {
        openTestDatabase(file).use { other ->
            database.transaction {
                add("a")
                assertEquals(emptyList<String>(), other.titles())
                val start = System.nanoTime()
                assertThrows(SqlException::class.java) { other.insert("book", mapOf("title" to "b")) }
                assertTrue(System.nanoTime() - start > 2_000_000_000)
                commit()
            }
            assertEquals(listOf("a"), other.titles())
        }
    }

    // Closing and copying

    @Test
    fun `a closed database refuses everything and can be closed again`() {
        val rows = database.query("SELECT 1")
        database.close()
        database.close()
        rows.close()
        assertThrows(IllegalStateException::class.java) { database.titles() }
        assertThrows(IllegalStateException::class.java) { database.transaction { } }
    }

    @Test
    fun `a copy is complete and replaces an older one`() {
        val copy = File(folder.root, "it's a copy.db").apply { writeText("older") }
        repeat(100) { add("book $it") }
        database.copyTo(copy)
        add("later")
        assertEquals(listOf("it's a copy.db"), folder.root.list()!!.filter { "copy" in it })
        openTestDatabase(copy).use {
            assertEquals(100, it.titles().size)
            assertEquals(listOf("ok"), it.texts("PRAGMA integrity_check"))
            assertEquals(listOf("1"), it.texts("PRAGMA auto_vacuum"))
        }
    }

    @Test
    fun `a copy that fails leaves the older one`() {
        val copy = File(folder.root, "copy.db").apply { writeText("older") }
        database.transaction { assertThrows(SqlException::class.java) { database.copyTo(copy) } }
        assertEquals("older", copy.readText())
    }

    @Test
    fun `killed while saving, a book is there completely or not at all`() {
        database.close()
        var last = -1
        repeat(6) { round ->
            OtherProgram(SaveUntilKilled, file.path, "${last + 1}").use { program ->
                repeat(5 + 7 * round) { last = program.readLine()!!.toInt() }
                Thread.sleep(round * 3L)
                program.kill()
                generateSequence { program.readLine() }.forEach { line -> line.toIntOrNull()?.let { last = it } }
            }
            openTestDatabase(file).use {
                assertEquals(listOf("ok"), it.texts("PRAGMA integrity_check"))
                val counts = it.texts("SELECT count(*) FROM book GROUP BY year ORDER BY year")
                assertTrue(counts.all { count -> count == "3" })
                assertTrue("${counts.size} books, $last reported", counts.size > last)
                last = counts.size - 1
            }
        }
        database = openTestDatabase(file)
    }
}

/** Saves "books" of three rows each, and says so after each one. */
object SaveUntilKilled {
    @JvmStatic
    fun main(args: Array<String>) {
        val database: SqlDatabase = openTestDatabase(File(args[0]))
        for (book in args[1].toInt()..Int.MAX_VALUE) {
            database.transaction {
                repeat(3) { database.insert("book", mapOf("title" to "part $it", "year" to book, "cover" to ByteArray(9000))) }
                commit()
            }
            println(book)
        }
    }
}
