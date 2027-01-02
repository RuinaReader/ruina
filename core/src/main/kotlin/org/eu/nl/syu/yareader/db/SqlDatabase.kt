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

/**
 * The small part of a database that the app needs, over SQLite on every platform.
 *
 * Values go in as arguments ([args][query]), never as a part of the SQL text: text, whole numbers, yes or no (1 or 0),
 * numbers with a fraction, bytes, or null. SQL must be valid for SQLite 3.8, which Android 6 has.
 *
 * Every function throws [SqlException] if SQLite refuses.
 */
interface SqlDatabase : AutoCloseable {

    /** Close the rows after use. */
    fun query(sql: String, args: List<Any?> = emptyList()): SqlRows

    fun execute(sql: String, args: List<Any?> = emptyList())

    /** For INSERT as SQL. @return the id of the new row, -1 if there is none */
    fun executeInsert(sql: String, args: List<Any?> = emptyList()): Long

    /** For UPDATE and DELETE as SQL. @return how many rows were changed */
    fun executeUpdate(sql: String, args: List<Any?> = emptyList()): Int

    /** @return the id of the new row, -1 if there is none because of [OnConflict.IGNORE] */
    fun insert(table: String, values: Map<String, Any?>, onConflict: OnConflict = OnConflict.ABORT): Long {
        val command = when (onConflict) {
            OnConflict.ABORT -> "INSERT"
            OnConflict.IGNORE -> "INSERT OR IGNORE"
            OnConflict.REPLACE -> "INSERT OR REPLACE"
        }
        val content = if (values.isEmpty()) "DEFAULT VALUES"
        else "(${values.keys.joinToString(",")}) VALUES (${values.keys.joinToString(",") { "?" }})"
        return executeInsert("$command INTO $table $content", values.values.toList())
    }

    /** @return how many rows were changed */
    fun update(table: String, values: Map<String, Any?>, where: String, args: List<Any?> = emptyList()): Int {
        require(values.isNotEmpty()) { "nothing to change" }
        return executeUpdate("UPDATE $table SET ${values.keys.joinToString(",") { "$it=?" }} WHERE $where", values.values + args)
    }

    /** @return how many rows were deleted */
    fun delete(table: String, where: String, args: List<Any?> = emptyList()): Int =
        executeUpdate("DELETE FROM $table WHERE $where", args)

    /** Whether the calling thread is in a transaction. */
    val isInTransaction: Boolean

    /** Increases on every write that changes data; `-1` if this implementation does not track writes. */
    val writeCount: Long get() = -1L

    /** Prefer [transaction]. May be nested: then only the outermost one is real. */
    fun beginTransaction()

    fun setTransactionSuccessful()

    /**
     * Saves what was done since [beginTransaction] if [setTransactionSuccessful] was called, and undoes it otherwise,
     * without an exception. An inner transaction that wasn't successful undoes all.
     */
    fun endTransaction()

    /**
     * For much that can be done again, such as an import: [block] doesn't wait until what it saves is safe on the disk, which can
     * take longer than all the rest. If the computer loses its power right after it, the last of it may be gone, but nothing is
     * damaged. Not within a transaction.
     */
    fun <T> withoutWaiting(block: () -> T): T = block()

    /**
     * True for a row whose [column] contains the words in this order, whatever their case. Quotes, `%`, `_`, `*`, `?`
     * and `[` in them are ordinary characters.
     */
    fun contains(column: String, words: List<String>): SqlCondition

    override fun close()

    companion object {
        /** Where to start with [writeCount]: a database that is opened again must not come to a number of the last one. */
        fun firstWriteCount(): Long = System.currentTimeMillis() shl 20
    }
}

/** What to do if a new row breaks a rule of the table, such as UNIQUE. */
enum class OnConflict {
    /** Fails; a transaction around it goes on. */
    ABORT,

    /** Leaves the row out. */
    IGNORE,

    /** Deletes the older row first. */
    REPLACE
}

/** A part of a WHERE clause, and the arguments for its question marks. */
data class SqlCondition(val sql: String, val args: List<Any?>)

/** The rows of an answer. It starts before the first one. */
interface SqlRows : AutoCloseable {

    /** Goes to the next row. @return false if there is none */
    fun next(): Boolean

    val columnCount: Int

    /** -1 if there is no such column. */
    fun columnIndex(name: String): Int

    fun isNull(index: Int): Boolean

    /** Null if there is no value. */
    fun text(index: Int): String?

    /** 0 if there is no value, see [isNull]. */
    fun long(index: Int): Long

    /** 0 if there is no value, see [isNull]. */
    fun double(index: Int): Double

    /** Null if there is no value. */
    fun blob(index: Int): ByteArray?

    override fun close()
}

/** 0 if there is no value, see [SqlRows.isNull]. */
fun SqlRows.int(index: Int): Int = long(index).toInt()

fun SqlRows.intOrNull(index: Int): Int? = if (isNull(index)) null else int(index)

fun SqlRows.longOrNull(index: Int): Long? = if (isNull(index)) null else long(index)

/** The index of a column that has to be there. */
fun SqlRows.column(name: String): Int = columnIndex(name).also { if (it < 0) throw SqlException("no column '$name'") }

interface Transaction {
    /** The block may save what it does. Once, and at its end. */
    fun commit()
}

/**
 * Saves only if [Transaction.commit] was called, and undoes everything otherwise, without an exception. May be nested:
 * then only the outermost one is real, and an inner one without commit undoes all.
 *
 * It is inline so that a `return` can leave the block early.
 */
inline fun <T> SqlDatabase.transaction(block: Transaction.() -> T): T {
    beginTransaction()
    var failure: Throwable? = null
    try {
        return object : Transaction {
            override fun commit() = setTransactionSuccessful()
        }.block()
    } catch (e: Throwable) {
        failure = e
        throw e
    } finally {
        try {
            endTransaction()
        } catch (e: Exception) {
            // The first failure says more
            failure?.addSuppressed(e) ?: throw e
        }
    }
}

/** SQLite has refused something: a mistake in the SQL, a broken rule, a full disk, a locked or damaged file. */
open class SqlException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
