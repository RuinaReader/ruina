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

import android.database.Cursor
import android.database.SQLException
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteProgram
import android.database.sqlite.SQLiteStatement
import java.util.concurrent.atomic.AtomicLong

/** Android's SQLite. */
class AndroidDatabase(private val db: SQLiteDatabase) : SqlDatabase {

    private val writes = AtomicLong(SqlDatabase.firstWriteCount())

    override val writeCount: Long get() = writes.get()

    override fun query(sql: String, args: List<Any?>): SqlRows = guarded {
        // The usual functions only take texts as arguments, which are not equal to the numbers they show
        Rows(db.rawQueryWithFactory({ _, driver, table, query ->
            bind(query, args)
            SQLiteCursor(driver, table, query)
        }, sql, null, ""))
    }

    override fun execute(sql: String, args: List<Any?>) {
        guarded {
            if (args.isEmpty()) db.execSQL(sql) else run(sql, args) { it.execute() }
            writes.incrementAndGet()
        }
    }

    override fun executeInsert(sql: String, args: List<Any?>): Long = guarded {
        run(sql, args) { it.executeInsert() }.also { if (it >= 0L) writes.incrementAndGet() }
    }

    override fun executeUpdate(sql: String, args: List<Any?>): Int = guarded {
        run(sql, args) { it.executeUpdateDelete() }.also { if (it > 0) writes.incrementAndGet() }
    }

    override val isInTransaction: Boolean get() = db.inTransaction()

    override fun beginTransaction() = guarded { db.beginTransaction() }

    override fun setTransactionSuccessful() = db.setTransactionSuccessful()

    override fun endTransaction() = guarded { db.endTransaction() }

    // Android's LIKE knows the upper and lower case of all alphabets
    override fun contains(column: String, words: List<String>): SqlCondition {
        val pattern = words.joinToString("%", "%", "%") { word -> word.replace(SPECIAL) { "\\" + it.value } }
        return SqlCondition("$column LIKE ? ESCAPE '\\'", listOf(pattern))
    }

    override fun close() = db.close()

    private inline fun <T> run(sql: String, args: List<Any?>, block: (SQLiteStatement) -> T): T =
        db.compileStatement(sql).use { statement ->
            bind(statement, args)
            block(statement)
        }

    private fun bind(program: SQLiteProgram, args: List<Any?>) = args.forEachIndexed { i, value ->
        when (value) {
            null -> program.bindNull(i + 1)
            is String -> program.bindString(i + 1, value)
            is Boolean -> program.bindLong(i + 1, if (value) 1 else 0)
            is Int, is Long, is Short, is Byte -> program.bindLong(i + 1, (value as Number).toLong())
            is Float, is Double -> program.bindDouble(i + 1, (value as Number).toDouble())
            is ByteArray -> program.bindBlob(i + 1, value)
            else -> throw IllegalArgumentException("a database can't keep a ${value.javaClass.name}")
        }
    }

    private class Rows(private val cursor: Cursor) : SqlRows {
        override fun next() = guarded { cursor.moveToNext() }

        override val columnCount get() = cursor.columnCount

        override fun columnIndex(name: String) = cursor.getColumnIndex(name)

        override fun isNull(index: Int) = guarded { cursor.isNull(index) }

        override fun text(index: Int): String? = guarded { cursor.getString(index) }

        override fun long(index: Int) = guarded { cursor.getLong(index) }

        override fun double(index: Int) = guarded { cursor.getDouble(index) }

        override fun blob(index: Int): ByteArray? = guarded { cursor.getBlob(index) }

        override fun close() = cursor.close()
    }

    private companion object {
        val SPECIAL = Regex("[%_\\\\]")

        /** Only exceptions that shared code knows. */
        inline fun <T> guarded(block: () -> T): T = try {
            block()
        } catch (e: SQLException) {
            throw SqlException(e.message ?: "SQLite has failed", e)
        }
    }
}
