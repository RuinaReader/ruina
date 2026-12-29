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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitSetBookEncryption
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.isEncrypted

/** Whether a book of the library can be read now. */
sealed interface BookReadiness {
    data object Ready : BookReadiness
    data object Missing : BookReadiness

    /** This engine can't read such files. */
    data object Unsupported : BookReadiness
    data class Encrypted(val encryption: BookEncryption) : BookReadiness

    companion object {
        /**
         * Looks at the file of a [book], as it may have been replaced since it was added.
         *
         * @param onChanged the library shows another state of it from now on
         */
        suspend fun of(book: BookInfo, storage: BookStorage, library: LibraryAccess, isPdfSupported: Boolean, onChanged: () -> Unit): BookReadiness {
            var isChanged = false
            val result = withContext(Dispatchers.IO) {
                val address = book.fileInfo.address
                if (address == null || storage.find(address) != FileState.FOUND) return@withContext Missing
                if (!isPdfSupported && book.fileInfo.fileName?.lowercase()?.endsWith(".pdf") == true) return@withContext Unsupported
                if (book.encryption == BookEncryption.None) return@withContext Ready
                val found = book.detectEncryption(storage)
                val id = book.id
                if (found != null && found != book.encryption && id != null) {
                    library.awaitSetBookEncryption(id, found)
                    isChanged = found.isEncrypted || book.isEncrypted
                }
                (found ?: book.encryption)?.takeIf { it.isEncrypted }?.let(::Encrypted) ?: Ready
            }
            if (isChanged) onChanged()
            return result
        }
    }
}
