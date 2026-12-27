/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.models

import android.content.Context
import org.eu.nl.syu.yareader.R

/**
 * How the text of a book is encrypted, as far as its file tells.
 *
 * @property id is stored in the database: it must never change.
 * @property scheme the name of the encryption, null if there is none or if it isn't known.
 */
enum class BookEncryption(val id: Int, val scheme: String? = null) {
    None(0),
    Unknown(1),
    AdobeAdept(2, "Adobe ADEPT"),
    ReadiumLcp(3, "Readium LCP"),
    AppleFairPlay(4, "Apple FairPlay"),
    Mobipocket(5, "Mobipocket");

    /** What to tell somebody who wants to read such a book. */
    fun message(context: Context): String =
        if (scheme == null) context.getString(R.string.encrypted_book_message)
        else context.getString(R.string.encrypted_book_message_scheme, scheme)

    companion object {
        fun byId(id: Int?): BookEncryption? = if (id == null) null else entries.firstOrNull { it.id == id } ?: Unknown
    }
}

/** False also if the file has not been looked at yet. */
val BookEncryption?.isEncrypted: Boolean
    get() = this != null && this != BookEncryption.None
