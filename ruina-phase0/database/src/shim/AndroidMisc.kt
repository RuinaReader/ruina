@file:Suppress("unused")
package android.database

import android.database.sqlite.SQLiteDatabase

open class SQLException(message: String? = null, cause: Throwable? = null) : RuntimeException(message, cause)

/** As in AOSP's DatabaseUtils. */
object DatabaseUtils {
    fun appendValueToSql(sql: StringBuilder, value: Any?) {
        when (value) {
            null -> sql.append("NULL")
            is Boolean -> sql.append(if (value) '1' else '0')
            is Number -> sql.append(value.toString())
            else -> appendEscapedSQLString(sql, value.toString())
        }
    }
    fun appendEscapedSQLString(sb: StringBuilder, s: String) {
        sb.append('\'')
        for (c in s) {
            if (c == '\'') sb.append('\'')
            sb.append(c)
        }
        sb.append('\'')
    }
    fun sqlEscapeString(value: String): String = StringBuilder().also { appendEscapedSQLString(it, value) }.toString()
    fun longForQuery(db: SQLiteDatabase, query: String, selectionArgs: Array<out String?>?): Long =
        db.rawQuery(query, selectionArgs).use { check(it.moveToFirst()); it.getLong(0) }
}
