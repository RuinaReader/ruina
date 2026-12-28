// The part of Android's database API that DBOpenHelper and DBWrapper use, over SqlDatabase.
@file:Suppress("unused", "UNUSED_PARAMETER")
package android.database.sqlite

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.SQLException
import phase0.db.DriverSqlDatabase
import phase0.db.OnConflict
import phase0.db.SqlRows
import java.io.Closeable
import java.io.File

open class SQLiteException(message: String? = null, cause: Throwable? = null) : SQLException(message, cause)

internal inline fun <T> wrap(sql: String, block: () -> T): T = try {
    block()
} catch (e: androidx.sqlite.SQLiteException) {
    throw SQLiteException("${e.message} in: $sql", e)
}

class SQLiteDatabase(val db: DriverSqlDatabase, val path: String) : Closeable {
    companion object {
        const val CONFLICT_REPLACE = 5
        const val CONFLICT_IGNORE = 4
        /** Only for the test of the GLOB cure. */
        var rewrite: ((String) -> String)? = null
        /** Every statement that was run, if a test wants to know. */
        var trace: ((String) -> Unit)? = null
    }

    fun rawQuery(sql: String, args: Array<out String?>?): Cursor = wrap(sql) {
        trace?.invoke(sql)
        val actual = rewrite?.invoke(sql) ?: sql
        ShimCursor(db.query(actual, args?.toList() ?: emptyList()), actual)
    }

    fun query(table: String, columns: Array<out String?>?, selection: String?, selectionArgs: Array<out String?>?,
              groupBy: String?, having: String?, orderBy: String?): Cursor {
        val sql = buildString {
            append("SELECT ").append(columns?.joinToString(", ") ?: "*").append(" FROM ").append(table)
            if (selection != null) append(" WHERE ").append(selection)
            if (orderBy != null) append(" ORDER BY ").append(orderBy)
        }
        return rawQuery(sql, selectionArgs)
    }

    fun execSQL(sql: String) = wrap(sql) { trace?.invoke(sql); db.execute(sql) }
    fun execSQL(sql: String, args: Array<out Any?>) = wrap(sql) { trace?.invoke(sql); db.execute(sql, args.toList()) }

    fun compileStatement(sql: String) = SQLiteStatement(this, sql)

    fun insertOrThrow(table: String, nullColumnHack: String?, values: ContentValues): Long =
        wrap(table) { db.insert(table, values.map) }

    fun insertWithOnConflict(table: String, nullColumnHack: String?, values: ContentValues, conflict: Int): Long = try {
        wrap(table) {
            db.insert(table, values.map, when (conflict) {
                CONFLICT_REPLACE -> OnConflict.REPLACE
                CONFLICT_IGNORE -> OnConflict.IGNORE
                else -> OnConflict.ABORT
            })
        }
    } catch (e: SQLiteException) {
        throw e
    }

    fun update(table: String, values: ContentValues, where: String?, args: Array<out String?>?): Int =
        wrap(table) { db.update(table, values.map, where, args?.toList() ?: emptyList()) }

    fun delete(table: String, where: String?, args: Array<out String?>?): Int =
        wrap(table) { db.delete(table, where, args?.toList() ?: emptyList()) }

    fun beginTransaction() = wrap("BEGIN") { db.beginTransaction() }
    fun setTransactionSuccessful() = db.setTransactionSuccessful()
    fun endTransaction() = wrap("END") { db.endTransaction() }
    fun inTransaction() = db.inTransaction

    private fun pragma(name: String): String? = db.query("PRAGMA $name").use { if (it.next()) it.text(0) else null }

    var version: Int
        get() = pragma("user_version")!!.toInt()
        set(value) = db.execute("PRAGMA user_version = $value")

    fun disableWriteAheadLogging() = Unit // open() already set the journal mode of a database without WAL
    fun setForeignKeyConstraintsEnabled(enable: Boolean) = db.execute("PRAGMA foreign_keys=${if (enable) 1 else 0}")

    /** What SQLiteConnection.open() of Android does before the helper sees the database. */
    internal fun androidOpen(isNew: Boolean, journalMode: String, locale: String) {
        db.execute("PRAGMA busy_timeout=2500")
        // Android's SQLite is built with SQLITE_DEFAULT_AUTOVACUUM=1: it has to be said here for other builds
        db.execute("PRAGMA page_size=4096")
        if (isNew) db.execute("PRAGMA auto_vacuum=1")
        db.execute("PRAGMA foreign_keys=0")
        db.execute("PRAGMA journal_mode=$journalMode")
        db.execute("PRAGMA synchronous=FULL")
        db.execute("PRAGMA journal_size_limit=524288")
        db.execute("CREATE TABLE IF NOT EXISTS android_metadata (locale TEXT)")
        val old = db.query("SELECT locale FROM android_metadata UNION SELECT NULL ORDER BY locale DESC LIMIT 1")
            .use { if (it.next()) it.text(0) else null }
        if (old != locale) {
            db.execute("DELETE FROM android_metadata")
            db.execute("INSERT INTO android_metadata (locale) VALUES(?)", listOf(locale))
            // Android runs REINDEX LOCALIZED here. No index of this app uses that collation.
        }
    }

    override fun close() = db.close()
}

class SQLiteStatement(private val owner: SQLiteDatabase, private val sql: String) : Closeable {
    private val args = ArrayList<Any?>()
    init {
        // Android compiles at once, so errors show up here
        wrap(sql) { owner.db.connection.prepare(sql).close() }
    }
    private fun set(i: Int, v: Any?) {
        while (args.size < i) args.add(null)
        args[i - 1] = v
    }
    fun bindString(i: Int, v: String) = set(i, v)
    fun bindLong(i: Int, v: Long) = set(i, v)
    fun bindDouble(i: Int, v: Double) = set(i, v)
    fun bindBlob(i: Int, v: ByteArray) = set(i, v)
    fun bindNull(i: Int) = set(i, null)
    fun executeInsert(): Long = wrap(sql) { SQLiteDatabase.trace?.invoke(sql); owner.db.executeInsert(sql, args) }
    fun executeUpdateDelete(): Int = wrap(sql) { SQLiteDatabase.trace?.invoke(sql); owner.db.executeCount(sql, args) }
    fun simpleQueryForLong(): Long = wrap(sql) {
        SQLiteDatabase.trace?.invoke(sql)
        owner.db.query(sql, args).use { check(it.next()); it.long(0) }
    }
    override fun close() = Unit
}

private class ShimCursor(private val rows: SqlRows, private val sql: String) : Cursor {
    private var moved = false
    override fun moveToFirst(): Boolean {
        check(!moved) { "moveToFirst after moving is not provided by this shim" }
        return moveToNext()
    }
    override fun moveToNext(): Boolean {
        moved = true
        return wrap(sql) { rows.next() }
    }
    override fun isNull(columnIndex: Int) = rows.isNull(columnIndex)
    override fun getString(columnIndex: Int): String? = rows.text(columnIndex)
    override fun getLong(columnIndex: Int) = rows.long(columnIndex)
    override fun getInt(columnIndex: Int) = rows.long(columnIndex).toInt()
    override fun getBlob(columnIndex: Int): ByteArray? = rows.blob(columnIndex)
    override fun getColumnIndexOrThrow(columnName: String): Int =
        rows.columnIndex(columnName).also { require(it >= 0) { "no column $columnName" } }
    override fun close() = rows.close()
}

abstract class SQLiteOpenHelper(
    private val context: Context, private val name: String, factory: Any?, private val newVersion: Int
) {
    private var database: SQLiteDatabase? = null

    open fun onConfigure(db: SQLiteDatabase?) = Unit
    abstract fun onCreate(db: SQLiteDatabase?)
    abstract fun onUpgrade(db: SQLiteDatabase?, oldVersion: Int, newVersion: Int)
    open fun onDowngrade(db: SQLiteDatabase?, oldVersion: Int, newVersion: Int): Unit =
        throw SQLiteException("Can't downgrade database")
    open fun onOpen(db: SQLiteDatabase?) = Unit

    /** The order of the steps is that of getDatabaseLocked() in AOSP. */
    val writableDatabase: SQLiteDatabase
        get() {
            database?.let { return it }
            val file = File(context.directory, name)
            val isNew = !file.exists() || file.length() == 0L
            val db = SQLiteDatabase(DriverSqlDatabase(context.driver, file.path), file.path)
            var ok = false
            try {
                db.androidOpen(isNew, context.journalMode, context.locale)
                onConfigure(db)
                val version = db.version
                if (version != newVersion) {
                    db.beginTransaction()
                    try {
                        if (version == 0) onCreate(db)
                        else if (version > newVersion) onDowngrade(db, version, newVersion)
                        else onUpgrade(db, version, newVersion)
                        db.version = newVersion
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                }
                onOpen(db)
                ok = true
            } finally {
                if (!ok) db.close()
            }
            database = db
            return db
        }

    fun close() {
        database?.close()
        database = null
    }
}
