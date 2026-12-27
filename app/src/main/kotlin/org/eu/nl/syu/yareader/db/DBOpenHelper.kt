/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

import android.content.Context
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import org.eu.nl.syu.yareader.core.SRLog

/** The database was changed by a newer version of the app, and this one doesn't know how to read it. */
class NewerDatabaseException(oldVersion: Int, newVersion: Int) :
    SQLiteException("Database version $oldVersion, this app knows $newVersion")

class DBOpenHelper(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {
    companion object {
        const val DATABASE_NAME = "base.db"

        // If you change the database schema, you must increment the database version
        //  and update onUpgrade() method
        const val DATABASE_VERSION = 19

        private val log = SRLog.create("dbhelper")
    }

    override fun onConfigure(db: SQLiteDatabase?) {
        super.onConfigure(db)
        // We use one database instance in a separate service, so we don't need parallel query execution
        // Disable parallel execution of queries from multiple threads on the same database.
        db?.disableWriteAheadLogging()
        // Enable foreign key constraints.
        db?.setForeignKeyConstraintsEnabled(true)
        try {
            // See https://www.sqlite.org/pragma.html#pragma_auto_vacuum
            db?.execSQL("PRAGMA auto_vacuum=off")
        } catch (e: SQLException) {
            log.error("onConfigure(): PRAGMA failed", e)
        }
    }

    override fun onCreate(db: SQLiteDatabase?) {
        try {
            for (sql in DBContract.AuthorTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.DirectoryTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.SeriesTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.KeywordTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.UnsupportedGenreTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.BookTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.BookAuthorTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.BookGenreTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.BookUnsupportedGenreTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.BookKeywordTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.BookmarkTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.BookCoverTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.OverviewCacheTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.BookSearchHistoryTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.TextSearchHistoryTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.DefinitionHistoryTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.CurrentBookTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.ReadingSessionTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.AudioSeriesTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.AudiobookTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.AudioChapterTable.SQL_CREATE)
                db?.execSQL(sql)
            for (sql in DBContract.AudiobookProgressTable.SQL_CREATE)
                db?.execSQL(sql)
        } catch (e: SQLException) {
            log.error("SQL (CREATE) failed", e)
        }
    }

    /**
     * Tables that nothing else depends on are created here, without a new database version: a new version
     * could not be opened by older builds any more.
     */
    override fun onOpen(db: SQLiteDatabase?) {
        super.onOpen(db)
        try {
            for (sql in DBContract.SeriesCoverTable.SQL_CREATE)
                db?.execSQL(sql)
        } catch (e: SQLException) {
            log.error("onOpen(): SQL (CREATE) failed", e)
        }
    }

    private fun execSQLIgnoringErrors(db: SQLiteDatabase, sql: String): Boolean {
        var res = false
        try {
            db.execSQL(sql)
            res = true
        } catch (_: SQLException) {
        }
        return res
    }

    /** Nothing is changed: the newer version can still open it. */
    override fun onDowngrade(db: SQLiteDatabase?, oldVersion: Int, newVersion: Int) {
        throw NewerDatabaseException(oldVersion, newVersion)
    }

    override fun onUpgrade(db: SQLiteDatabase?, oldVersion: Int, newVersion: Int) {
        // Execute some SQL queries to update database schema from `oldVersion` to `newVersion`
        if (null != db) {
            log.info("Upgrading database from version $oldVersion to $newVersion")
            if (oldVersion < newVersion) {
                var totalCount = 0
                var okCount = 0
                if (oldVersion < 2) {
                    totalCount += DBContract.BookTable.SQL_QUERY_UPGRADE_VER_1_to_2.size
                    for (sql in DBContract.BookTable.SQL_QUERY_UPGRADE_VER_1_to_2) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 3) {
                    totalCount += DBContract.KeywordTable.SQL_CREATE.size + DBContract.BookKeywordTable.SQL_CREATE.size
                    for (sql in DBContract.KeywordTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                    for (sql in DBContract.BookKeywordTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 4) {
                    totalCount += DBContract.UnsupportedGenreTable.SQL_CREATE.size + DBContract.BookUnsupportedGenreTable.SQL_CREATE.size
                    for (sql in DBContract.UnsupportedGenreTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                    for (sql in DBContract.BookUnsupportedGenreTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 5) {
                    totalCount += DBContract.BookSearchHistoryTable.SQL_CREATE.size
                    for (sql in DBContract.BookSearchHistoryTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 6) {
                    totalCount += DBContract.BookTable.SQL_QUERY_UPGRADE_VER_5_to_6.size
                    for (sql in DBContract.BookTable.SQL_QUERY_UPGRADE_VER_5_to_6) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 7) {
                    totalCount += DBContract.CurrentBookTable.SQL_CREATE.size
                    for (sql in DBContract.CurrentBookTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 8) {
                    totalCount += DBContract.BookTable.SQL_QUERY_UPGRADE_VER_7_to_8.size
                    for (sql in DBContract.BookTable.SQL_QUERY_UPGRADE_VER_7_to_8) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 9) {
                    totalCount += DBContract.TextSearchHistoryTable.SQL_CREATE.size
                    for (sql in DBContract.TextSearchHistoryTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 10) {
                    totalCount += DBContract.ReadingSessionTable.SQL_CREATE.size
                    for (sql in DBContract.ReadingSessionTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 11) {
                    totalCount += DBContract.DefinitionHistoryTable.SQL_CREATE.size
                    for (sql in DBContract.DefinitionHistoryTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql))
                            okCount++
                    }
                }
                if (oldVersion < 12) {
                    totalCount += 1
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.BookmarkTable.TABLE_NAME} ADD COLUMN ${DBContract.BookmarkTable.COLUMN_NAME_SNIPPET_TEXT} VARCHAR")) {
                        okCount++
                    }
                }
                if (oldVersion < 13) {
                    totalCount += 2
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.BookTable.TABLE_NAME} ADD COLUMN ${DBContract.BookTable.COLUMN_NAME_FILE_MISSING} INTEGER DEFAULT 0")) {
                        okCount++
                    }
                    if (execSQLIgnoringErrors(db, "CREATE INDEX IF NOT EXISTS ${DBContract.BookTable.TABLE_NAME}_${DBContract.BookTable.COLUMN_NAME_FINGERPRINT}_idx ON ${DBContract.BookTable.TABLE_NAME}(${DBContract.BookTable.COLUMN_NAME_FINGERPRINT})")) {
                        okCount++
                    }
                }
                if (oldVersion < 14) {
                    totalCount += DBContract.AudioSeriesTable.SQL_CREATE.size +
                        DBContract.AudiobookTable.SQL_CREATE.size +
                        DBContract.AudioChapterTable.SQL_CREATE.size +
                        DBContract.AudiobookProgressTable.SQL_CREATE.size
                    for (sql in DBContract.AudioSeriesTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql)) okCount++
                    }
                    for (sql in DBContract.AudiobookTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql)) okCount++
                    }
                    for (sql in DBContract.AudioChapterTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql)) okCount++
                    }
                    for (sql in DBContract.AudiobookProgressTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql)) okCount++
                    }
                }
                if (oldVersion < 15) {
                    totalCount += 1
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_COVER_URI} VARCHAR")) {
                        okCount++
                    }
                }
                if (oldVersion < 16) {
                    totalCount += 6
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_ARTIST} VARCHAR")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_ALBUM} VARCHAR")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_TOTAL_DURATION_MS} INTEGER NOT NULL DEFAULT 0")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudioChapterTable.TABLE_NAME} ADD COLUMN ${DBContract.AudioChapterTable.COLUMN_NAME_TRACK_NUMBER} INTEGER")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudioChapterTable.TABLE_NAME} ADD COLUMN ${DBContract.AudioChapterTable.COLUMN_NAME_ARTIST} VARCHAR")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudioChapterTable.TABLE_NAME} ADD COLUMN ${DBContract.AudioChapterTable.COLUMN_NAME_ALBUM} VARCHAR")) okCount++
                }
                if (oldVersion < 17) {
                    totalCount += 7
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudioSeriesTable.TABLE_NAME} ADD COLUMN ${DBContract.AudioSeriesTable.COLUMN_NAME_SCANNER_DISPLAY_NAME} VARCHAR")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_DESCRIPTION} TEXT")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_TITLE} VARCHAR")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_DESCRIPTION} TEXT")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_COVER_URI} VARCHAR")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_ARTIST} VARCHAR")) okCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.AudiobookTable.TABLE_NAME} ADD COLUMN ${DBContract.AudiobookTable.COLUMN_NAME_SCANNER_ALBUM} VARCHAR")) okCount++
                }
                if (oldVersion < 18) {
                    totalCount += DBContract.OverviewCacheTable.SQL_CREATE.size
                    for (sql in DBContract.OverviewCacheTable.SQL_CREATE) {
                        if (execSQLIgnoringErrors(db, sql)) okCount++
                    }
                }
                if (oldVersion < 19) {
                    totalCount++
                    if (execSQLIgnoringErrors(db, "ALTER TABLE ${DBContract.BookTable.TABLE_NAME} ADD COLUMN ${DBContract.BookTable.COLUMN_NAME_ENCRYPTION} INTEGER")) okCount++
                }
                // Add here other database version variants
                log.info("Successfully performed $okCount upgrade queries from $totalCount")
            }
        }
    }

}
