/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.settings.PropNames

/**
 * Whether the user wants encrypted books left out of the library. Only offered when no
 * extension can remove encryption; otherwise the user is offered decryption instead.
 */
internal fun skipsEncryptedBooks(context: Context): Boolean {
    val wanted = Utils.parseBool(
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(PropNames.App.IMPORT_SKIP_ENCRYPTED, null),
        false
    )
    if (!wanted) return false
    // The switch is only on screen while no extension can decrypt. Once one can, it is hidden, and a
    // setting nobody can see must not quietly keep books out of the library.
    val manager = ExtensionManager.get(context)
    if (manager.extensions.value == null) {
        check(!TaskQueues.main.isCurrent) { "extensions are not waited for on the main thread" }
        runBlocking { manager.extensions.first { it != null } }
    }
    return manager.decryptableSchemes().isEmpty()
}

/** Whether the user wants encrypted books to be decrypted automatically when they are imported. */
internal fun shouldAutoDecryptBooks(context: Context): Boolean =
    Utils.parseBool(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(PropNames.App.AUTO_DECRYPT_BOOKS, null), false)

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
internal fun detectEncryption(context: Context, address: BookAddress): BookEncryption? =
    context.bookStorage.read(address) { EncryptionDetector.detect(it.parts(), address.entryInArchive) }

/** A file that isn't in the library yet. */
internal fun detectEncryption(context: Context, uri: Uri): BookEncryption? = detectEncryption(
    context,
    if (uri.scheme == "file") BookAddress(BookAddress.Place.OnDevice(uri.path.orEmpty())) else BookAddress(BookAddress.Place.FromOutside(uri.toString()))
)
