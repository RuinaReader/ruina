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
import org.eu.nl.syu.yareader.db.SqlDatabase
import org.eu.nl.syu.yareader.db.SqlSchema

/** A small library. Version 2 has a column more, and `icon` comes without a version, as `series_cover` does. */
class TestSchema(
    override val version: Int = 2,
    private val onCreate: (SqlDatabase) -> Unit = {},
    private val onUpgrade: (SqlDatabase) -> Unit = {}
) : SqlSchema {

    override fun create(database: SqlDatabase) {
        database.execute("CREATE TABLE author (_id INTEGER PRIMARY KEY, name VARCHAR NOT NULL UNIQUE)")
        val year = if (version >= 2) ", year INTEGER" else ""
        database.execute(
            "CREATE TABLE book (_id INTEGER PRIMARY KEY AUTOINCREMENT, title VARCHAR, cover BLOB, " +
                "author_fk INTEGER REFERENCES author(_id) ON DELETE CASCADE$year)"
        )
        database.execute("CREATE INDEX book_title_idx ON book(title)")
        onCreate(database)
    }

    override fun upgrade(database: SqlDatabase, oldVersion: Int) {
        if (oldVersion < 2) database.execute("ALTER TABLE book ADD COLUMN year INTEGER")
        onUpgrade(database)
    }

    override fun opened(database: SqlDatabase) =
        database.execute("CREATE TABLE IF NOT EXISTS icon (author_fk INTEGER REFERENCES author(_id) ON DELETE CASCADE)")
}

fun openTestDatabase(file: File, schema: SqlSchema = TestSchema()) =
    DesktopDatabase.open(file, schema, File(file.parentFile, "library"))

fun SqlDatabase.texts(sql: String, vararg args: Any?): List<String?> =
    query(sql, args.toList()).use { rows -> buildList { while (rows.next()) add(rows.text(0)) } }

fun SqlDatabase.titles(): List<String?> = texts("SELECT title FROM book ORDER BY _id")
