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

import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.DBContract.AudioChapterTable
import org.eu.nl.syu.yareader.db.DBContract.AudioSeriesTable
import org.eu.nl.syu.yareader.db.DBContract.AudiobookProgressTable
import org.eu.nl.syu.yareader.db.DBContract.AudiobookTable
import org.eu.nl.syu.yareader.db.DBContract.AuthorTable
import org.eu.nl.syu.yareader.db.DBContract.BookAuthorTable
import org.eu.nl.syu.yareader.db.DBContract.BookCoverTable
import org.eu.nl.syu.yareader.db.DBContract.BookGenreTable
import org.eu.nl.syu.yareader.db.DBContract.BookKeywordTable
import org.eu.nl.syu.yareader.db.DBContract.BookSearchHistoryTable
import org.eu.nl.syu.yareader.db.DBContract.BookTable
import org.eu.nl.syu.yareader.db.DBContract.BookUnsupportedGenreTable
import org.eu.nl.syu.yareader.db.DBContract.BookmarkTable
import org.eu.nl.syu.yareader.db.DBContract.CurrentBookTable
import org.eu.nl.syu.yareader.db.DBContract.DefinitionHistoryTable
import org.eu.nl.syu.yareader.db.DBContract.DirectoryTable
import org.eu.nl.syu.yareader.db.DBContract.KeywordTable
import org.eu.nl.syu.yareader.db.DBContract.LeftBookTable
import org.eu.nl.syu.yareader.db.DBContract.LibraryFolderTable
import org.eu.nl.syu.yareader.db.DBContract.OverviewCacheTable
import org.eu.nl.syu.yareader.db.DBContract.ReadingPaceTable
import org.eu.nl.syu.yareader.db.DBContract.ReadingSessionTable
import org.eu.nl.syu.yareader.db.DBContract.RefusedFileTable
import org.eu.nl.syu.yareader.db.DBContract.SeriesCoverTable
import org.eu.nl.syu.yareader.db.DBContract.SeriesTable
import org.eu.nl.syu.yareader.db.DBContract.TextSearchHistoryTable
import org.eu.nl.syu.yareader.db.DBContract.UnsupportedGenreTable

/** The database was changed by a newer version of the app, and this one doesn't know how to read it. */
class NewerDatabaseException(found: Int, known: Int) : SqlException("Database version $found, this app knows $known")

/** The database of the books and of all that was read and heard. Its tables are in [DBContract]. */
object LibrarySchema : SqlSchema {

    // If you change the database schema, you must increment the database version
    //  and update upgrade()
    override val version = 19

    private val log = SRLog.create("dbschema")

    override fun create(database: SqlDatabase) {
        listOf(
            AuthorTable.SQL_CREATE,
            DirectoryTable.SQL_CREATE,
            SeriesTable.SQL_CREATE,
            KeywordTable.SQL_CREATE,
            UnsupportedGenreTable.SQL_CREATE,
            BookTable.SQL_CREATE,
            BookAuthorTable.SQL_CREATE,
            BookGenreTable.SQL_CREATE,
            BookUnsupportedGenreTable.SQL_CREATE,
            BookKeywordTable.SQL_CREATE,
            BookmarkTable.SQL_CREATE,
            BookCoverTable.SQL_CREATE,
            OverviewCacheTable.SQL_CREATE,
            BookSearchHistoryTable.SQL_CREATE,
            TextSearchHistoryTable.SQL_CREATE,
            DefinitionHistoryTable.SQL_CREATE,
            CurrentBookTable.SQL_CREATE,
            ReadingSessionTable.SQL_CREATE,
            AudioSeriesTable.SQL_CREATE,
            AudiobookTable.SQL_CREATE,
            AudioChapterTable.SQL_CREATE,
            AudiobookProgressTable.SQL_CREATE,
        ).forEach { database.create(it) }
    }

    /**
     * Tables that nothing else depends on are created here, without a new database version: a new version
     * could not be opened by older builds any more.
     */
    override fun opened(database: SqlDatabase) {
        database.create(SeriesCoverTable.SQL_CREATE)
        database.create(ReadingPaceTable.SQL_CREATE)
        database.create(LibraryFolderTable.SQL_CREATE)
        database.create(LeftBookTable.SQL_CREATE)
        database.create(RefusedFileTable.SQL_CREATE)
    }

    override fun upgrade(database: SqlDatabase, oldVersion: Int) {
        log.info("Upgrading database from version $oldVersion to $version")
        if (oldVersion < 2) {
            database.addColumn(BookTable.TABLE_NAME, BookTable.COLUMN_NAME_STATUS, "INTEGER DEFAULT 0")
            database.addColumn(BookTable.TABLE_NAME, BookTable.COLUMN_NAME_RATING, "INTEGER DEFAULT 0")
        }
        if (oldVersion < 3) {
            database.create(KeywordTable.SQL_CREATE)
            database.create(BookKeywordTable.SQL_CREATE)
        }
        if (oldVersion < 4) {
            database.create(UnsupportedGenreTable.SQL_CREATE)
            database.create(BookUnsupportedGenreTable.SQL_CREATE)
        }
        if (oldVersion < 5) database.create(BookSearchHistoryTable.SQL_CREATE)
        if (oldVersion < 6) database.addColumn(BookTable.TABLE_NAME, BookTable.COLUMN_NAME_PACKSIZE, "INTEGER")
        if (oldVersion < 7) database.create(CurrentBookTable.SQL_CREATE)
        if (oldVersion < 8) database.addColumn(BookTable.TABLE_NAME, BookTable.COLUMN_NAME_EXTRA, "BLOB")
        if (oldVersion < 9) database.create(TextSearchHistoryTable.SQL_CREATE)
        if (oldVersion < 10) database.create(ReadingSessionTable.SQL_CREATE)
        if (oldVersion < 11) database.create(DefinitionHistoryTable.SQL_CREATE)
        if (oldVersion < 12) database.addColumn(BookmarkTable.TABLE_NAME, BookmarkTable.COLUMN_NAME_SNIPPET_TEXT, "VARCHAR")
        if (oldVersion < 13) {
            database.addColumn(BookTable.TABLE_NAME, BookTable.COLUMN_NAME_FILE_MISSING, "INTEGER DEFAULT 0")
            database.execute(BookTable.SQL_CREATE_FINGERPRINT_INDEX)
        }
        if (oldVersion < 14) {
            database.create(AudioSeriesTable.SQL_CREATE)
            database.create(AudiobookTable.SQL_CREATE)
            database.create(AudioChapterTable.SQL_CREATE)
            database.create(AudiobookProgressTable.SQL_CREATE)
        }
        if (oldVersion < 15) database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_COVER_URI, "VARCHAR")
        if (oldVersion < 16) {
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_ARTIST, "VARCHAR")
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_ALBUM, "VARCHAR")
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_TOTAL_DURATION_MS, "INTEGER NOT NULL DEFAULT 0")
            database.addColumn(AudioChapterTable.TABLE_NAME, AudioChapterTable.COLUMN_NAME_TRACK_NUMBER, "INTEGER")
            database.addColumn(AudioChapterTable.TABLE_NAME, AudioChapterTable.COLUMN_NAME_ARTIST, "VARCHAR")
            database.addColumn(AudioChapterTable.TABLE_NAME, AudioChapterTable.COLUMN_NAME_ALBUM, "VARCHAR")
        }
        if (oldVersion < 17) {
            database.addColumn(AudioSeriesTable.TABLE_NAME, AudioSeriesTable.COLUMN_NAME_SCANNER_DISPLAY_NAME, "VARCHAR")
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_DESCRIPTION, "TEXT")
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_SCANNER_TITLE, "VARCHAR")
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_SCANNER_DESCRIPTION, "TEXT")
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_SCANNER_COVER_URI, "VARCHAR")
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_SCANNER_ARTIST, "VARCHAR")
            database.addColumn(AudiobookTable.TABLE_NAME, AudiobookTable.COLUMN_NAME_SCANNER_ALBUM, "VARCHAR")
        }
        if (oldVersion < 18) database.create(OverviewCacheTable.SQL_CREATE)
        if (oldVersion < 19) database.addColumn(BookTable.TABLE_NAME, BookTable.COLUMN_NAME_ENCRYPTION, "INTEGER")
        // Add here other database version variants
    }

    private fun SqlDatabase.create(statements: Array<String>) = statements.forEach { execute(it) }

    /** Unless it is there: a table that was created by an earlier step of the same upgrade has all columns of today. */
    private fun SqlDatabase.addColumn(table: String, column: String, type: String) {
        val isThere = query("PRAGMA table_info($table)").use { rows ->
            val name = rows.column("name")
            generateSequence { if (rows.next()) rows.text(name) else null }.any { it.equals(column, ignoreCase = true) }
        }
        if (!isThere) execute("ALTER TABLE $table ADD COLUMN $column $type")
    }
}
