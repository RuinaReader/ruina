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

import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.settings.KeyValueStore

/**
 * Which file of the library folder each decrypted book was made from.
 *
 * The library knows a book by the path of its file, and a decrypted book is a copy in the app's own folder. Without this the
 * encrypted file would look new at every search: it would be read and decrypted again each time, or added a second time when
 * it could not be. With sync on, the decrypted book then goes to the library folder too, beside its source.
 */
class DecryptedSources(private val store: KeyValueStore) {

    fun record(source: String, decrypted: String) {
        val address = BookAddress.parse(source)
        if (address.isInLibrary) store.change(address.toNormalText() to decrypted)
    }

    /** The decrypted book has another address now. */
    fun moved(from: BookAddress, to: BookAddress) {
        store.change(store.all.filterValues { it == from.toText() }.mapValues { to.toText() })
    }

    /**
     * @param libraryPaths the files of every book in the library.
     * @return the files of the library folder whose decrypted book is still in the library.
     */
    fun stillInLibrary(libraryPaths: Set<String>): Set<String> = store.all.filterValues { it is String && it in libraryPaths }.keys
}
