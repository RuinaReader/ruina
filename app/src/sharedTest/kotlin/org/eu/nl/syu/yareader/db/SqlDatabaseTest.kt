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

package org.eu.nl.syu.yareader.db

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What shared code expects of the database of every platform. */
class SqlDatabaseTest {

    private lateinit var db: SqlDatabase

    @Before
    fun open() {
        TestLibrary.delete()
        db = TestLibrary.open()
        db.execute("CREATE TABLE t (_id INTEGER PRIMARY KEY, a TEXT UNIQUE, b, c REAL)")
    }

    @After
    fun close() {
        db.close()
        TestLibrary.delete()
    }

    private fun texts(where: String = "1", args: List<Any?> = emptyList()): List<String?> =
        db.query("SELECT a FROM t WHERE $where ORDER BY _id", args).use { rows -> buildList { while (rows.next()) add(rows.text(0)) } }

    @Test
    fun allKindsOfValuesComeBack() {
        val id = db.insert("t", mapOf("a" to "It's 😀", "b" to byteArrayOf(0, -1), "c" to 1.5))
        db.insert("t", mapOf("a" to null, "b" to Long.MIN_VALUE, "c" to null))
        db.insert("t", mapOf("a" to "yes", "b" to true))
        db.query("SELECT * FROM t WHERE _id>=? ORDER BY _id", listOf(id)).use { rows ->
            assertTrue(rows.next())
            assertEquals(listOf("It's 😀", 1.5, 4), listOf(rows.text(rows.column("a")), rows.double(3), rows.columnCount))
            assertArrayEquals(byteArrayOf(0, -1), rows.blob(2))
            assertTrue(rows.next())
            assertEquals(Long.MIN_VALUE, rows.long(2))
            assertNull(rows.text(1))
            assertNull(rows.longOrNull(3))
            assertTrue(rows.isNull(3))
            assertEquals(0L, rows.long(3))
            assertTrue(rows.next())
            assertEquals(1, rows.int(2))
            assertFalse(rows.next())
            assertEquals(-1, rows.columnIndex("other"))
        }
    }

    /** A text is never equal to a number in a column without a type, so arguments must keep their kind. */
    @Test
    fun argumentsKeepTheirKind() {
        db.insert("t", mapOf("a" to "number", "b" to 5))
        db.insert("t", mapOf("a" to "text", "b" to "5"))
        assertEquals(listOf("number"), texts("b=?", listOf(5L)))
        assertEquals(listOf("text"), texts("b=?", listOf("5")))
        assertEquals(1, db.update("t", mapOf("c" to 2), "b=?", listOf(5)))
        assertEquals(1, db.delete("t", "b=?", listOf("5")))
    }

    @Test
    fun aRowThatIsThereAlready() {
        val first = db.insert("t", mapOf("a" to "x"))
        assertThrows(SqlException::class.java) { db.insert("t", mapOf("a" to "x")) }
        assertEquals(-1, db.insert("t", mapOf("a" to "x"), OnConflict.IGNORE))
        val replaced = db.insert("t", mapOf("a" to "x"), OnConflict.REPLACE)
        assertTrue(replaced > first)
        assertEquals(listOf("x"), texts())
    }

    @Test
    fun transactions() {
        assertFalse(db.isInTransaction)
        db.transaction {
            assertTrue(db.isInTransaction)
            db.insert("t", mapOf("a" to "undone"))
        }
        db.transaction {
            db.insert("t", mapOf("a" to "kept"))
            assertThrows(SqlException::class.java) { db.insert("t", mapOf("a" to "kept")) }
            db.transaction { db.insert("t", mapOf("a" to "inner")); commit() }
            commit()
        }
        assertEquals(listOf("kept", "inner"), texts())
        db.transaction {
            db.insert("t", mapOf("a" to "outer"))
            // An inner one that isn't saved undoes all
            db.transaction { }
            commit()
        }
        assertEquals(listOf("kept", "inner"), texts())
        assertFalse(db.isInTransaction)
    }

    @Test
    fun mistakesAreSqlExceptions() {
        assertThrows(SqlException::class.java) { db.execute("nonsense") }
        assertThrows(SqlException::class.java) { db.query("SELECT x FROM t").use { it.next() } }
        assertThrows(SqlException::class.java) { db.insert("book_author", mapOf("book" to 1, "author" to 1)) }
    }
}
