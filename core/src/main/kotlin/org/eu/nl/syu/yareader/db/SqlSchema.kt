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
 * The tables of a database and how they have changed. It is the same on every platform, because databases can travel:
 * nothing is created only on one of them.
 *
 * Android deletes a database whose schema its SQLite can't read, so everything in it must be known to SQLite 3.8.10.
 */
interface SqlSchema {

    val version: Int

    /**
     * Fills a new, empty database. It runs in a transaction. Exceptions must get out of it, otherwise a half-made
     * database would count as complete.
     */
    fun create(database: SqlDatabase)

    /** Runs in a transaction, so an exception leaves the database as it was. */
    fun upgrade(database: SqlDatabase, oldVersion: Int)

    /** After each opening, for tables that were added without a new version. */
    fun opened(database: SqlDatabase) {}
}
