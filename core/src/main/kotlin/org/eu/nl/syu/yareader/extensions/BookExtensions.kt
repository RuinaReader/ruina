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

package org.eu.nl.syu.yareader.extensions

import java.io.File
import org.eu.nl.syu.yareader.models.BookInfo

/** What came of asking extensions to decrypt a book. */
sealed class ExtensionDecryptResult {
    /** No extension handled this scheme. */
    object NotHandled : ExtensionDecryptResult()

    /** The output now holds the decrypted book. */
    data class Success(val extensionId: String) : ExtensionDecryptResult()

    /** @property reason is "missingKey", "wrongKey", "damaged", "unsupported", or a message for the author of the extension. */
    data class Failed(val extensionId: String, val reason: String) : ExtensionDecryptResult()
}

/** What came of asking extensions for the book that a ticket is for. */
sealed class ExtensionFulfillResult {
    /** No extension handled this kind of ticket. */
    object NotHandled : ExtensionFulfillResult()

    /**
     * The output now holds the book.
     *
     * @property suggestedName what its file could be called. It is only a name, without folders, and can be used as it is.
     */
    data class Success(val extensionId: String, val suggestedName: String?) : ExtensionFulfillResult()

    /**
     * @property reason is "missingKey", "wrongKey", "damaged", "unsupported", "expired", "network", or a message for the
     *   author of the extension.
     */
    data class Failed(val extensionId: String, val reason: String) : ExtensionFulfillResult()
}

/** What the user's extensions can do with the files of books. */
interface BookExtensions {
    /** Returns when it is known which extensions there are. At the start of the app they have to be read from the storage. */
    suspend fun awaitLoaded()

    /** Which encryption schemes the enabled extensions say they can remove. Empty if none can, or nothing is loaded yet. */
    fun decryptableSchemes(): Set<String>

    /** Which kinds of tickets they say they can turn into books. Empty if none can, or nothing is loaded yet. */
    fun fulfillableKinds(): Set<String>

    /** @param encryption the app's name for it, such as "adobeAdept" */
    suspend fun decryptBook(encryption: String, input: File, output: File, book: BookInfo?): ExtensionDecryptResult

    /** @param kind such as "acsm" */
    suspend fun fulfillBook(kind: String, input: File, output: File): ExtensionFulfillResult

    /** Where there are none. */
    object None : BookExtensions {
        override suspend fun awaitLoaded() = Unit
        override fun decryptableSchemes(): Set<String> = emptySet()
        override fun fulfillableKinds(): Set<String> = emptySet()
        override suspend fun decryptBook(encryption: String, input: File, output: File, book: BookInfo?) = ExtensionDecryptResult.NotHandled
        override suspend fun fulfillBook(kind: String, input: File, output: File) = ExtensionFulfillResult.NotHandled
    }
}
