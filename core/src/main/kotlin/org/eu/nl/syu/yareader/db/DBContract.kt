/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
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

object DBContract {
    /** The number of a row, in most tables. */
    const val ID = "_id"

    /**
     * List of authors
     */
    object AuthorTable {
        const val TABLE_NAME = "author"

        // Author name. First name, Last Name, etc.
        const val COLUMN_NAME_NAME = "name"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_NAME VARCHAR NOT NULL UNIQUE" +
                    ")"
        private const val SQL_CREATE_NAME_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_NAME}_idx ON $TABLE_NAME($COLUMN_NAME_NAME)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_NAME_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $ID" +
                ", $COLUMN_NAME_NAME" +
                " FROM $TABLE_NAME"
    }

    /**
     * File system directories
     */
    object DirectoryTable {
        const val TABLE_NAME = "directory"

        // Full path to folder
        const val COLUMN_NAME_NAME = "name"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_NAME VARCHAR NOT NULL UNIQUE" +
                    ")"
        private const val SQL_CREATE_NAME_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_NAME}_idx ON $TABLE_NAME($COLUMN_NAME_NAME)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_NAME_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $ID" +
                ", $COLUMN_NAME_NAME" +
                " FROM $TABLE_NAME"
    }

    /**
     * List of book series
     */
    object SeriesTable {
        const val TABLE_NAME = "series"

        // Series name
        const val COLUMN_NAME_NAME = "name"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_NAME VARCHAR NOT NULL UNIQUE" +
                    ")"
        private const val SQL_CREATE_NAME_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_NAME}_idx ON $TABLE_NAME($COLUMN_NAME_NAME)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_NAME_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $ID" +
                ", $COLUMN_NAME_NAME" +
                " FROM $TABLE_NAME"
    }

    /**
     * What stands for a series in the library: the cover of one of its books, or a picture.
     * Series that are not in this table are shown with their first book. So are those with neither of the two: there
     * the user has decided that, which is worth telling other devices.
     */
    object SeriesCoverTable {
        const val TABLE_NAME = "series_cover"

        // Foreign key to the series
        const val COLUMN_NAME_SERIES = "series"

        // Foreign key to the book whose cover is used, null if it is another icon
        const val COLUMN_NAME_BOOK = "book"

        // The picture, null if it is another icon
        const val COLUMN_NAME_PICTURE = "picture"

        // When it was chosen (timestamp in milliseconds)
        const val COLUMN_NAME_CHANGED = "changed"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_SERIES INTEGER PRIMARY KEY NOT NULL REFERENCES ${SeriesTable.TABLE_NAME}($ID) ON DELETE CASCADE, " +
                    "$COLUMN_NAME_BOOK INTEGER REFERENCES ${BookTable.TABLE_NAME}($ID) ON DELETE CASCADE, " +
                    "$COLUMN_NAME_PICTURE BLOB, " +
                    "$COLUMN_NAME_CHANGED INTEGER NOT NULL" +
                    ")"
        private const val SQL_CREATE_BOOK_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_BOOK}_idx ON $TABLE_NAME($COLUMN_NAME_BOOK)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_BOOK_INDEX)
    }

    /**
     * List of keywords
     */
    object KeywordTable {
        const val TABLE_NAME = "keyword"

        // Author name. First name, Last Name, etc.
        const val COLUMN_NAME_NAME = "name"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_NAME VARCHAR NOT NULL UNIQUE" +
                    ")"
        private const val SQL_CREATE_NAME_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_NAME}_idx ON $TABLE_NAME($COLUMN_NAME_NAME)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_NAME_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $ID" +
                ", $COLUMN_NAME_NAME" +
                " FROM $TABLE_NAME"
    }

    /**
     * List of unsupported genres
     */
    object UnsupportedGenreTable {
        const val TABLE_NAME = "unsupported_genre"

        // Unsupported genre code
        const val COLUMN_NAME_CODE = "code"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_CODE VARCHAR NOT NULL UNIQUE" +
                    ")"
        private const val SQL_CREATE_NAME_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_CODE}_idx ON $TABLE_NAME($COLUMN_NAME_CODE)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_NAME_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $ID" +
                ", $COLUMN_NAME_CODE" +
                " FROM $TABLE_NAME"
    }

    /**
     * List of books
     */
    object BookTable {
        const val TABLE_NAME = "book"

        // Full path to the book file (if this file is inside an archive, then the path to the archive is added to the beginning of this path).
        const val COLUMN_NAME_FILEPATH = "filepath"

        // Foreign key to the directory where this file is located. Needed to load cached data when opening a directory in the internal file manager.
        const val COLUMN_NAME_DIRECTORY = "directory"

        // File name (with no path)
        const val COLUMN_NAME_FILENAME = "filename"

        // Book title
        const val COLUMN_NAME_TITLE = "title"

        // Foreign key to book series
        const val COLUMN_NAME_SERIES = "series"

        // Book number in the series
        const val COLUMN_NAME_SERIES_NUMBER = "series_number"

        // Book file format code. Code reference is present only in the program.
        const val COLUMN_NAME_FORMAT = "format"

        // Book file size
        const val COLUMN_NAME_FILESIZE = "filesize"

        // The size of the archive, if the book file is in an archive. NULL or 0 otherwise.
        const val COLUMN_NAME_ARCSIZE = "arcsize"

        // Compressed size of the file in archive, if the book file is in an archive. NULL or 0 otherwise.
        const val COLUMN_NAME_PACKSIZE = "packsize"

        // Last visited time in internal file manager or last book open time (timestamp)
        const val COLUMN_NAME_LAST_VISITED_TIME = "last_visited_time"

        // File modification time (timestamp)
        const val COLUMN_NAME_MODIFICATION_TIME = "modification_time"

        // Various document flags (for example, 'use document styles', 'use document fonts', etc)
        const val COLUMN_NAME_FLAGS = "flags"

        // Primary language of the book (ISO-639-2 alpha2 or alpha3 or ISO-639-3)
        const val COLUMN_NAME_LANGUAGE = "language"

        // Annotation of the book and some of its parameters in an arbitrary form.
        const val COLUMN_NAME_DESCRIPTION = "description"

        // Book fingerprint. It is necessary to search for a book opened from an unknown stream, as well as to search for duplicates
        const val COLUMN_NAME_FINGERPRINT = "fingerprint"

        // File availability flag. 0 = present, 1 = missing/unavailable.
        const val COLUMN_NAME_FILE_MISSING = "file_missing"

        // How the file is encrypted: the id of a BookEncryption. NULL = not checked yet, 0 = not encrypted.
        const val COLUMN_NAME_ENCRYPTION = "encryption"

        // Specific DOM version for this book.
        const val COLUMN_NAME_DOMVERSION = "domVersion"

        // Specific block rendering flags for this book.
        const val COLUMN_NAME_RENDFLAGS = "rendFlags"

        // Book reading status code (None, in reading, done, planned)
        const val COLUMN_NAME_STATUS = "status"

        // Book rating code. 0 - not set, 1 - 5 - rating
        const val COLUMN_NAME_RATING = "rating"

        const val COLUMN_NAME_EXTRA = "extra"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_FILEPATH VARCHAR NOT NULL UNIQUE, " +
                    "$COLUMN_NAME_DIRECTORY INTEGER REFERENCES ${DirectoryTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_FILENAME VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_TITLE VARCHAR, " +
                    "$COLUMN_NAME_SERIES INTEGER REFERENCES ${SeriesTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_SERIES_NUMBER INTEGER, " +
                    "$COLUMN_NAME_FORMAT INTEGER NOT NULL, " +
                    "$COLUMN_NAME_FILESIZE INTEGER NOT NULL, " +
                    "$COLUMN_NAME_ARCSIZE INTEGER, " +
                    "$COLUMN_NAME_PACKSIZE INTEGER, " +
                    "$COLUMN_NAME_LAST_VISITED_TIME INTEGER, " +
                    "$COLUMN_NAME_MODIFICATION_TIME INTEGER, " +
                    "$COLUMN_NAME_FLAGS INTEGER DEFAULT 0, " +
                    "$COLUMN_NAME_LANGUAGE VARCHAR, " +
                    "$COLUMN_NAME_DESCRIPTION TEXT, " +
                    "$COLUMN_NAME_FINGERPRINT VARCHAR, " +
                    "$COLUMN_NAME_FILE_MISSING INTEGER DEFAULT 0, " +
                    "$COLUMN_NAME_DOMVERSION INTEGER, " +
                    "$COLUMN_NAME_RENDFLAGS INTEGER, " +
                    "$COLUMN_NAME_STATUS INTEGER DEFAULT 0, " +
                    "$COLUMN_NAME_RATING INTEGER DEFAULT 0, " +
                    "$COLUMN_NAME_EXTRA BLOB, " +
                    "$COLUMN_NAME_ENCRYPTION INTEGER" +
                    ")"
        private const val SQL_CREATE_FILEPATH_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_FILEPATH}_idx ON $TABLE_NAME($COLUMN_NAME_FILEPATH)"
        private const val SQL_CREATE_FILENAME_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_FILENAME}_idx ON $TABLE_NAME($COLUMN_NAME_FILENAME)"
        private const val SQL_CREATE_TITLE_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_TITLE}_idx ON $TABLE_NAME($COLUMN_NAME_TITLE)"
        const val SQL_CREATE_FINGERPRINT_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_FINGERPRINT}_idx ON $TABLE_NAME($COLUMN_NAME_FINGERPRINT)"
        val SQL_CREATE = arrayOf(
            SQL_CREATE_TABLE,
            SQL_CREATE_FILEPATH_INDEX,
            SQL_CREATE_FILENAME_INDEX,
            SQL_CREATE_TITLE_INDEX,
            SQL_CREATE_FINGERPRINT_INDEX
        )

        // query all fields except cover image data
        const val SQL_QUERY_ALL = "SELECT" +
                "  $TABLE_NAME.$ID" +
                ", $COLUMN_NAME_FILEPATH" +
                ", ${DirectoryTable.TABLE_NAME}.${DirectoryTable.COLUMN_NAME_NAME} as path" +
                ", $COLUMN_NAME_FILENAME" +
                ", $COLUMN_NAME_TITLE" +
                ", (SELECT GROUP_CONCAT(${AuthorTable.TABLE_NAME}.${AuthorTable.COLUMN_NAME_NAME},'|')" +
                "    FROM ${AuthorTable.TABLE_NAME}" +
                "    JOIN ${BookAuthorTable.TABLE_NAME} ON" +
                "         ${AuthorTable.TABLE_NAME}.$ID=${BookAuthorTable.TABLE_NAME}.${BookAuthorTable.COLUMN_NAME_AUTHOR}" +
                "    WHERE ${BookAuthorTable.TABLE_NAME}.${BookAuthorTable.COLUMN_NAME_BOOK}=$TABLE_NAME.$ID)" +
                "  as authors" +
                ", (SELECT GROUP_CONCAT(${KeywordTable.TABLE_NAME}.${KeywordTable.COLUMN_NAME_NAME},'|')" +
                "    FROM ${KeywordTable.TABLE_NAME}" +
                "    JOIN ${BookKeywordTable.TABLE_NAME} ON" +
                "         ${KeywordTable.TABLE_NAME}.$ID=${BookKeywordTable.TABLE_NAME}.${BookKeywordTable.COLUMN_NAME_KEYWORD}" +
                "    WHERE ${BookKeywordTable.TABLE_NAME}.${BookKeywordTable.COLUMN_NAME_BOOK}=$TABLE_NAME.$ID)" +
                "  as keywords" +
                ", (SELECT GROUP_CONCAT(${BookGenreTable.TABLE_NAME}.${BookGenreTable.COLUMN_NAME_GENRE},'|')" +
                "    FROM ${BookGenreTable.TABLE_NAME}" +
                "    WHERE ${BookGenreTable.TABLE_NAME}.${BookGenreTable.COLUMN_NAME_BOOK}=$TABLE_NAME.$ID)" +
                "  as genres" +
                ", (SELECT GROUP_CONCAT(${UnsupportedGenreTable.TABLE_NAME}.${UnsupportedGenreTable.COLUMN_NAME_CODE},'|')" +
                "    FROM ${UnsupportedGenreTable.TABLE_NAME}" +
                "    JOIN ${BookUnsupportedGenreTable.TABLE_NAME} ON" +
                "         ${UnsupportedGenreTable.TABLE_NAME}.$ID=${BookUnsupportedGenreTable.TABLE_NAME}.${BookUnsupportedGenreTable.COLUMN_NAME_UNSUPPORTED_GENRE}" +
                "    WHERE ${BookUnsupportedGenreTable.TABLE_NAME}.${BookUnsupportedGenreTable.COLUMN_NAME_BOOK}=$TABLE_NAME.$ID)" +
                "  as un_genres" +
                ", ${SeriesTable.TABLE_NAME}.${SeriesTable.COLUMN_NAME_NAME} as series_name" +
                ", $COLUMN_NAME_SERIES_NUMBER" +
                ", $COLUMN_NAME_FORMAT" +
                ", $COLUMN_NAME_FILESIZE" +
                ", $COLUMN_NAME_ARCSIZE" +
                ", $COLUMN_NAME_PACKSIZE" +
                ", $COLUMN_NAME_LAST_VISITED_TIME" +
                ", $COLUMN_NAME_MODIFICATION_TIME" +
                ", $COLUMN_NAME_FLAGS" +
                ", $COLUMN_NAME_LANGUAGE" +
                ", $COLUMN_NAME_DESCRIPTION" +
                ", $COLUMN_NAME_FINGERPRINT" +
                ", $COLUMN_NAME_FILE_MISSING" +
                ", $COLUMN_NAME_DOMVERSION" +
                ", $COLUMN_NAME_RENDFLAGS" +
                ", $COLUMN_NAME_STATUS" +
                ", $COLUMN_NAME_RATING" +
                ", $COLUMN_NAME_EXTRA" +
                ", $COLUMN_NAME_ENCRYPTION" +
                " FROM $TABLE_NAME" +
                " LEFT JOIN ${SeriesTable.TABLE_NAME} ON ${SeriesTable.TABLE_NAME}.$ID=$TABLE_NAME.$COLUMN_NAME_SERIES" +
                " LEFT JOIN ${DirectoryTable.TABLE_NAME} ON ${DirectoryTable.TABLE_NAME}.$ID=$TABLE_NAME.$COLUMN_NAME_DIRECTORY"

    }

    /**
     * Table of links between authors and books
     */
    object BookAuthorTable {
        const val TABLE_NAME = "book_author"

        // Foreign key to the book
        const val COLUMN_NAME_BOOK = "book"

        // Foreign key to the author
        const val COLUMN_NAME_AUTHOR = "author"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_BOOK INTEGER NOT NULL REFERENCES ${BookTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_AUTHOR INTEGER NOT NULL  REFERENCES ${AuthorTable.TABLE_NAME}($ID), " +
                    "UNIQUE ($COLUMN_NAME_BOOK, $COLUMN_NAME_AUTHOR)" +
                    ")"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE)
    }

    /**
     * Table of links between keywords and books
     */
    object BookKeywordTable {
        const val TABLE_NAME = "book_keyword"

        // Foreign key to the book
        const val COLUMN_NAME_BOOK = "book"

        // Foreign key to the keyword
        const val COLUMN_NAME_KEYWORD = "keyword"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_BOOK INTEGER NOT NULL REFERENCES ${BookTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_KEYWORD INTEGER NOT NULL  REFERENCES ${KeywordTable.TABLE_NAME}($ID), " +
                    "UNIQUE ($COLUMN_NAME_BOOK, $COLUMN_NAME_KEYWORD)" +
                    ")"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE)
    }

    /**
     * Table of links between genres and books
     */
    object BookGenreTable {
        const val TABLE_NAME = "book_genre"

        // Foreign key to the book
        const val COLUMN_NAME_BOOK = "book"

        // Genre ID. Code reference is present only in the program
        const val COLUMN_NAME_GENRE = "genre"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_BOOK INTEGER NOT NULL REFERENCES ${BookTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_GENRE INTEGER NOT NULL, " +
                    "UNIQUE ($COLUMN_NAME_BOOK, $COLUMN_NAME_GENRE)" +
                    ")"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE)
    }

    /**
     * Table of links between unsupported genres and books
     */
    object BookUnsupportedGenreTable {
        const val TABLE_NAME = "book_unsupported_genre"

        // Foreign key to the book
        const val COLUMN_NAME_BOOK = "book"

        // Foreign key to the unsupported genre
        const val COLUMN_NAME_UNSUPPORTED_GENRE = "unsupported_genre"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_BOOK INTEGER NOT NULL REFERENCES ${BookTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_UNSUPPORTED_GENRE INTEGER NOT NULL  REFERENCES ${UnsupportedGenreTable.TABLE_NAME}($ID), " +
                    "UNIQUE ($COLUMN_NAME_BOOK, $COLUMN_NAME_UNSUPPORTED_GENRE)" +
                    ")"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE)
    }

    /**
     * List of bookmark for each book
     */
    object BookmarkTable {
        const val TABLE_NAME = "bookmark"

        // The foreign key to the book this bookmark is for
        const val COLUMN_NAME_BOOK = "book"

        // Bookmark type. Code reference is present only in the program.
        const val COLUMN_NAME_TYPE = "type"

        // The percentage read for this bookmark. In hundredths of a percent.
        const val COLUMN_NAME_PERCENT = "percent"

        // Bookmark creation time (timestamp)
        const val COLUMN_NAME_TIME_STAMP = "time_stamp"

        // ldomXPointer to bookmark start
        const val COLUMN_NAME_START_POS = "start_pos"

        // ldomXPointer to bookmark end
        const val COLUMN_NAME_END_POS = "end_pos"

        // The name of the chapter in which this bookmark is located
        const val COLUMN_NAME_TITLE_TEXT = "title_text"

        // The text of the element of the book pointed to by this bookmark
        const val COLUMN_NAME_POS_TEXT = "pos_text"

        // Short contextual text snippet near this bookmark
        const val COLUMN_NAME_SNIPPET_TEXT = "snippet_text"

        // Comment on this bookmark
        const val COLUMN_NAME_COMMENT_TEXT = "comment_text"

        // Total book reading time (milliseconds)
        const val COLUMN_NAME_READING_TIME = "reading_time"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_BOOK INTEGER NOT NULL REFERENCES ${BookTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_TYPE INTEGER NOT NULL, " +
                    "$COLUMN_NAME_PERCENT INTEGER, " +
                    "$COLUMN_NAME_TIME_STAMP INTEGER, " +
                    "$COLUMN_NAME_START_POS VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_END_POS VARCHAR, " +
                     "$COLUMN_NAME_TITLE_TEXT VARCHAR, " +
                     "$COLUMN_NAME_POS_TEXT VARCHAR, " +
                     "$COLUMN_NAME_SNIPPET_TEXT VARCHAR, " +
                     "$COLUMN_NAME_COMMENT_TEXT VARCHAR, " +
                     "$COLUMN_NAME_READING_TIME INT DEFAULT 0" +
                     ")"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $ID" +
                ", $COLUMN_NAME_BOOK" +
                ", $COLUMN_NAME_TYPE" +
                ", $COLUMN_NAME_PERCENT" +
                ", $COLUMN_NAME_TIME_STAMP" +
                ", $COLUMN_NAME_START_POS" +
                ", $COLUMN_NAME_END_POS" +
                ", $COLUMN_NAME_TITLE_TEXT" +
                ", $COLUMN_NAME_POS_TEXT" +
                ", $COLUMN_NAME_SNIPPET_TEXT" +
                ", $COLUMN_NAME_COMMENT_TEXT" +
                ", $COLUMN_NAME_READING_TIME" +
                " FROM $TABLE_NAME"
    }

    /**
     * Table of book covers
     */
    object BookCoverTable {
        const val TABLE_NAME = "book_cover"

        // Foreign key to the book
        const val COLUMN_NAME_BOOK = "book"

        // book cover image binary data
        const val COLUMN_NAME_COVER_DATA = "cover_data"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_BOOK INTEGER NOT NULL UNIQUE REFERENCES ${BookTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_COVER_DATA BLOB" +
                    ")"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE)
    }

    /**
     * Overview cache snapshots
     */
    object OverviewCacheTable {
        const val TABLE_NAME = "overview_cache"

        const val COLUMN_NAME_CACHE_KEY = "cache_key"
        const val COLUMN_NAME_CACHE_TYPE = "cache_type"
        const val COLUMN_NAME_BOOK_ID = "book_id"
        const val COLUMN_NAME_PATH_KEY = "path_key"
        const val COLUMN_NAME_MODIFICATION_TIME = "modification_time"
        const val COLUMN_NAME_IS_DARK_THEME = "is_dark_theme"
        const val COLUMN_NAME_SWATCH_CODE = "swatch_code"
        const val COLUMN_NAME_BRIGHTNESS_CODE = "brightness_code"
        const val COLUMN_NAME_SCHEMA_VERSION = "schema_version"
        const val COLUMN_NAME_PAYLOAD = "payload"
        const val COLUMN_NAME_BITMAP_DATA = "bitmap_data"
        const val COLUMN_NAME_UPDATED_AT = "updated_at"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_CACHE_KEY VARCHAR PRIMARY KEY NOT NULL, " +
                    "$COLUMN_NAME_CACHE_TYPE VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_BOOK_ID INTEGER, " +
                    "$COLUMN_NAME_PATH_KEY VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_MODIFICATION_TIME INTEGER NOT NULL, " +
                    "$COLUMN_NAME_IS_DARK_THEME INTEGER NOT NULL DEFAULT 0, " +
                    "$COLUMN_NAME_SWATCH_CODE VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_BRIGHTNESS_CODE VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_SCHEMA_VERSION INTEGER NOT NULL, " +
                    "$COLUMN_NAME_PAYLOAD TEXT NOT NULL, " +
                    "$COLUMN_NAME_BITMAP_DATA BLOB, " +
                    "$COLUMN_NAME_UPDATED_AT INTEGER NOT NULL" +
                    ")"
        private const val SQL_CREATE_TYPE_UPDATED_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_CACHE_TYPE}_${COLUMN_NAME_UPDATED_AT}_idx ON $TABLE_NAME($COLUMN_NAME_CACHE_TYPE, $COLUMN_NAME_UPDATED_AT DESC)"
        private const val SQL_CREATE_BOOK_ID_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_BOOK_ID}_idx ON $TABLE_NAME($COLUMN_NAME_BOOK_ID)"
        private const val SQL_CREATE_PATH_KEY_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_PATH_KEY}_idx ON $TABLE_NAME($COLUMN_NAME_PATH_KEY)"
        val SQL_CREATE = arrayOf(
            SQL_CREATE_TABLE,
            SQL_CREATE_TYPE_UPDATED_INDEX,
            SQL_CREATE_BOOK_ID_INDEX,
            SQL_CREATE_PATH_KEY_INDEX
        )

        const val SQL_QUERY_ALL = "SELECT " +
                "  $COLUMN_NAME_CACHE_KEY" +
                ", $COLUMN_NAME_CACHE_TYPE" +
                ", $COLUMN_NAME_BOOK_ID" +
                ", $COLUMN_NAME_PATH_KEY" +
                ", $COLUMN_NAME_MODIFICATION_TIME" +
                ", $COLUMN_NAME_IS_DARK_THEME" +
                ", $COLUMN_NAME_SWATCH_CODE" +
                ", $COLUMN_NAME_BRIGHTNESS_CODE" +
                ", $COLUMN_NAME_SCHEMA_VERSION" +
                ", $COLUMN_NAME_PAYLOAD" +
                ", $COLUMN_NAME_BITMAP_DATA" +
                ", $COLUMN_NAME_UPDATED_AT" +
                " FROM $TABLE_NAME"
    }

    /**
     * Book search history table
     */
    object BookSearchHistoryTable {
        const val TABLE_NAME = "book_search_history"

        // Timestamp for adding a search query
        const val COLUMN_NAME_TIMESTAMP = "timestamp"

        // Search query
        const val COLUMN_NAME_SEARCH_QUERY = "search_query"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_TIMESTAMP INTEGER PRIMARY KEY NOT NULL, " +
                    "$COLUMN_NAME_SEARCH_QUERY VARCHAR NOT NULL" +
                    ")"
        private const val SQL_CREATE_SEARCH_QUERY_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_SEARCH_QUERY}_idx ON $TABLE_NAME($COLUMN_NAME_SEARCH_QUERY)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_SEARCH_QUERY_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $COLUMN_NAME_TIMESTAMP" +
                ", $COLUMN_NAME_SEARCH_QUERY" +
                " FROM $TABLE_NAME"
    }

    /**
     * Text search history table (in any book)
     */
    object TextSearchHistoryTable {
        const val TABLE_NAME = "text_search_history"

        // Timestamp for adding a search query
        const val COLUMN_NAME_TIMESTAMP = "timestamp"

        // Search query
        const val COLUMN_NAME_SEARCH_QUERY = "search_query"

        // Case sensitivity
        const val COLUMN_NAME_CASE_SENSITIVITY = "case_sensitivity"

        // Only whole words
        const val COLUMN_NAME_WHOLE_WORDS = "whole_words"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_TIMESTAMP INTEGER PRIMARY KEY NOT NULL, " +
                    "$COLUMN_NAME_SEARCH_QUERY VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_CASE_SENSITIVITY INTEGER DEFAULT 0, " +
                    "$COLUMN_NAME_WHOLE_WORDS INTEGER DEFAULT 0" +
                    ")"
        private const val SQL_CREATE_SEARCH_QUERY_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_SEARCH_QUERY}_idx ON $TABLE_NAME($COLUMN_NAME_SEARCH_QUERY)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_SEARCH_QUERY_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $COLUMN_NAME_TIMESTAMP" +
                ", $COLUMN_NAME_SEARCH_QUERY" +
                ", $COLUMN_NAME_CASE_SENSITIVITY" +
                ", $COLUMN_NAME_WHOLE_WORDS" +
                " FROM $TABLE_NAME"
    }

    /**
     * Definition lookup history table
     */
    object DefinitionHistoryTable {
        const val TABLE_NAME = "definition_history"

        const val COLUMN_NAME_TIMESTAMP = "timestamp"
        const val COLUMN_NAME_SEARCH_QUERY = "search_query"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_TIMESTAMP INTEGER PRIMARY KEY NOT NULL, " +
                    "$COLUMN_NAME_SEARCH_QUERY VARCHAR NOT NULL" +
                    ")"
        private const val SQL_CREATE_SEARCH_QUERY_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_SEARCH_QUERY}_idx ON $TABLE_NAME($COLUMN_NAME_SEARCH_QUERY)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_SEARCH_QUERY_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $COLUMN_NAME_TIMESTAMP" +
                ", $COLUMN_NAME_SEARCH_QUERY" +
                " FROM $TABLE_NAME"
    }

    /**
     * Currently reading book
     */
    object CurrentBookTable {
        const val TABLE_NAME = "current_book"

        // Full path to the book file (if this file is inside an archive, then the path to the archive is added to the beginning of this path).
        const val COLUMN_NAME_FILEPATH = "filepath"

        // Book opening time (timestamp)
        const val COLUMN_NAME_TIME = "time"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "  $COLUMN_NAME_FILEPATH VARCHAR NOT NULL UNIQUE" +
                    " ,$COLUMN_NAME_TIME INTEGER NOT NULL" +
                    ")"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE)

        const val SQL_QUERY_ALL = "SELECT" +
                "  $COLUMN_NAME_FILEPATH" +
                ", $COLUMN_NAME_TIME" +
                " FROM $TABLE_NAME"

        const val SQL_DELETE_ALL = "DELETE FROM $TABLE_NAME"
    }

    /**
     * Reading sessions history
     */
    object ReadingSessionTable {
        const val TABLE_NAME = "reading_session"

        // Foreign key to the book
        const val COLUMN_NAME_BOOK_ID = "book_id"

        // Session start time (timestamp in milliseconds)
        const val COLUMN_NAME_START_TIME = "start_time"

        // Duration of the session (milliseconds)
        const val COLUMN_NAME_DURATION = "duration"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_BOOK_ID INTEGER NOT NULL, " +
                    "$COLUMN_NAME_START_TIME INTEGER NOT NULL, " +
                    "$COLUMN_NAME_DURATION INTEGER NOT NULL, " +
                    "FOREIGN KEY ($COLUMN_NAME_BOOK_ID) REFERENCES ${BookTable.TABLE_NAME}($ID) ON DELETE CASCADE" +
                    ")"
        private const val SQL_CREATE_BOOK_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_BOOK_ID}_idx ON $TABLE_NAME($COLUMN_NAME_BOOK_ID)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_BOOK_INDEX)

        const val SQL_QUERY_ALL = "SELECT " +
                "  $ID" +
                ", $COLUMN_NAME_BOOK_ID" +
                ", $COLUMN_NAME_START_TIME" +
                ", $COLUMN_NAME_DURATION" +
                " FROM $TABLE_NAME"
    }

    /**
     * How much was read in a session, for those where it is known. A table of its own, so that older versions of the app
     * can still open the database.
     */
    object ReadingPaceTable {
        const val TABLE_NAME = "reading_pace"

        // Foreign key to the book
        const val COLUMN_NAME_BOOK_ID = "book_id"

        // Of the session (timestamp in milliseconds)
        const val COLUMN_NAME_START_TIME = "start_time"

        // On the pages that were read as a whole
        const val COLUMN_NAME_WORDS = "words"

        // What these pages have taken (milliseconds)
        const val COLUMN_NAME_WORDS_TIME = "words_time"

        val SQL_CREATE = arrayOf(
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_BOOK_ID INTEGER NOT NULL REFERENCES ${BookTable.TABLE_NAME}($ID) ON DELETE CASCADE, " +
                    "$COLUMN_NAME_START_TIME INTEGER NOT NULL, " +
                    "$COLUMN_NAME_WORDS INTEGER NOT NULL, " +
                    "$COLUMN_NAME_WORDS_TIME INTEGER NOT NULL, " +
                    "PRIMARY KEY ($COLUMN_NAME_BOOK_ID, $COLUMN_NAME_START_TIME)" +
                    ")"
        )
    }

    /**
     * Which folder the addresses in the library folder are about. It has one row, or none as long as nobody knows.
     */
    object LibraryFolderTable {
        const val TABLE_NAME = "library_folder"

        // The address of the folder on Android, its path on Linux
        const val COLUMN_NAME_FOLDER = "folder"

        val SQL_CREATE = arrayOf("CREATE TABLE IF NOT EXISTS $TABLE_NAME ($COLUMN_NAME_FOLDER VARCHAR NOT NULL)")
    }

    /**
     * Books that had no file any more when the user has chosen another library folder. The lists of the library leave them
     * out until they have one again.
     */
    object LeftBookTable {
        const val TABLE_NAME = "left_book"

        // Foreign key to the book
        const val COLUMN_NAME_BOOK = "book"

        // The folder where its file is. NULL if it was missing before
        const val COLUMN_NAME_FOLDER = "folder"

        val SQL_CREATE = arrayOf(
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_BOOK INTEGER PRIMARY KEY NOT NULL REFERENCES ${BookTable.TABLE_NAME}($ID) ON DELETE CASCADE, " +
                    "$COLUMN_NAME_FOLDER VARCHAR" +
                    ")"
        )
    }

    /**
     * Files of the library folder that were read and are no books of it: damaged ones, second copies and so on.
     */
    object RefusedFileTable {
        const val TABLE_NAME = "refused_file"

        // As in the table of the books
        const val COLUMN_NAME_FILEPATH = "filepath"

        const val COLUMN_NAME_FILESIZE = "filesize"

        val SQL_CREATE = arrayOf(
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COLUMN_NAME_FILEPATH VARCHAR PRIMARY KEY NOT NULL, " +
                    "$COLUMN_NAME_FILESIZE INTEGER" +
                    ")"
        )
    }

    object AudioSeriesTable {
        const val TABLE_NAME = "audio_series"

        const val COLUMN_NAME_ROOT_PATH = "root_path"
        const val COLUMN_NAME_NAME = "name"
        const val COLUMN_NAME_DISPLAY_NAME = "display_name"
        const val COLUMN_NAME_SCANNER_DISPLAY_NAME = "scanner_display_name"
        const val COLUMN_NAME_LAST_SCAN_TIME = "last_scan_time"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_ROOT_PATH VARCHAR NOT NULL UNIQUE, " +
                    "$COLUMN_NAME_NAME VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_DISPLAY_NAME VARCHAR, " +
                    "$COLUMN_NAME_SCANNER_DISPLAY_NAME VARCHAR, " +
                    "$COLUMN_NAME_LAST_SCAN_TIME INTEGER NOT NULL DEFAULT 0" +
                    ")"
        private const val SQL_CREATE_ROOT_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_ROOT_PATH}_idx ON $TABLE_NAME($COLUMN_NAME_ROOT_PATH)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_ROOT_INDEX)
    }

    object AudiobookTable {
        const val TABLE_NAME = "audiobook"

        const val COLUMN_NAME_FOLDER_PATH = "folder_path"
        const val COLUMN_NAME_FOLDER_NAME = "folder_name"
        const val COLUMN_NAME_TITLE = "title"
        const val COLUMN_NAME_DESCRIPTION = "description"
        const val COLUMN_NAME_COVER_URI = "cover_uri"
        const val COLUMN_NAME_SCANNER_TITLE = "scanner_title"
        const val COLUMN_NAME_SCANNER_DESCRIPTION = "scanner_description"
        const val COLUMN_NAME_SCANNER_COVER_URI = "scanner_cover_uri"
        const val COLUMN_NAME_SERIES = "series"
        const val COLUMN_NAME_ARTIST = "artist"
        const val COLUMN_NAME_SCANNER_ARTIST = "scanner_artist"
        const val COLUMN_NAME_ALBUM = "album"
        const val COLUMN_NAME_SCANNER_ALBUM = "scanner_album"
        const val COLUMN_NAME_TOTAL_DURATION_MS = "total_duration_ms"
        const val COLUMN_NAME_LAST_SCAN_TIME = "last_scan_time"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_FOLDER_PATH VARCHAR NOT NULL UNIQUE, " +
                    "$COLUMN_NAME_FOLDER_NAME VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_TITLE VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_DESCRIPTION TEXT, " +
                    "$COLUMN_NAME_COVER_URI VARCHAR, " +
                    "$COLUMN_NAME_SCANNER_TITLE VARCHAR, " +
                    "$COLUMN_NAME_SCANNER_DESCRIPTION TEXT, " +
                    "$COLUMN_NAME_SCANNER_COVER_URI VARCHAR, " +
                    "$COLUMN_NAME_SERIES INTEGER REFERENCES ${AudioSeriesTable.TABLE_NAME}($ID), " +
                    "$COLUMN_NAME_ARTIST VARCHAR, " +
                    "$COLUMN_NAME_SCANNER_ARTIST VARCHAR, " +
                    "$COLUMN_NAME_ALBUM VARCHAR, " +
                    "$COLUMN_NAME_SCANNER_ALBUM VARCHAR, " +
                    "$COLUMN_NAME_TOTAL_DURATION_MS INTEGER NOT NULL DEFAULT 0, " +
                    "$COLUMN_NAME_LAST_SCAN_TIME INTEGER NOT NULL DEFAULT 0" +
                    ")"
        private const val SQL_CREATE_FOLDER_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_FOLDER_PATH}_idx ON $TABLE_NAME($COLUMN_NAME_FOLDER_PATH)"
        private const val SQL_CREATE_SERIES_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_SERIES}_idx ON $TABLE_NAME($COLUMN_NAME_SERIES)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_FOLDER_INDEX, SQL_CREATE_SERIES_INDEX)
    }

    object AudioChapterTable {
        const val TABLE_NAME = "audio_chapter"

        const val COLUMN_NAME_AUDIOBOOK = "audiobook"
        const val COLUMN_NAME_TITLE = "title"
        const val COLUMN_NAME_FILE_NAME = "file_name"
        const val COLUMN_NAME_URI = "uri"
        const val COLUMN_NAME_SORT_ORDER = "sort_order"
        const val COLUMN_NAME_TRACK_NUMBER = "track_number"
        const val COLUMN_NAME_ARTIST = "artist"
        const val COLUMN_NAME_ALBUM = "album"
        const val COLUMN_NAME_DURATION_MS = "duration_ms"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_AUDIOBOOK INTEGER NOT NULL REFERENCES ${AudiobookTable.TABLE_NAME}($ID) ON DELETE CASCADE, " +
                    "$COLUMN_NAME_TITLE VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_FILE_NAME VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_URI VARCHAR NOT NULL, " +
                    "$COLUMN_NAME_SORT_ORDER INTEGER NOT NULL DEFAULT 0, " +
                    "$COLUMN_NAME_TRACK_NUMBER INTEGER, " +
                    "$COLUMN_NAME_ARTIST VARCHAR, " +
                    "$COLUMN_NAME_ALBUM VARCHAR, " +
                    "$COLUMN_NAME_DURATION_MS INTEGER NOT NULL DEFAULT 0, " +
                    "UNIQUE($COLUMN_NAME_AUDIOBOOK, $COLUMN_NAME_URI)" +
                    ")"
        private const val SQL_CREATE_AUDIOBOOK_INDEX =
            "CREATE INDEX IF NOT EXISTS ${TABLE_NAME}_${COLUMN_NAME_AUDIOBOOK}_idx ON $TABLE_NAME($COLUMN_NAME_AUDIOBOOK)"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE, SQL_CREATE_AUDIOBOOK_INDEX)
    }

    object AudiobookProgressTable {
        const val TABLE_NAME = "audio_progress"

        const val COLUMN_NAME_AUDIOBOOK = "audiobook"
        const val COLUMN_NAME_CHAPTER_INDEX = "chapter_index"
        const val COLUMN_NAME_POSITION_MS = "position_ms"
        const val COLUMN_NAME_UPDATED_AT = "updated_at"

        private const val SQL_CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$ID INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "$COLUMN_NAME_AUDIOBOOK INTEGER NOT NULL UNIQUE REFERENCES ${AudiobookTable.TABLE_NAME}($ID) ON DELETE CASCADE, " +
                    "$COLUMN_NAME_CHAPTER_INDEX INTEGER NOT NULL DEFAULT 0, " +
                    "$COLUMN_NAME_POSITION_MS INTEGER NOT NULL DEFAULT 0, " +
                    "$COLUMN_NAME_UPDATED_AT INTEGER NOT NULL DEFAULT 0" +
                    ")"
        val SQL_CREATE = arrayOf(SQL_CREATE_TABLE)
    }
}
