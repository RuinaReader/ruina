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

import java.io.File
import java.io.IOException
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitSetCurrentBook
import org.eu.nl.syu.yareader.extensions.BookExtensions
import org.eu.nl.syu.yareader.extensions.ExtensionDecryptResult
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.isEncrypted
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PropNames

/** How the app names a scheme when it asks the extensions, e.g. "adobeAdept". */
val BookEncryption.schemeKey: String
    get() = name.replaceFirstChar { it.lowercase() }

/** Whether an extension offers to remove this kind of encryption. */
fun BookExtensions.canDecrypt(encryption: BookEncryption?): Boolean =
    encryption != null && encryption.isEncrypted && encryption.schemeKey in decryptableSchemes()

/** Why a book was not decrypted. */
enum class DecryptFailure {
    /** No installed extension offered to remove this kind of encryption. */
    NoExtension,

    /** The extension has no key for this book yet. */
    MissingKey,
    WrongKey,
    Unsupported,
    Damaged
}

sealed class BookDecryptOutcome {
    data class Success(val book: BookInfo) : BookDecryptOutcome()
    data class Failure(val reason: DecryptFailure) : BookDecryptOutcome()
}

/**
 * Ruina itself cannot remove encryption from a book and holds no key. An extension can, if the user has installed one; see
 * EXTENSIONS.md. This only moves bytes between the library and whatever extension says it handles the scheme.
 *
 * An extension may need the main thread, so nothing here may run on one that others wait for.
 *
 * @param temporary a folder for files that are only needed for a moment
 */
class BookDecryption(
    private val extensions: BookExtensions,
    private val settings: KeyValueStore,
    private val sources: DecryptedSources,
    private val temporary: File,
) {
    /**
     * Whether the user wants encrypted books left out of the library. Only offered when no extension can remove encryption;
     * otherwise the user is offered decryption instead.
     */
    suspend fun skipsEncrypted(): Boolean {
        if (!isOn(PropNames.App.IMPORT_SKIP_ENCRYPTED)) return false
        // The switch is only on screen while no extension can decrypt. Once one can, it is hidden, and a setting nobody can
        // see must not quietly keep books out of the library.
        extensions.awaitLoaded()
        return extensions.decryptableSchemes().isEmpty()
    }

    /** Whether such a book is decrypted without a question when it is imported. */
    suspend fun happensOnImport(encryption: BookEncryption): Boolean {
        if (!isOn(PropNames.App.AUTO_DECRYPT_BOOKS)) return false
        extensions.awaitLoaded()
        return extensions.canDecrypt(encryption)
    }

    private fun isOn(setting: String) = Utils.parseBool(settings.getString(setting), false)

    /**
     * @param use gets the decrypted book, which is deleted afterwards
     * @return null if it can't be decrypted
     */
    suspend fun <T> decryptForImport(encryption: BookEncryption, book: BookHandle, use: (File) -> T): T? =
        when (val result = decrypt(encryption, book, null, use)) {
            is Result.Decrypted -> result.value
            is Result.Failed -> null
        }

    /** Decrypts a book of the library and puts the unencrypted copy in its place. It keeps its id, position and bookmarks. */
    suspend fun decryptLibraryBook(storage: BookStorage, library: LibraryAccess, book: BookInfo): BookDecryptOutcome {
        val encryption = book.encryption
        val address = book.fileInfo.address
        // An extension would get the whole archive, and the book would take its place
        if (address == null || !encryption.isEncrypted || book.fileInfo.isArchive) return BookDecryptOutcome.Failure(DecryptFailure.Unsupported)
        if (!extensions.canDecrypt(encryption)) return BookDecryptOutcome.Failure(DecryptFailure.NoExtension)
        val copy = try {
            val opened = storage.open(address) as? OpenResult.Opened ?: return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
            opened.book.use { file -> decrypt(encryption!!, file, book) { plain -> plain.inputStream().use { storage.prepareCopy(it, plain.length()) } } }
        } catch (e: IOException) {
            log.error("cannot decrypt '$address'", e)
            return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
        }
        return when (copy) {
            is Result.Failed -> BookDecryptOutcome.Failure(copy.reason)
            is Result.Decrypted -> replace(storage, library, book, copy.value)
        }
    }

    /** Remembers what [decrypted] was made from. */
    fun recordSource(source: String, decrypted: String) = sources.record(source, decrypted)

    private sealed interface Result<out T> {
        class Decrypted<T>(val value: T) : Result<T>
        class Failed(val reason: DecryptFailure) : Result<Nothing>
    }

    private suspend fun <T> decrypt(encryption: BookEncryption, book: BookHandle, info: BookInfo?, use: (File) -> T): Result<T> {
        check(TaskQueues.current() == null) { "a book is decrypted on a queue that others may wait for" }
        temporary.mkdirs()
        val input = File.createTempFile("in-", ".tmp", temporary)
        val output = File(input.path.replaceAfterLast('.', "out"))
        try {
            // Also if it is a normal file: nobody can change it while it is read
            val size = book.stream().use { source -> input.outputStream().use { source.copyTo(it) } }
            if (size == 0L || size > MAX_BYTES) return Result.Failed(DecryptFailure.Damaged)
            return when (val result = extensions.decryptBook(encryption.schemeKey, input, output, info)) {
                is ExtensionDecryptResult.NotHandled -> {
                    log.info("no extension took this ${encryption.name} book")
                    Result.Failed(DecryptFailure.NoExtension)
                }
                is ExtensionDecryptResult.Failed -> {
                    log.info("${result.extensionId} cannot decrypt this ${encryption.name} book: ${result.reason}")
                    Result.Failed(failureOf(result.reason))
                }
                is ExtensionDecryptResult.Success ->
                    if (isPlainBook(output, shapeOf(input))) Result.Decrypted(use(output)) else Result.Failed(DecryptFailure.Damaged)
            }
        } finally {
            input.delete()
            output.delete()
        }
    }

    private suspend fun replace(storage: BookStorage, library: LibraryAccess, book: BookInfo, copy: PreparedCopy): BookDecryptOutcome {
        val updated = BookInfo(book)
        updated.encryption = BookEncryption.None
        updated.isFileMissing = false
        // The decrypted file is different from the encrypted one, so it gets its own fingerprint
        updated.fileInfo.fingerprint = copy.fingerprint
        val saved = storage.addOwnCopy(updated, copy) ?: return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
        saved.encryption = BookEncryption.None
        saved.isFileMissing = false
        book.extraData?.let { saved.extraData = it.copyOf() }
        if (!library.awaitSaveBookInfo(saved)) {
            saved.fileInfo.address?.let(storage::undoAdd)
            return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
        }
        val oldAddress = book.fileInfo.address!!
        val newPath = saved.fileInfo.pathNameWA.orEmpty()
        if (library.awaitCurrentBook() == oldAddress.toText()) library.awaitSetCurrentBook(newPath)
        sources.record(oldAddress.toText(), newPath)
        // No check can tell a real book from a convincing wreck every time, so the file a user cannot get again is kept
        if (storage.isOwn(oldAddress) && !storage.putAside(oldAddress, ENCRYPTED_ORIGINALS)) log.warn("cannot put '$oldAddress' aside, so it is left where it is")
        log.info("decrypted '${book.title ?: oldAddress}'")
        return BookDecryptOutcome.Success(saved)
    }

    /**
     * An extension is not trusted, so its answer is checked: a book that still looks encrypted, or that grew out of all
     * proportion, is thrown away.
     */
    private fun isPlainBook(file: File, expected: BookShape?): Boolean {
        if (!file.isFile || file.length() <= 0 || file.length() > MAX_BYTES) {
            log.warn("the extension wrote ${file.length()} bytes, which cannot be a book")
            return false
        }
        // An extension can write whatever it likes, and "not encrypted" is not the same as "a book": the detector calls
        // arbitrary bytes unencrypted, so the structure is what decides.
        val shape = shapeOf(file)
        if (shape == null) {
            log.warn("what the extension wrote is not a book")
            return false
        }
        if (expected != null && shape != expected) {
            log.warn("the extension turned a $expected into a $shape")
            return false
        }
        val detected = PlainFile(file).use { EncryptionDetector.detect(it.parts()) }
        if (detected == null || detected.isEncrypted) {
            log.warn("the decrypted book still looks encrypted (${detected ?: "damaged"})")
            return false
        }
        return true
    }

    private companion object {
        val log = SRLog.create("bookdecrypt")
        const val ENCRYPTED_ORIGINALS = "encrypted-originals"
        const val MAX_BYTES = 256L * 1024L * 1024L

        fun failureOf(reason: String): DecryptFailure = when (reason) {
            "missingKey" -> DecryptFailure.MissingKey
            "wrongKey" -> DecryptFailure.WrongKey
            "unsupported" -> DecryptFailure.Unsupported
            else -> DecryptFailure.Damaged
        }
    }
}

/** Without holding all of the file in memory. */
internal fun shapeOf(file: File): BookShape? = try {
    PlainFile(file).use { bookShapeOf(it.parts()) }
} catch (_: IOException) {
    null
}
