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

package org.eu.nl.syu.yareader.library

import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.models.BookInfo

/** Tells the screens to forget what they keep about books that another device has removed. */
object RemovedBooks {

    /** Set at the start of the app. */
    @Volatile
    var listener: suspend (DBServiceAccessor, Collection<BookInfo>) -> Unit = { _, _ -> }
}
