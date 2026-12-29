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

import android.content.Context
import android.net.Uri
import java.io.File
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.settings.PreferencesStore

internal fun decryptedSources(context: Context) = DecryptedSources(PreferencesStore(context, "decrypted_sources"))

internal fun bookDecryption(context: Context) = BookDecryption(
    ExtensionManager.get(context), PreferencesStore(context, "settings"), decryptedSources(context), File(context.cacheDir, "decrypt")
)

internal fun addressOf(uri: Uri) =
    BookAddress(if (uri.scheme == "file") BookAddress.Place.OnDevice(uri.path.orEmpty()) else BookAddress.Place.FromOutside(uri.toString()))

/**
 * Looks into the file of this book, which can take a moment.
 *
 * @return null if the file can't be read.
 */
internal fun BookInfo.detectEncryption(context: Context): BookEncryption? {
    // Other kinds of books are never encrypted
    if (format != DocumentFormat.EPUB && format != DocumentFormat.PDB && format != DocumentFormat.NONE) return BookEncryption.None
    return detectEncryption(context, fileInfo.address ?: return null)
}

/** The book may be inside an archive. */
internal fun detectEncryption(context: Context, address: BookAddress): BookEncryption? = context.bookStorage.detectEncryption(address)

/** A file that isn't in the library yet. */
internal fun detectEncryption(context: Context, uri: Uri): BookEncryption? = detectEncryption(context, addressOf(uri))
