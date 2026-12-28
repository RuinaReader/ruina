// Throwaway prototype of the interface in section 5.3 of the plan, over any androidx SQLiteDriver.
// The transaction rules are those of Android's SQLiteSession (read in AOSP, android-6.0.1_r81).
package phase0.db

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement

enum class OnConflict(val sql: String) { ABORT(""), IGNORE(" OR IGNORE"), REPLACE(" OR REPLACE"), ROLLBACK(" OR ROLLBACK"), FAIL(" OR FAIL") }

interface Transaction { fun commit() }

interface SqlRows : AutoCloseable {
    fun next(): Boolean
    val columnCount: Int
    fun columnName(i: Int): String
    fun columnIndex(name: String): Int
    fun isNull(i: Int): Boolean
    /** null for NULL, as Cursor.getString. */
    fun text(i: Int): String?
    /** 0 for NULL, as Cursor.getLong. */
    fun long(i: Int): Long
    /** null for NULL, an empty array for an empty blob, as Cursor.getBlob. */
    fun blob(i: Int): ByteArray?
}

interface SqlDatabase : AutoCloseable {
    fun query(sql: String, args: List<Any?> = emptyList()): SqlRows
    fun execute(sql: String, args: List<Any?> = emptyList())
    /** The new rowid, or -1 if nothing was inserted (OR IGNORE). Throws on error. */
    fun insert(table: String, values: Map<String, Any?>, onConflict: OnConflict = OnConflict.ABORT): Long
    /** How many rows were changed. */
    fun update(table: String, values: Map<String, Any?>, where: String?, args: List<Any?> = emptyList()): Int
    fun delete(table: String, where: String?, args: List<Any?> = emptyList()): Int
    /** INSERT, UPDATE or DELETE given as SQL: how many rows were changed. */
    fun executeCount(sql: String, args: List<Any?> = emptyList()): Int
    /** An INSERT given as SQL: the rowid, or -1 if nothing was inserted. */
    fun executeInsert(sql: String, args: List<Any?> = emptyList()): Long

    fun beginTransaction()
    fun setTransactionSuccessful()
    fun endTransaction()
    val inTransaction: Boolean
}

/**
 * Commits only if commit() was called. An inner transaction without commit undoes everything, without an exception.
 * An extension and inline, so that `return` out of the block keeps working (DBWrapper.portBookInfo does that).
 */
inline fun <T> SqlDatabase.transaction(block: Transaction.() -> T): T {
    beginTransaction()
    try {
        return block(object : Transaction { override fun commit() = setTransactionSuccessful() })
    } finally {
        endTransaction()
    }
}

class DriverSqlDatabase(
    driver: SQLiteDriver, path: String, private val cacheSize: Int = 25,
    /** Unlike Android: nothing may run after SQLite has rolled a transaction back by itself (disk full). */
    private val guardLostTransaction: Boolean = true,
) : SqlDatabase {
    val connection: SQLiteConnection = driver.open(path)

    // Statements are kept, as Android does. One that is in use is not in the cache.
    private val cache = object : LinkedHashMap<String, SQLiteStatement>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, SQLiteStatement>): Boolean =
            (size > cacheSize).also { if (it) eldest.value.close() }
    }

    private fun take(sql: String): SQLiteStatement = cache.remove(sql) ?: connection.prepare(sql)

    private fun give(sql: String, statement: SQLiteStatement) {
        try {
            statement.reset()
            statement.clearBindings()
        } catch (e: RuntimeException) {
            statement.close()
            return
        }
        cache.put(sql, statement)?.close()
    }

    private fun checkStillInTransaction() {
        check(!guardLostTransaction || levels.isEmpty() || connection.inTransaction()) { "SQLite has rolled the transaction back" }
    }

    private fun bind(statement: SQLiteStatement, args: List<Any?>) {
        for ((i, v) in args.withIndex()) {
            val at = i + 1
            when (v) {
                null -> statement.bindNull(at)
                is ByteArray -> statement.bindBlob(at, v)
                is Float, is Double -> statement.bindDouble(at, (v as Number).toDouble())
                is Number -> statement.bindLong(at, v.toLong())
                is Boolean -> statement.bindLong(at, if (v) 1 else 0)
                else -> statement.bindText(at, v.toString())
            }
        }
    }

    private inline fun <T> use(sql: String, args: List<Any?>, block: (SQLiteStatement) -> T): T {
        val statement = take(sql)
        try {
            bind(statement, args)
            return block(statement)
        } finally {
            give(sql, statement)
        }
    }

    override fun query(sql: String, args: List<Any?>): SqlRows {
        val statement = take(sql)
        try {
            bind(statement, args)
        } catch (e: RuntimeException) {
            give(sql, statement)
            throw e
        }
        return object : SqlRows {
            private var closed = false
            private var done = false
            override fun next(): Boolean {
                if (done) return false
                val row = statement.step()
                if (!row) done = true
                return row
            }
            override val columnCount get() = statement.getColumnCount()
            override fun columnName(i: Int) = statement.getColumnName(i)
            override fun columnIndex(name: String): Int {
                for (i in 0 until columnCount) if (columnName(i).equals(name, ignoreCase = true)) return i
                return -1
            }
            override fun isNull(i: Int) = statement.isNull(i)
            override fun text(i: Int): String? = if (statement.isNull(i)) null else statement.getText(i)
            override fun long(i: Int): Long = if (statement.isNull(i)) 0 else statement.getLong(i)
            override fun blob(i: Int): ByteArray? = if (statement.isNull(i)) null else statement.getBlob(i)
            override fun close() {
                if (!closed) {
                    closed = true
                    give(sql, statement)
                }
            }
        }
    }

    override fun execute(sql: String, args: List<Any?>) {
        if (sql != "COMMIT" && sql != "ROLLBACK" && !sql.startsWith("BEGIN")) checkStillInTransaction()
        use(sql, args) { while (it.step()) Unit }
    }

    private fun scalar(sql: String): Long = use(sql, emptyList()) { it.step(); it.getLong(0) }

    override fun executeCount(sql: String, args: List<Any?>): Int {
        execute(sql, args)
        return scalar("SELECT changes()").toInt()
    }

    override fun executeInsert(sql: String, args: List<Any?>): Long =
        if (executeCount(sql, args) > 0) scalar("SELECT last_insert_rowid()") else -1

    override fun insert(table: String, values: Map<String, Any?>, onConflict: OnConflict): Long {
        val columns = values.keys.joinToString(",")
        val marks = values.keys.joinToString(",") { "?" }
        return executeInsert("INSERT${onConflict.sql} INTO $table($columns) VALUES ($marks)", values.values.toList())
    }

    override fun update(table: String, values: Map<String, Any?>, where: String?, args: List<Any?>): Int {
        val sets = values.keys.joinToString(",") { "$it=?" }
        val tail = if (where.isNullOrEmpty()) "" else " WHERE $where"
        return executeCount("UPDATE $table SET $sets$tail", values.values.toList() + args)
    }

    override fun delete(table: String, where: String?, args: List<Any?>): Int {
        val tail = if (where.isNullOrEmpty()) "" else " WHERE $where"
        return executeCount("DELETE FROM $table$tail", args)
    }

    private class Level { var successful = false; var childFailed = false }
    private val levels = ArrayDeque<Level>()

    override val inTransaction get() = levels.isNotEmpty()

    override fun beginTransaction() {
        check(levels.lastOrNull()?.successful != true) { "the transaction has been marked successful" }
        if (levels.isEmpty()) execute("BEGIN EXCLUSIVE")
        levels.addLast(Level())
    }

    override fun setTransactionSuccessful() {
        val top = checkNotNull(levels.lastOrNull()) { "no transaction" }
        check(!top.successful) { "the transaction has been marked successful" }
        top.successful = true
    }

    override fun endTransaction() {
        val top = checkNotNull(levels.removeLastOrNull()) { "no transaction" }
        val successful = top.successful && !top.childFailed
        val parent = levels.lastOrNull()
        if (parent != null) {
            if (!successful) parent.childFailed = true
        } else if (successful) {
            try {
                execute("COMMIT")
            } catch (e: RuntimeException) {
                // Busy or full: don't leave the connection inside a transaction
                if (connection.inTransaction()) execute("ROLLBACK")
                throw e
            }
        } else if (connection.inTransaction()) {
            // SQLite may have rolled back by itself (disk full, ON CONFLICT ROLLBACK)
            execute("ROLLBACK")
        }
    }

    override fun close() {
        cache.values.forEach { it.close() }
        cache.clear()
        connection.close()
    }
}
