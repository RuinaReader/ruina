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
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookAddress.Place

sealed interface OpenResult {
    class Opened(val book: BookHandle) : OpenResult
    data object NotThere : OpenResult
    data object NoAccess : OpenResult
    class Failed(val cause: Exception) : OpenResult
}

enum class DeleteResult {
    DONE,

    /** The file is still where it was. */
    FAILED,

    /** It belongs neither to the library folder nor to the app. */
    LEFT_ALONE,
}

/**
 * The books in the library folder.
 *
 * @property isComplete false if some folder couldn't be read
 * @property isStopped there may be more books, nobody has looked for them
 */
class LibraryScan(val books: List<FolderEntry>, val isComplete: Boolean, val isStopped: Boolean) {
    /**
     * If not, nothing may be concluded from what is absent. A folder without any book is more likely to be the wrong one, or
     * the place of a drive that isn't there, than one where everything was deleted.
     */
    val isConclusive: Boolean get() = isComplete && !isStopped && books.isNotEmpty()
}

/** Reads all of it. As the engine writes the fingerprint of a file. */
internal fun fingerprintOf(source: InputStream): String {
    val digest = ReaderEngines.newSha256()
    val buffer = ByteArray(64 * 1024)
    while (true) digest.update(buffer, 0, source.read(buffer).takeIf { it > 0 } ?: return digest.toFingerprint())
}

// Without format(): that takes longer than the hash of a small book
private fun MessageDigest.toFingerprint() = digest().joinTo(StringBuilder("sha256:"), "") { byte ->
    String(charArrayOf(HEX[byte.toInt() shr 4 and 15], HEX[byte.toInt() and 15]))
}.toString()

private const val HEX = "0123456789abcdef"

/** To notice when a file has changed. */
data class FileStamp(val modifiedAt: Long, val size: Long)

/** @property fingerprint as the engine would write it. Only if the file is an archive, the book in it has another one. */
class PreparedCopy internal constructor(val file: File, val fingerprint: String)

/**
 * Finds, opens, adds, moves and deletes the files of books, wherever they are. No file is ever replaced by another. Not for the main thread: it can take a while.
 *
 * @param ownFolder the copies that belong to the app.
 * @param library the folder of the user, null if none has been chosen.
 * @param outside opens what another app has given, where there is such a thing.
 * @param mayLookAt whether the app is allowed to know which files are there, outside of its own folder.
 * @property trash remembers which books are in the folder of the deleted ones.
 */
class BookStorage(
    private val ownFolder: File,
    private val library: () -> FolderAccess?,
    private val outside: ((address: String) -> BookHandle)? = null,
    private val mayLookAt: (File) -> Boolean = { true },
    val trash: Trash? = null,
) {
    sealed interface Target {
        /** The app's own folder: for copied, opened and decrypted books. */
        data object Own : Target

        /** The folder for books in the library folder, or [folder] in it. */
        data class Library(val folder: String = "") : Target
    }

    /** Whether there is a folder of the user, with one for books in it. */
    val hasLibrary: Boolean get() = library()?.hasFolder(SyncFolder.BOOKS) == true

    fun find(address: BookAddress): FileState = when (val place = address.place) {
        is Place.InLibrary -> library()?.let { findInLibrary(it, place.path) } ?: FileState.NO_ACCESS
        is Place.OnDevice -> findOnDevice(File(place.path))
        // It is never known to be gone: another app may only not give it any more
        is Place.FromOutside -> try {
            openFromOutside(place.address).close()
            FileState.FOUND
        } catch (_: IOException) {
            FileState.NO_ACCESS
        }
        is Place.Nowhere, is Place.Left -> FileState.NOT_THERE
    }

    fun open(address: BookAddress): OpenResult = try {
        OpenResult.Opened(
            when (val place = address.place) {
                is Place.InLibrary -> openInLibrary(library() ?: return OpenResult.NoAccess, place.path)
                is Place.OnDevice -> PlainFile(File(place.path))
                is Place.FromOutside -> openFromOutside(place.address)
                is Place.Nowhere, is Place.Left -> return OpenResult.NotThere
            }
        )
    } catch (e: IOException) {
        // Only now is it worth the time to find out why
        when (find(address)) {
            FileState.NOT_THERE -> OpenResult.NotThere
            FileState.NO_ACCESS -> OpenResult.NoAccess
            FileState.FOUND -> OpenResult.Failed(e)
        }
    }

    /** @return null if no such file is in the library folder, or that can't be told. */
    fun stampOf(address: BookAddress): FileStamp? {
        val path = (address.place as? Place.InLibrary)?.path ?: return null
        val folder = library() ?: return null
        for (candidate in candidates(path)) {
            folder.localFile(candidate)?.takeIf { it.isFile && it.canRead() }?.let { return FileStamp(it.lastModified(), it.length()) }
            val entry = folder.list(candidate.substringBeforeLast('/', ""))?.firstOrNull { it.path == candidate && !it.isFolder } ?: continue
            return entry.size?.let { FileStamp(entry.modifiedAt ?: 0L, it) }
        }
        return null
    }

    /** For those who read once and don't care why that isn't possible. */
    fun <T> read(address: BookAddress, use: (BookHandle) -> T): T? {
        try {
            when (val result = open(address)) {
                is OpenResult.Opened -> return result.book.use(use)
                is OpenResult.Failed -> log.error("cannot open '$address'", result.cause)
                else -> log.warn("cannot open '$address': $result")
            }
        } catch (e: IOException) {
            log.error("cannot read '$address'", e)
        } catch (_: OutOfMemoryError) {
            log.error("'$address' is too big for the memory of this device")
        }
        return null
    }

    /**
     * Makes a copy of a book. It is there completely or not at all.
     *
     * @param wishedName if there is such a file already, it gets another one
     * @param size of the [source], if it is known
     */
    @Throws(IOException::class)
    fun add(source: InputStream, wishedName: String, target: Target, size: Long? = null): BookAddress = when (target) {
        is Target.Own -> ownAddress(ownFolder().create("", wishedName, source, size))
        is Target.Library -> {
            val folder = libraryForBooks()
            val path = libraryPath(target)
            BookAddress.inLibrary("$path/${folder.create(path, wishedName, source, size)}")
        }
    }

    /**
     * Makes a copy that belongs to the app, but doesn't have its name yet: that is only known when the book was read.
     * It is given to [add], or to [discard].
     */
    @Throws(IOException::class)
    fun prepareCopy(source: InputStream, size: Long? = null): PreparedCopy {
        val digest = ReaderEngines.newSha256()
        val file = ownFolder().prepare("", DigestInputStream(source, digest), size)
        return PreparedCopy(file, digest.toFingerprint())
    }

    @Throws(IOException::class)
    fun add(copy: PreparedCopy, wishedName: String): BookAddress = ownAddress(ownFolder().finish(copy.file, "", wishedName))

    fun discard(copy: PreparedCopy) {
        copy.file.delete()
    }

    /** Moves one of the app's own copies to a [folder] beside them, where no book looks for it. @return false if it stays. */
    fun putAside(address: BookAddress, folder: String): Boolean {
        val path = (address.place as? Place.OnDevice)?.let { ownPath(File(it.path)) } ?: return false
        return ownFolder().move(path, folder, path.substringAfterLast('/')) != null
    }

    private fun ownFolder(): PlainFolder {
        if (!ownFolder.isDirectory && !ownFolder.mkdirs() && !ownFolder.isDirectory) throw IOException("cannot create $ownFolder")
        return PlainFolder(ownFolder)
    }

    @Throws(IOException::class)
    fun add(source: File, wishedName: String, target: Target): BookAddress =
        FileInputStream(source).use { add(it, wishedName, target, source.length()) }

    /**
     * Takes the file of a book out of the library. From the library folder it goes to the folder "removed", where the user
     * can find it; the app's own copies are really deleted, since nobody else could ever do that.
     *
     * @param title of the book, for the list of deleted ones
     */
    fun delete(address: BookAddress, title: String? = null): DeleteResult = when (val place = address.place) {
        is Place.InLibrary -> removeFromLibrary(place.path, title)
        is Place.OnDevice -> {
            val file = File(place.path)
            val own = ownPath(file)
            // A file that the library folder only has by its path, and not as one of its books, isn't touched
            val inLibrary = if (own == null) addressOf(file).place as? Place.InLibrary else null
            when {
                own != null -> if (!file.exists() || PlainFolder(ownFolder).delete(own)) DeleteResult.DONE else DeleteResult.FAILED
                inLibrary?.path?.startsWith("${SyncFolder.BOOKS}/") == true -> removeFromLibrary(inLibrary.path, title)
                else -> DeleteResult.LEFT_ALONE
            }
        }
        is Place.FromOutside, is Place.Nowhere, is Place.Left -> DeleteResult.LEFT_ALONE
    }

    private fun removeFromLibrary(path: String, title: String?): DeleteResult {
        val folder = library() ?: return DeleteResult.FAILED
        return when (findInLibrary(folder, path)) {
            // That is what was wanted
            FileState.NOT_THERE -> DeleteResult.DONE
            FileState.NO_ACCESS -> DeleteResult.FAILED
            FileState.FOUND -> {
                val found = candidates(path).first { folder.find(it) != FileState.NOT_THERE }
                val size = stampOf(BookAddress.inLibrary(found))?.size ?: 0L
                val name = folder.move(found, SyncFolder.REMOVED, found.substringAfterLast('/'))
                if (name != null) log.info("'$found' is '${SyncFolder.REMOVED}/$name' now") else log.error("cannot move '$found' to '${SyncFolder.REMOVED}'")
                if (name != null) trash?.add(name, found.removePrefix("${SyncFolder.BOOKS}/"), title, size)
                if (name != null) DeleteResult.DONE else DeleteResult.FAILED
            }
        }
    }

    /** Whether a book of the [trash] is still there. */
    internal fun findDeleted(name: String): FileState = library()?.find("${SyncFolder.REMOVED}/$name") ?: FileState.NO_ACCESS

    /** Puts a deleted book back to [path], or beside it if there is another one by now. It still has to be added to the library. */
    internal fun bringBack(name: String, path: String): Boolean {
        val folder = library()?.takeIf { it.hasFolder(SyncFolder.BOOKS) } ?: return false
        val target = libraryPath(Target.Library(path.substringBeforeLast('/', "")))
        return folder.move("${SyncFolder.REMOVED}/$name", target, path.substringAfterLast('/')) != null
    }

    internal fun deleteForGood(name: String): Boolean = library()?.delete("${SyncFolder.REMOVED}/$name") == true

    /** Really deletes a file that [add] has just made, if it can't be used. Nothing goes to "removed". */
    fun undoAdd(address: BookAddress) {
        val isDeleted = when (val place = address.place) {
            is Place.InLibrary -> library()?.delete(place.path) == true
            is Place.OnDevice -> ownPath(File(place.path))?.let { PlainFolder(ownFolder).delete(it) } == true
            else -> false
        }
        if (!isDeleted) log.warn("'$address' can't be used, but it stays behind")
    }

    /** All books in the library folder. @return null if no folder has been chosen. */
    fun scan(isStopRequested: () -> Boolean = { false }): LibraryScan? {
        val folder = library() ?: return null
        val found = folder.allFiles(isStopRequested) { SyncFolderRules.shouldScanFolder(it.name, isTopLevel = '/' !in it.path) }
        return LibraryScan(found.files.filter { SyncFolderRules.isBook(it.name) }, found.isComplete, found.isStopped)
    }

    /** For a path from outside: below the library folder it is one of its files, whose address is the same on all devices. */
    fun addressOf(file: File): BookAddress {
        val root = library()?.localFile("")
        val inside = root?.let { file.pathBelow(it) }
        return if (inside == null) BookAddress(Place.OnDevice(file.path)) else BookAddress.inLibrary(inside)
    }

    /** The same as [address], written so that it also means something to other devices if it is in the library folder. */
    fun portable(address: BookAddress): BookAddress {
        val place = address.place
        // Of an archive in the library folder only one book is known, and the engine chooses it
        return if (place is Place.OnDevice && address.entryInArchive == null) addressOf(File(place.path)) else address
    }

    /** Whether it is a copy that belongs to the app. */
    fun isOwn(address: BookAddress): Boolean = (address.place as? Place.OnDevice)?.let { ownPath(File(it.path)) } != null

    private fun ownPath(file: File): String? = file.pathBelow(ownFolder)

    private fun ownAddress(name: String) = BookAddress(Place.OnDevice(File(ownFolder, name).absolutePath))

    private fun libraryPath(target: Target.Library) =
        (listOf(SyncFolder.BOOKS) + target.folder.split('/').filter { it.isNotEmpty() }).joinToString("/")

    /** Its folder for books is only made when the user chooses it. Without that, a drive may not be there. */
    private fun libraryForBooks(): FolderAccess =
        library()?.takeIf { it.hasFolder(SyncFolder.BOOKS) } ?: throw IOException("the library folder can't be used")

    private fun findInLibrary(folder: FolderAccess, path: String): FileState {
        for (candidate in candidates(path)) {
            val state = folder.find(candidate)
            if (state != FileState.NOT_THERE) return state
        }
        // Without it, this may be the empty place of a drive that isn't there
        return if (folder.hasFolder(SyncFolder.BOOKS)) FileState.NOT_THERE else FileState.NO_ACCESS
    }

    private fun openInLibrary(folder: FolderAccess, path: String): BookHandle {
        var failure: IOException? = null
        for (candidate in candidates(path)) {
            try {
                return folder.open(candidate)
            } catch (e: IOException) {
                if (failure == null) failure = e
            }
        }
        throw failure!!
    }

    /** A book that is listed below "files" may lie directly in the chosen folder. */
    private fun candidates(path: String) = listOf(path, path.removePrefix("${SyncFolder.BOOKS}/")).distinct()

    private fun findOnDevice(file: File): FileState {
        val state = file.state()
        return when {
            state == FileState.FOUND -> state
            ownPath(file) != null -> if (file.exists()) FileState.NO_ACCESS else FileState.NOT_THERE
            // To an app without permission, the files of others look as if they were not there
            !mayLookAt(file) -> FileState.NO_ACCESS
            else -> state
        }
    }

    private fun openFromOutside(address: String): BookHandle =
        outside?.invoke(address) ?: throw IOException("there are no other apps that give files")

    private companion object {
        val log = SRLog.create("bookstorage")
    }
}

/** @return the way from [folder] to this file, also if one of them is written with a link; null if it isn't in there. */
private fun File.pathBelow(folder: File): String? {
    fun below(file: String, folder: String) = file.takeIf { it.startsWith("$folder/") }?.substring(folder.length + 1)
    val path = absoluteFile.path
    // The name itself is kept: it may be a link to somewhere else
    return below(path, folder.absoluteFile.path)?.takeIf { ".." !in it.split('/') }
        ?: below("${parentFile?.canonicalOrNull() ?: return null}/$name", folder.canonicalOrNull() ?: return null)?.takeIf { ".." !in it.split('/') }
}
