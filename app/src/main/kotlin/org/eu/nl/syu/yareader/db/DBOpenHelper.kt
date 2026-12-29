

package org.eu.nl.syu.yareader.db

import android.content.Context
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.image.CoverImageUtils

/** Opens or creates the library's database, or throws [SqlException]. */
fun openLibraryDatabase(context: Context): SqlDatabase = DBOpenHelper(context).open()

object AndroidLibraryPlatform : LibraryPlatform {
    override fun shrinkCover(data: ByteArray): ByteArray? = CoverImageUtils.shrink(data)

    override fun textOfHtml(html: String): String = AndroidUtils.textOfHtml(html)
}

class DBOpenHelper(
    context: Context,
    name: String? = DATABASE_NAME,
    private val schema: SqlSchema = LibrarySchema
) : SQLiteOpenHelper(context, name, null, schema.version) {

    fun open(): SqlDatabase = try {
        AndroidDatabase(writableDatabase)
    } catch (e: SQLException) {
        throw SqlException(e.message ?: "can't open the database", e)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        // We use one database instance in a separate service, so we don't need parallel query execution
        // Disable parallel execution of queries from multiple threads on the same database.
        db.disableWriteAheadLogging()
        // Enable foreign key constraints.
        db.setForeignKeyConstraintsEnabled(true)
        try {
            // See https://www.sqlite.org/pragma.html#pragma_auto_vacuum
            db.execSQL("PRAGMA auto_vacuum=off")
        } catch (e: SQLException) {
            log.error("onConfigure(): PRAGMA failed", e)
        }
    }

    // An exception undoes it: a half-made database would count as complete
    override fun onCreate(db: SQLiteDatabase) = schema.create(AndroidDatabase(db))

    override fun onOpen(db: SQLiteDatabase) = schema.opened(AndroidDatabase(db))

    /** Nothing is changed: the newer version can still open it. */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw NewerDatabaseException(oldVersion, newVersion)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = schema.upgrade(AndroidDatabase(db), oldVersion)

    companion object {
        const val DATABASE_NAME = "base.db"

        private val log = SRLog.create("dbhelper")
    }
}
