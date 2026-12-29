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
import org.eu.nl.syu.yareader.db.LibrarySchema
import org.eu.nl.syu.yareader.db.SqlSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Android 6 has SQLite 3.8.10.2, and Android deletes a database that its SQLite can't read. So each schema has to be
 * opened with that version. Skipped without it: `desktop/src/test/sqlite/build-old-sqlite.sh` builds it.
 */
class OldSqliteTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Before
    fun needsOldSqlite() = assumeTrue("build-old-sqlite.sh has not been run", OldSqlite.isThere)

    @Test
    fun `the schema of the tests can be read`() = OldSqlite.assertCanRead(TestSchema(), folder.root)

    @Test
    fun `the schema of the library can be read`() = OldSqlite.assertCanRead(LibrarySchema, folder.root)

    @Test
    fun `a copy can be read and changed`() {
        val copy = File(folder.root, "copy.db")
        openTestDatabase(File(folder.root, "base.db")).use {
            it.insert("book", mapOf("title" to "Мир"))
            it.copyTo(copy)
        }
        assertEquals("ok\nМир", OldSqlite.run(copy, "PRAGMA integrity_check; UPDATE book SET year=1; SELECT title FROM book WHERE year=1;"))
        openTestDatabase(copy).use { assertEquals(listOf("1"), it.texts("SELECT year FROM book")) }
    }

    @Test
    fun `a schema that is too new is noticed`() {
        val schema = TestSchema(onCreate = { it.execute("CREATE TABLE modern (a INTEGER) STRICT") })
        val error = try {
            OldSqlite.assertCanRead(schema, folder.root)
            null
        } catch (e: AssertionError) {
            e.message
        }
        assertNotEquals(null, error)
    }
}

object OldSqlite {
    // Tests run in the folder of the module
    private val program = File("build/old-sqlite/sqlite3").absoluteFile

    val isThere get() = program.canExecute()

    /** Creates a database with [schema] in [folder] and reads all of its tables with the old version. */
    fun assertCanRead(schema: SqlSchema, folder: File) {
        val file = File(folder, "schema.db")
        val tables = openTestDatabase(file, schema).use {
            it.texts("SELECT name FROM sqlite_master WHERE type IN ('table', 'view') AND name NOT LIKE 'sqlite_%'")
        }
        val reads = tables.joinToString("") { " SELECT count(*) >= 0 FROM \"$it\";" }
        assertEquals(
            "3.8.10.2\nok" + "\n1".repeat(tables.size),
            run(file, "SELECT sqlite_version(); PRAGMA integrity_check;$reads")
        )
    }

    /** @return what it prints, errors included */
    fun run(file: File, sql: String): String {
        val process = ProcessBuilder(program.path, "-batch", file.path, sql).redirectErrorStream(true).start()
        val output = process.inputReader().readText().trim()
        check(process.waitFor(10, TimeUnit.SECONDS))
        return output
    }
}
