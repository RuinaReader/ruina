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

package org.eu.nl.syu.yareader.sync

import kotlinx.serialization.Serializable
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.FileStamp
import org.eu.nl.syu.yareader.library.OpenResult
import org.eu.nl.syu.yareader.library.SyncFolderRules
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.library.SyncFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import org.eu.nl.syu.yareader.engine.ReaderEngines

/** When books go to the user's other devices by themselves. */
enum class BookMode(val key: String) {
    Always("always"), OnWifi("wifi"),

    /** Only those that the user has picked. */
    Chosen("chosen");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: OnWifi
    }
}

/**
 * A book that a device could send.
 *
 * @property path below the folder for books.
 * @property isFree it goes to whoever misses it.
 * @property isChosen the user has picked it.
 */
@Serializable
data class SharedBook(val fingerprint: String, val path: String, val isFree: Boolean = false, val isChosen: Boolean = false)

/** The file of a book, which can be another one than last time. */
@Serializable
data class BookFile(val fingerprint: String, val size: Long = NOT_THERE, val hash: String = "") {
    companion object {
        const val NOT_THERE = -1L
    }
}

/** What the exchange with one other device needs to know about the books. */
interface SharedBooks {
    fun offered(): List<SharedBook>

    /** Those of [offered] that this device wants to have now, the most important first. */
    fun wanted(offered: List<SharedBook>): List<SharedBook>

    /** @return false if it already comes from another device. */
    fun claim(book: SharedBook): Boolean
    fun release(book: SharedBook)

    fun describe(fingerprint: String): BookFile
    fun read(file: BookFile, from: Long, size: Int): ByteArray?

    /** @return how much of it is already here, or null if there is no space for it. */
    fun begin(file: BookFile): Long?
    fun append(file: BookFile, from: Long, data: ByteArray)

    /** @return false if it can't be used. */
    fun finish(book: SharedBook, file: BookFile): Boolean

    fun show(book: SharedBook, share: Float, left: Int)
}

/**
 * The books of this device, for the direct connection.
 *
 * @param folder for books that have not arrived whole.
 */
class BookDelivery(
    private val folder: File,
    private val storage: BookStorage,
    private val mode: () -> BookMode,
    private val isMetered: () -> Boolean,
    private val onArrived: (SharedBook) -> Unit,
    private val onProgress: (Progress?) -> Unit,
    private val log: (String) -> Unit = {}
) : SharedBooks {
    /** What the library looked like after the last exchange. */
    class Shelf(
        /** The path of each book whose file is there. */
        val files: Map<String, String>,
        val states: Map<String, BookState>
    )

    /** @property left how many books there are still to come, with this one. */
    data class Progress(val name: String, val share: Float, val left: Int)

    @Serializable
    private data class Memory(
        /** What the user wants to have here, whatever was decided before. */
        val fetched: Set<String> = emptySet(),
        /** Where the books were put that have come this way. */
        val taken: Map<String, String> = emptyMap()
    )

    private val memoryFile = File(folder, "books.json")
    private var memory: Memory = try {
        if (memoryFile.exists()) SyncJson.decodeFromString(Memory.serializer(), memoryFile.readText()) else Memory()
    } catch (_: IllegalArgumentException) {
        Memory()
    }
    private val claimed = HashSet<String>()

    // A file is only read again when it has changed
    private val hashes = HashMap<String, Pair<FileStamp, String>>()

    @Volatile
    var shelf: Shelf? = null

    override fun offered(): List<SharedBook> {
        val shelf = shelf ?: return emptyList()
        val mode = mode()
        val isPaused = mode == BookMode.OnWifi && isMetered()
        return shelf.files.map { (fingerprint, path) ->
            SharedBook(fingerprint, path, isFree = mode != BookMode.Chosen && !isPaused, isChosen = !isPaused && shelf.states[fingerprint]?.chosen?.value == true)
        }
    }

    override fun wanted(offered: List<SharedBook>): List<SharedBook> {
        val shelf = shelf ?: return emptyList()
        if (!storage.hasLibrary) return emptyList()
        val mode = mode()
        val isPaused = mode == BookMode.OnWifi && isMetered()
        val memory = synchronized(this) { memory }
        fun isWanted(book: SharedBook): Boolean {
            if (book.fingerprint in shelf.files) return false
            if (book.fingerprint in memory.fetched) return true
            // It is here, but the library doesn't know it yet, or under another fingerprint
            if (memory.taken[book.fingerprint]?.let(::stampOf) != null) return false
            if (isPaused) return false
            val state = shelf.states[book.fingerprint]
            val isRemoved = state?.removed?.value == true
            if (book.isChosen) return !isRemoved || state.chosen.at > state.removed.at
            return book.isFree && mode != BookMode.Chosen && !isRemoved
        }
        return offered.filter { cleanPath(it.path) != null && isWanted(it) }.sortedBy { if (it.fingerprint in memory.fetched) 0 else if (it.isChosen) 1 else 2 }
    }

    /** The user wants these books on this device. */
    fun fetch(fingerprints: Collection<String>) = remember { it.copy(fetched = it.fetched + fingerprints) }

    val fetched: Set<String> get() = synchronized(this) { memory.fetched }

    override fun claim(book: SharedBook) = synchronized(claimed) { claimed.add(book.fingerprint) }

    override fun release(book: SharedBook) {
        synchronized(claimed) { claimed.remove(book.fingerprint) }
        onProgress(null)
    }

    override fun describe(fingerprint: String): BookFile {
        val path = shelf?.files?.get(fingerprint) ?: return BookFile(fingerprint)
        return try {
            val stamp = stampOf(path) ?: return BookFile(fingerprint)
            val hash = synchronized(hashes) { hashes[path] }?.takeIf { it.first == stamp }?.second
                ?: hashOf(path)?.also { synchronized(hashes) { hashes[path] = stamp to it } }
                ?: return BookFile(fingerprint)
            BookFile(fingerprint, stamp.size, hash)
        } catch (e: IOException) {
            log("cannot read a book: ${e.message}")
            BookFile(fingerprint)
        }
    }

    override fun read(file: BookFile, from: Long, size: Int): ByteArray? {
        if (from !in 0..file.size || size < 0 || describe(file.fingerprint) != file) return null
        val path = shelf?.files?.get(file.fingerprint) ?: return null
        val count = minOf(size.toLong(), file.size - from).toInt()
        if (count == 0) return ByteArray(0)
        return (storage.open(address(path)) as? OpenResult.Opened)?.book?.use { book ->
            book.parts().read(from, count)
        }
    }

    private fun address(path: String) = BookAddress.inLibrary("${SyncFolder.BOOKS}/$path")

    private fun stampOf(path: String): FileStamp? = storage.stampOf(address(path))

    private fun hashOf(path: String): String? = open(path, ::hashOf)

    private inline fun <T> open(path: String, read: (InputStream) -> T): T? =
        (storage.open(address(path)) as? OpenResult.Opened)?.book?.use { book -> book.stream().use(read) }

    /** @return the path that it has now. */
    private fun add(file: File, path: String): String {
        val place = storage.add(file, path.substringAfterLast('/'), BookStorage.Target.Library(path.substringBeforeLast('/', ""))).place
        return (place as BookAddress.Place.InLibrary).path.removePrefix("${SyncFolder.BOOKS}/")
    }

    private fun part(file: BookFile) = File(folder, "${file.hash}.part")

    override fun begin(file: BookFile): Long? {
        if (!HASH.matches(file.hash) || file.size !in 1..MAX_SIZE) return null
        if (!folder.isDirectory && !folder.mkdirs()) return null
        // What isn't wanted any more
        folder.listFiles { other -> other.name.endsWith(".part") && System.currentTimeMillis() - other.lastModified() > KEEP_PARTS_MS }?.forEach { it.delete() }
        val part = part(file)
        if (part.length() > file.size) part.delete()
        // It is there twice for a moment
        if (folder.usableSpace < 2 * file.size - part.length() + SPACE_LEFT) return null.also { log("not enough space for a book of ${file.size} bytes") }
        return part.length()
    }

    override fun append(file: BookFile, from: Long, data: ByteArray) = RandomAccessFile(part(file), "rw").use {
        it.seek(from)
        it.write(data)
    }

    override fun finish(book: SharedBook, file: BookFile): Boolean {
        val part = part(file)
        try {
            if (part.inputStream().use(::hashOf) != file.hash) return false.also { log("a book has not arrived whole") }
            val path = cleanPath(book.path) ?: return false
            // Syncthing may have been faster
            val isThere = stampOf(path)?.size == file.size && hashOf(path) == file.hash
            val name = if (isThere) path else add(part, path)
            remember { it.copy(fetched = it.fetched - book.fingerprint, taken = it.taken + (book.fingerprint to name)) }
        } finally {
            part.delete()
        }
        onArrived(book)
        return true
    }

    override fun show(book: SharedBook, share: Float, left: Int) = onProgress(Progress(book.path.substringAfterLast('/').substringBeforeLast('.'), share, left))

    @Synchronized
    private fun remember(change: (Memory) -> Memory) {
        memory = change(memory)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("cannot create $folder")
        val part = File(memoryFile.path + ".tmp")
        part.outputStream().use {
            it.write(SyncJson.encodeToString(Memory.serializer(), memory).toByteArray())
            it.fd.sync()
        }
        if (!part.renameTo(memoryFile)) throw IOException("cannot replace $memoryFile")
    }

    companion object {
        private val HASH = Regex("[0-9a-f]{64}")
        private const val MAX_SIZE = 2L * 1024 * 1024 * 1024
        private const val SPACE_LEFT = 50L * 1024 * 1024
        private const val KEEP_PARTS_MS = 14 * 24 * 3_600_000L

        /** @return null if it leads anywhere but to a book below the folder. */
        internal fun cleanPath(path: String): String? {
            val parts = path.split('/')
            val isClean = parts.size <= 12 && parts.all { part ->
                part.isNotBlank() && !part.startsWith('.') && !part.endsWith('.') && !part.endsWith(' ') &&
                    part.toByteArray().size <= 250 && part.none { it.isISOControl() || it in "\\:*?\"<>|" } &&
                    !RESERVED_WINDOWS_NAME.matches(part.substringBefore('.'))
            }
            return path.takeIf { isClean && SyncFolderRules.isBook(parts.last()) }
        }

        private val RESERVED_WINDOWS_NAME = Regex("^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$", RegexOption.IGNORE_CASE)

        internal fun hashOf(input: InputStream): String {
            val digest = ReaderEngines.newSha256()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val size = input.read(buffer)
                if (size < 0) break
                digest.update(buffer, 0, size)
            }
            return org.eu.nl.syu.yareader.sync.direct.PeerTalk.toHex(digest.digest())
        }
    }
}
