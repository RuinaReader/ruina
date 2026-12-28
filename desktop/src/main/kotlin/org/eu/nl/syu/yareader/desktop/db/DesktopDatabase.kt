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

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.eu.nl.syu.yareader.db.OnConflict
import org.eu.nl.syu.yareader.db.SqlCondition
import org.eu.nl.syu.yareader.db.SqlDatabase
import org.eu.nl.syu.yareader.db.SqlException
import org.eu.nl.syu.yareader.db.SqlRows
import org.eu.nl.syu.yareader.db.SqlSchema
import org.eu.nl.syu.yareader.db.transaction

/** The database was changed by a newer version of the app, and this one doesn't know how to read it. */
class DatabaseTooNewException(found: Int, known: Int) : SqlException("Database version $found, this app knows $known")

/**
 * A database file that behaves as Android's do, so that a file can go from one to the other.
 *
 * Any thread may use it. While one is in a transaction, the others wait, as on Android.
 */
class DesktopDatabase private constructor(private val connection: SQLiteConnection) : SqlDatabase, AutoCloseable {

    private class Level {
        var isSuccessful = false
        var hasFailedInside = false
    }

    private val lock = ReentrantLock()
    private val levels = ArrayDeque<Level>()
    private var isClosed = false

    // Ready for the next use, the one used last at the end. One that is in use isn't here
    private val statements = LinkedHashMap<String, SQLiteStatement>()

    override fun query(sql: String, args: List<Any?>): SqlRows = guarded {
        checkUsable()
        val statement = take(sql)
        try {
            bind(statement, args)
        } catch (e: Exception) {
            giveBack(sql, statement)
            throw e
        }
        Rows(sql, statement)
    }

    override fun execute(sql: String, args: List<Any?>) = guarded {
        checkUsable()
        run(sql, args)
    }

    override fun executeInsert(sql: String, args: List<Any?>): Long = guarded {
        if (executeUpdate(sql, args) > 0) number("SELECT last_insert_rowid()") else -1
    }

    override fun executeUpdate(sql: String, args: List<Any?>): Int = guarded {
        execute(sql, args)
        number("SELECT changes()").toInt()
    }

    override fun insert(table: String, values: Map<String, Any?>, onConflict: OnConflict): Long {
        val command = when (onConflict) {
            OnConflict.ABORT -> "INSERT"
            OnConflict.IGNORE -> "INSERT OR IGNORE"
            OnConflict.REPLACE -> "INSERT OR REPLACE"
        }
        val content = if (values.isEmpty()) "DEFAULT VALUES"
        else "(${values.keys.joinToString(",")}) VALUES (${values.keys.joinToString(",") { "?" }})"
        return executeInsert("$command INTO $table $content", values.values.toList())
    }

    override fun update(table: String, values: Map<String, Any?>, where: String, args: List<Any?>): Int {
        require(values.isNotEmpty()) { "nothing to change" }
        return executeUpdate("UPDATE $table SET ${values.keys.joinToString(",") { "$it=?" }} WHERE $where", values.values + args)
    }

    override fun delete(table: String, where: String, args: List<Any?>): Int =
        executeUpdate("DELETE FROM $table WHERE $where", args)

    override fun beginTransaction() {
        // Held until the end of the transaction
        lock.lock()
        try {
            guarded {
                check(levels.lastOrNull()?.isSuccessful != true) { "the transaction is already marked as successful" }
                checkUsable()
                if (levels.isEmpty()) run("BEGIN EXCLUSIVE")
                levels.addLast(Level())
            }
        } catch (e: Throwable) {
            lock.unlock()
            throw e
        }
    }

    override fun setTransactionSuccessful() = guarded {
        val level = checkNotNull(levels.lastOrNull()) { "there is no transaction" }
        check(!level.isSuccessful) { "the transaction is already marked as successful" }
        level.isSuccessful = true
    }

    override fun endTransaction() = guarded {
        val level = checkNotNull(levels.removeLastOrNull()) { "there is no transaction" }
        try {
            val isSuccessful = level.isSuccessful && !level.hasFailedInside
            val outer = levels.lastOrNull()
            when {
                outer != null -> if (!isSuccessful) outer.hasFailedInside = true
                isSuccessful -> save()
                // SQLite may have done it already
                connection.inTransaction() -> run("ROLLBACK")
            }
        } finally {
            lock.unlock()
        }
    }

    private fun save() {
        if (!connection.inTransaction()) throw undoneBySqlite()
        try {
            run("COMMIT")
        } catch (e: Exception) {
            if (connection.inTransaction()) {
                try {
                    run("ROLLBACK")
                } catch (second: Exception) {
                    e.addSuppressed(second)
                }
            }
            throw e
        }
    }

    override fun contains(column: String, words: List<String>) =
        SqlCondition("$column GLOB ?", listOf(GlobSearch.pattern(words)))

    /**
     * Writes a complete copy, for backups. Never copy the file itself: without the journal beside it, it can be
     * damaged. An existing [target] is replaced when the copy is complete. Not within a transaction.
     */
    @Throws(IOException::class)
    fun copyTo(target: File) {
        val unfinished = File(target.absoluteFile.parentFile, ".${target.name}.part").toPath()
        Files.deleteIfExists(unfinished)
        try {
            execute("VACUUM INTO ?", listOf(unfinished.toString()))
            FileChannel.open(unfinished, StandardOpenOption.WRITE).use { it.force(true) }
            Files.move(unfinished, target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(unfinished)
        }
    }

    /** Waits for a transaction of another thread. One of this thread is undone. */
    override fun close() = guarded {
        if (isClosed) return@guarded
        isClosed = true
        forgetStatements()
        connection.close()
    }

    /** One thread at a time, and only exceptions that shared code knows. */
    private inline fun <T> guarded(block: () -> T): T = lock.withLock {
        try {
            block()
        } catch (e: SQLiteException) {
            throw SqlException(e.message ?: "SQLite has failed", e)
        }
    }

    /**
     * SQLite undoes a transaction by itself, for example when the disk is full. What follows in the same block would
     * then be saved piece by piece.
     */
    private fun checkUsable() {
        check(!isClosed) { "the database is closed" }
        if (levels.isNotEmpty() && !connection.inTransaction()) throw undoneBySqlite()
    }

    private fun undoneBySqlite() = SqlException("SQLite has undone the transaction")

    private fun run(sql: String, args: List<Any?> = emptyList()) = use(sql, args) { while (it.step()) Unit }

    private fun number(sql: String): Long = use(sql) { if (it.step()) it.getLong(0) else 0 }

    private fun text(sql: String): String = use(sql) { if (it.step()) it.getText(0) else "" }

    private inline fun <T> use(sql: String, args: List<Any?> = emptyList(), block: (SQLiteStatement) -> T): T {
        val statement = take(sql)
        try {
            bind(statement, args)
            return block(statement)
        } finally {
            giveBack(sql, statement)
        }
    }

    private fun take(sql: String): SQLiteStatement = statements.remove(sql) ?: connection.prepare(sql)

    private fun giveBack(sql: String, statement: SQLiteStatement) {
        if (isClosed) return statement.close()
        try {
            statement.reset()
            statement.clearBindings()
        } catch (_: SQLiteException) {
            // It repeats the error of the last step, which the caller already has
            return statement.close()
        }
        statements.put(sql, statement)?.close()
        if (statements.size > KEPT_STATEMENTS) statements.pollFirstEntry().value.close()
    }

    private fun forgetStatements() {
        statements.values.forEach { it.close() }
        statements.clear()
    }

    private fun bind(statement: SQLiteStatement, args: List<Any?>) {
        args.forEachIndexed { i, value ->
            when (value) {
                null -> statement.bindNull(i + 1)
                is String -> statement.bindText(i + 1, value)
                is Boolean -> statement.bindLong(i + 1, if (value) 1 else 0)
                is Int, is Long, is Short, is Byte -> statement.bindLong(i + 1, (value as Number).toLong())
                is Float, is Double -> statement.bindDouble(i + 1, (value as Number).toDouble())
                is ByteArray -> statement.bindBlob(i + 1, value)
                else -> throw IllegalArgumentException("a database can't keep a ${value.javaClass.name}")
            }
        }
    }

    private inner class Rows(private val sql: String, private val statement: SQLiteStatement) : SqlRows {
        private var isAtEnd = false
        private var isReleased = false

        // Otherwise SQLite would start again from the first row
        override fun next() = guarded {
            checkOpen()
            if (isAtEnd) return@guarded false
            checkUsable()
            statement.step().also { isAtEnd = !it }
        }

        override val columnCount get() = guarded {
            checkOpen()
            statement.getColumnCount()
        }

        override fun columnIndex(name: String) =
            guarded { (0 until columnCount).firstOrNull { statement.getColumnName(it).equals(name, ignoreCase = true) } ?: -1 }

        // SQLite itself gives an empty text or 0 if there is no value
        private inline fun <T> value(index: Int, ifNone: T, read: () -> T): T = guarded {
            checkOpen()
            if (statement.isNull(index)) ifNone else read()
        }

        override fun isNull(index: Int) = value(index, true) { false }

        override fun text(index: Int): String? = value(index, null) { statement.getText(index) }

        override fun long(index: Int) = value(index, 0L) { statement.getLong(index) }

        override fun double(index: Int) = value(index, 0.0) { statement.getDouble(index) }

        override fun blob(index: Int): ByteArray? = value(index, null) { statement.getBlob(index) }

        private fun checkOpen() = check(!isReleased && !isClosed) { "the rows are closed" }

        override fun close() = guarded {
            if (isReleased) return@guarded
            isReleased = true
            giveBack(sql, statement)
        }
    }

    /** What Android does when it opens a database. */
    private fun prepare(schema: SqlSchema) {
        run("PRAGMA busy_timeout=$BUSY_MILLIS")
        val version = number("PRAGMA user_version").toInt()
        // Before anything is changed: the newer version can still open it
        if (version > schema.version) throw DatabaseTooNewException(version, schema.version)

        if (number("PRAGMA page_count") == 0L) run("PRAGMA auto_vacuum=1")
        val journal = text("PRAGMA journal_mode=TRUNCATE")
        if (!journal.equals("truncate", ignoreCase = true)) throw SqlException("the journal is still '$journal'")
        run("PRAGMA synchronous=FULL")
        run("PRAGMA foreign_keys=ON")

        if (version < schema.version) {
            transaction {
                if (version == 0) {
                    run("CREATE TABLE IF NOT EXISTS android_metadata (locale TEXT)")
                    if (number("SELECT count(*) FROM android_metadata") == 0L)
                        run("INSERT INTO android_metadata VALUES (?)", listOf(Locale.getDefault().toString()))
                    schema.create(this@DesktopDatabase)
                } else {
                    schema.upgrade(this@DesktopDatabase, version)
                }
                run("PRAGMA user_version=${schema.version}")
                commit()
            }
            forgetStatements()
        }
        schema.opened(this)
    }

    companion object {
        private const val BUSY_MILLIS = 2500
        private const val KEPT_STATEMENTS = 25

        /**
         * Opens or creates it. A damaged file is never replaced. Only one instance of the app may do this, see
         * SingleInstance.
         *
         * @param libraryFolder where SQLite's library is unpacked; emptied at each start of the app
         * @throws DatabaseTooNewException the file stays as it was
         */
        @Throws(IOException::class)
        fun open(file: File, schema: SqlSchema, libraryFolder: File): DesktopDatabase {
            BundledSqlite.unpackInto(libraryFolder)
            val connection = try {
                BundledSqlite.driver.open(file.path)
            } catch (e: SQLiteException) {
                throw SqlException("can't open $file", e)
            }
            val database = DesktopDatabase(connection)
            try {
                database.guarded { database.prepare(schema) }
            } catch (e: Throwable) {
                database.close()
                throw e
            }
            return database
        }
    }
}
