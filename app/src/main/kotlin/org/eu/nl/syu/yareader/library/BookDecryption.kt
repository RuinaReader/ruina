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
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitSetCurrentBook
import org.eu.nl.syu.yareader.extensions.ExtensionDecryptResult
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.isEncrypted

private val log = SRLog.create("bookdecrypt")

/**
 * Ruina itself cannot remove encryption from a book and holds no key. An extension can, if the
 * user has installed one; see EXTENSIONS.md. Everything here only moves bytes between the library
 * and whatever extension says it handles the scheme.
 */

private const val ENCRYPTED_ORIGINALS = "encrypted-originals"
private const val MAX_DECRYPT_BYTES = 256L * 1024L * 1024L

/** How the app names a scheme when it asks the extensions, e.g. "adobeAdept". */
internal val BookEncryption.schemeKey: String
    get() = name.replaceFirstChar { it.lowercase() }

/** Why a book was not decrypted. */
internal enum class DecryptFailure {
    /** No installed extension offered to remove this kind of encryption. */
    NoExtension,

    /** The extension has no key for this book yet. */
    MissingKey,
    WrongKey,
    Unsupported,
    Damaged
}

internal sealed class BookDecryptOutcome {
    data class Success(val book: BookInfo) : BookDecryptOutcome()
    data class Failure(val reason: DecryptFailure) : BookDecryptOutcome()
}

private fun failureOf(reason: String): DecryptFailure = when (reason) {
    "missingKey" -> DecryptFailure.MissingKey
    "wrongKey" -> DecryptFailure.WrongKey
    "unsupported" -> DecryptFailure.Unsupported
    else -> DecryptFailure.Damaged
}

/** Whether an installed extension offers to remove this kind of encryption. */
internal fun canDecryptBooks(context: Context, encryption: BookEncryption?): Boolean =
    encryption != null && encryption.isEncrypted &&
        encryption.schemeKey in ExtensionManager.get(context).decryptableSchemes()

/**
 * Whether this book will be decrypted on its own when it is imported.
 *
 * Waits for the extensions to be read from storage, which has not happened yet when an import
 * starts with the app. Must not be called on the main thread.
 */
internal fun canDecryptWithSavedKeys(context: Context, encryption: BookEncryption): Boolean {
    if (!shouldAutoDecryptBooks(context)) return false
    requireBackgroundThread()
    val manager = ExtensionManager.get(context)
    if (manager.extensions.value == null) runBlocking { manager.extensions.first { it != null } }
    return canDecryptBooks(context, encryption)
}

/**
 * Decrypting needs the main thread, because the scripts of the extensions run on it, so nothing
 * here may block it.
 */
private fun requireBackgroundThread() {
    check(!TaskQueues.main.isCurrent) {
        "a book cannot be decrypted from the main thread"
    }
    // The script of an extension needs the main thread, and the main thread sometimes waits for
    // BackgroundThread, so waiting for a script there can freeze the app for good
    check(!BackgroundThread.isCurrent) {
        "a book cannot be decrypted on BackgroundThread"
    }
}

/**
 * Decrypts a book while it is being imported, if that setting is on and an extension can.
 *
 * @return the unencrypted book, or null if it could not be decrypted.
 */
internal fun decryptBookWithSavedKeys(context: Context, encryption: BookEncryption, data: ByteArray): ByteArray? {
    requireBackgroundThread()
    if (!canDecryptWithSavedKeys(context, encryption)) return null
    if (data.size > MAX_DECRYPT_BYTES) return null
    return withTempFiles(context) { input, output ->
        input.writeBytes(data)
        val shape = bookShapeOf(ByteSource(data))
        val result = runBlocking {
            ExtensionManager.get(context).decryptBook(encryption.schemeKey, input, output, null)
        }
        if (result !is ExtensionDecryptResult.Success) {
            if (result is ExtensionDecryptResult.Failed) {
                log.info("${result.extensionId} cannot decrypt this ${encryption.name} book: ${result.reason}")
            } else {
                log.info("no extension took this ${encryption.name} book")
            }
            null
        } else {
            verifiedPlaintext(output, shape)
        }
    }
}

/**
 * Decrypts a book that is already in the library and replaces its file with the unencrypted copy.
 * The book keeps its id, reading position and bookmarks.
 */
internal suspend fun decryptLibraryBook(
    context: Context,
    dbServiceAccessor: DBServiceAccessor,
    book: BookInfo
): BookDecryptOutcome {
    requireBackgroundThread()
    val encryption = book.encryption
    if (encryption == null || !encryption.isEncrypted) return BookDecryptOutcome.Failure(DecryptFailure.Unsupported)
    if (book.fileInfo.isArchive) return BookDecryptOutcome.Failure(DecryptFailure.Unsupported)
    if (book.fileInfo.size > MAX_DECRYPT_BYTES) return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
    if (!canDecryptBooks(context, encryption)) return BookDecryptOutcome.Failure(DecryptFailure.NoExtension)

    val dir = File(context.cacheDir, "decrypt").apply { mkdirs() }
    val stamp = System.nanoTime()
    val input = File(dir, "in-$stamp")
    val output = File(dir, "out-$stamp")
    val plaintext: ByteArray
    try {
        if (!copyBookTo(context, book, input)) return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
        val shape = shapeOfFile(input)
        when (val result = ExtensionManager.get(context).decryptBook(encryption.schemeKey, input, output, book)) {
            is ExtensionDecryptResult.NotHandled -> return BookDecryptOutcome.Failure(DecryptFailure.NoExtension)
            is ExtensionDecryptResult.Failed -> {
                log.info("${result.extensionId} cannot decrypt '${book.title}': ${result.reason}")
                return BookDecryptOutcome.Failure(failureOf(result.reason))
            }
            is ExtensionDecryptResult.Success ->
                plaintext = verifiedPlaintext(output, shape)
                    ?: return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
        }
    } finally {
        input.delete()
        output.delete()
    }
    return storeDecryptedBook(context, dbServiceAccessor, book, plaintext)
}

/**
 * Which file of the sync folder each decrypted book was made from.
 *
 * The sync folder knows a book by the path of its file there, and a decrypted book lives in private
 * storage instead, so without this the encrypted file would look new at every sync: it would be read
 * and decrypted again each time, or added a second time when it could not be. With sync on, the decrypted
 * book then goes to the sync folder too, beside its source.
 */
internal object DecryptedSources {
    private const val PREFERENCES = "decrypted_sources"

    fun isSyncFolderPath(path: String) = BookAddress.parse(path).isInLibrary

    fun record(context: Context, source: String, decrypted: String) {
        if (!isSyncFolderPath(source)) return
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putString(BookAddress.parse(source).toNormalText(), decrypted)
            .apply()
    }

    /** The decrypted book has another address now. */
    fun moved(context: Context, from: BookAddress, to: BookAddress) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val sources = preferences.all.filter { (_, decrypted) -> decrypted == from.toText() }.keys
        if (sources.isNotEmpty()) preferences.edit().apply { sources.forEach { putString(it, to.toText()) } }.apply()
    }

    /**
     * @param libraryPaths the files of every book in the library.
     * @return the files of the sync folder whose decrypted book is still in the library.
     */
    fun stillInLibrary(context: Context, libraryPaths: Set<String>): Set<String> =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).all
            .filter { (_, decrypted) -> decrypted is String && decrypted in libraryPaths }
            .keys
}

/** Writes the decrypted book into the library in place of the encrypted one. */
private suspend fun storeDecryptedBook(
    context: Context,
    dbServiceAccessor: DBServiceAccessor,
    book: BookInfo,
    decrypted: ByteArray
): BookDecryptOutcome {
    val updated = BookInfo(book)
    updated.encryption = BookEncryption.None
    updated.isFileMissing = false
    // The decrypted file is different from the encrypted one, so it gets its own fingerprint
    updated.fileInfo.fingerprint = null
    val storage = context.bookStorage
    val saved = storage.addOwnCopy(updated, decrypted.inputStream(), decrypted.size.toLong())
        ?: return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
    saved.encryption = BookEncryption.None
    saved.isFileMissing = false
    book.extraData?.let { saved.extraData = it.copyOf() }
    if (!dbServiceAccessor.awaitSaveBookInfo(saved)) {
        saved.fileInfo.address?.let(storage::undoAdd)
        return BookDecryptOutcome.Failure(DecryptFailure.Damaged)
    }

    val oldPath = book.fileInfo.pathNameWA
    val newPath = saved.fileInfo.pathNameWA
    if (!oldPath.isNullOrEmpty() && !newPath.isNullOrEmpty() && dbServiceAccessor.awaitCurrentBook() == oldPath) {
        dbServiceAccessor.awaitSetCurrentBook(newPath)
    }
    if (!oldPath.isNullOrEmpty() && !newPath.isNullOrEmpty()) DecryptedSources.record(context, oldPath, newPath)
    keepOldLibraryCopy(context, oldPath, newPath)
    log.info("decrypted '${book.title ?: oldPath}'")
    return BookDecryptOutcome.Success(saved)
}

/**
 * An extension is not trusted, so its answer is checked: a book that still looks encrypted, or that
 * grew out of all proportion, is thrown away.
 */
private fun verifiedPlaintext(output: File, expected: BookShape?): ByteArray? {
    if (!output.isFile) return null
    if (output.length() <= 0 || output.length() > MAX_DECRYPT_BYTES) {
        log.warn("the extension wrote ${output.length()} bytes, which cannot be a book")
        return null
    }
    val data = try {
        output.readBytes()
    } catch (e: Exception) {
        log.error("cannot read what the extension wrote", e)
        return null
    } catch (_: OutOfMemoryError) {
        return null
    }
    // An extension can write whatever it likes, and "not encrypted" is not the same as "a book":
    // the detector calls arbitrary bytes unencrypted, so the structure is what decides.
    val shape = bookShapeOf(ByteSource(data))
    if (shape == null) {
        log.warn("what the extension wrote is not a book")
        return null
    }
    if (expected != null && shape != expected) {
        log.warn("the extension turned a $expected into a $shape")
        return null
    }
    val detected = EncryptionDetector.detect(ByteSource(data))
    if (detected == null || detected.isEncrypted) {
        log.warn("the decrypted book still looks encrypted (${detected ?: "damaged"})")
        return null
    }
    return data
}

/** Reads the shape of a file without holding all of it in memory. */
private fun shapeOfFile(file: File): BookShape? = try {
    RandomAccessFile(file, "r").use { handle ->
        bookShapeOf(ByteSource(handle.length()) { offset, count ->
            try {
                val buffer = ByteArray(count)
                handle.seek(offset)
                handle.readFully(buffer)
                buffer
            } catch (_: Exception) {
                null
            }
        })
    }
} catch (_: Exception) {
    null
}

private inline fun <T> withTempFiles(context: Context, body: (input: File, output: File) -> T): T {
    val dir = File(context.cacheDir, "decrypt").apply { mkdirs() }
    val stamp = System.nanoTime()
    val input = File(dir, "in-$stamp")
    val output = File(dir, "out-$stamp")
    return try {
        body(input, output)
    } finally {
        input.delete()
        output.delete()
    }
}

private fun copyBookTo(context: Context, book: BookInfo, destination: File): Boolean {
    val address = book.fileInfo.address ?: return false
    // An extension would get the whole archive, and the book would take its place
    if (address.entryInArchive != null && !address.isInLibrary) return false
    return context.bookStorage.read(address) { opened ->
        opened.stream().use { source -> destination.outputStream().use { source.copyTo(it) } }
    }.let { it != null && it > 0 }
}

/**
 * Puts the encrypted original aside instead of deleting it. No check can tell a real book from a
 * convincing wreck every time, so the file a user cannot get again is kept: if the decrypted copy
 * turns out to be rubbish, the book is still there.
 */
private fun keepOldLibraryCopy(context: Context, oldPath: String?, newPath: String?) {
    if (oldPath.isNullOrEmpty() || newPath.isNullOrEmpty()) return
    if (BookAddress.parse(oldPath).entryInArchive != null) return
    try {
        val booksDir = context.getDir("books", Context.MODE_PRIVATE)
        val oldFile = File(oldPath)
        if (!oldFile.isFile) return
        if (oldFile.canonicalPath == File(newPath).canonicalPath) return
        if (!oldFile.canonicalPath.startsWith(booksDir.canonicalPath + File.separator)) return
        val kept = File(booksDir, ENCRYPTED_ORIGINALS).apply { mkdirs() }
        val destination = File(kept, oldFile.name)
        if (oldFile.renameTo(destination)) {
            log.info("the encrypted original was kept at '${destination.path}'")
        } else {
            log.warn("cannot put '$oldPath' aside, so it is left where it is")
        }
    } catch (e: Exception) {
        log.warn("cannot put the old encrypted file '$oldPath' aside: $e")
    }
}
