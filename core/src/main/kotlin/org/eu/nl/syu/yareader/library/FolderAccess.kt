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

import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.engine.EngineInput

/** Only [NOT_THERE] says that a file is gone. */
enum class FileState { FOUND, NOT_THERE, NO_ACCESS }

/**
 * What is in a folder.
 *
 * @property path starts at the top of the [FolderAccess], as in "files/book.epub"
 * @property size null if it isn't known, as [modifiedAt]
 * @property platformId what the players of this platform understand, null if they take a path
 */
class FolderEntry(
    val path: String,
    val name: String,
    val isFolder: Boolean,
    val size: Long?,
    val modifiedAt: Long?,
    val platformId: String?,
)

/**
 * One folder, as this platform gives it. It knows no rules of the library, those are in [BookStorage]. Paths are relative to
 * it. Nothing here ever replaces a file.
 */
interface FolderAccess {
    /** @return null if it can't be read. That is not the same as an empty one. */
    fun list(path: String): List<FolderEntry>?

    fun find(path: String): FileState

    /** @return false also if that can't be told. */
    fun hasFolder(path: String): Boolean

    @Throws(IOException::class)
    fun open(path: String): BookHandle

    /** Also the folders above it. @return true if it is there now. */
    fun makeFolder(path: String): Boolean

    /** @return the normal path of what is there, or would be; null if there is none. */
    fun localFile(path: String): File?

    /**
     * Makes a file, and the folders for it. It is only seen under its name when it is complete, if this folder can do that.
     *
     * @param name if it is taken, also in capitals or small letters, the file gets another one
     * @param size of the [source]; if it turns out to be another one, there will be no file
     * @return the name that the file has
     */
    @Throws(IOException::class)
    fun create(folder: String, name: String, source: InputStream, size: Long? = null): String

    /**
     * Moves a file within this folder. If it has to be copied, the old one is only deleted when the new one is complete.
     *
     * @return the name that it has now, see [create]; null if it is still where it was
     */
    fun move(path: String, toFolder: String, name: String): String?

    /** Really deletes a file. @return true if this has done it. */
    fun delete(path: String): Boolean
}

/**
 * The files in a folder and in those below it.
 *
 * @property isComplete false if some folder couldn't be read
 * @property isStopped there may be more files, nobody has looked for them
 */
class FolderFiles(val files: List<FolderEntry>, val isComplete: Boolean, val isStopped: Boolean)

/** One folder that can't be read doesn't hide the files of the others. @param entersFolder doesn't get to see the top one. */
fun FolderAccess.allFiles(isStopRequested: () -> Boolean = { false }, entersFolder: (FolderEntry) -> Boolean = { true }): FolderFiles {
    val files = ArrayList<FolderEntry>()
    var isComplete = true
    val pending = ArrayDeque(listOf(""))
    // A link can lead back to a folder above it, and there would be no end
    val seen = HashSet<String>()
    while (pending.isNotEmpty()) {
        if (isStopRequested()) return FolderFiles(files, isComplete, isStopped = true)
        val path = pending.removeFirst()
        if (localFile(path)?.canonicalOrNull()?.let(seen::add) == false) continue
        val entries = list(path)
        if (entries == null) {
            SRLog.create("folderaccess").error("cannot read the folder '$path'")
            isComplete = false
            continue
        }
        for (entry in entries) if (!entry.isFolder) files.add(entry) else if (entersFolder(entry)) pending.add(entry.path)
    }
    return FolderFiles(files, isComplete, isStopped = false)
}

internal fun File.canonicalOrNull(): String? = try {
    canonicalPath
} catch (_: IOException) {
    null
}

/** "Dune.epub", "Dune (2).epub", … Names that only differ in capital letters or Unicode form are the same on shared storage. */
fun freeName(name: String, taken: Collection<String>): String {
    fun key(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase()
    val names = taken.mapTo(HashSet(), ::key)
    if (key(name) !in names) return name
    val ending = listOf(".fb2.zip", ".fb2.epub").firstOrNull { name.endsWith(it, ignoreCase = true) }?.length
        ?: name.lastIndexOf('.').takeIf { it > 0 }?.let { name.length - it } ?: 0
    val stem = name.dropLast(ending)
    return generateSequence(2) { it + 1 }.map { "$stem ($it)${name.takeLast(ending)}" }.first { key(it) !in names }
}

/** A name with a folder in it could lead out of the folder. */
fun checkFileName(name: String) {
    if (name.isBlank() || name == "." || name == ".." || '/' in name || '\u0000' in name) throw IOException("'$name' can't be the name of a file")
}

/** As [InputStream.copyTo], but what it can't trust is an error. @param size what is expected, null if that isn't known. */
@Throws(IOException::class)
fun copyChecked(source: InputStream, target: OutputStream, size: Long?): Long {
    val copied = source.copyTo(target, 64 * 1024)
    if (size != null && copied != size) throw IOException("$copied of $size bytes were copied")
    return copied
}

/** Files that are being copied. The dot keeps them out of the library. */
const val PART_PREFIX = ".ruina-"
const val PART_SUFFIX = ".tmp"

/** The file of a book that is open for reading. Whoever has opened it closes it, after the engine has loaded the book. */
interface BookHandle : Closeable {
    /** Of the file, not of a book in it. */
    val name: String

    /** The whole file, from its start. */
    @Throws(IOException::class)
    fun stream(): InputStream

    /** Single parts of it, without reading the rest if this platform can do that. */
    @Throws(IOException::class)
    fun parts(): ByteSource

    @Throws(IOException::class)
    fun forEngine(): EngineInput
}

/** A normal file. */
class PlainFile(val file: File, override val name: String = file.name) : BookHandle {
    private val input = FileInputStream(file)
    override fun stream(): InputStream = FileInputStream(file)
    override fun parts() = input.channel.parts()
    override fun forEngine() = EngineInput.OnDisk(file)
    override fun close() = input.close()
}

/** A folder with a normal path. */
class PlainFolder(private val root: File) : FolderAccess {

    override fun list(path: String): List<FolderEntry>? {
        val folder = file(path) ?: return null
        val prefix = path.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        return folder.listFiles()?.map {
            FolderEntry(prefix + it.name, it.name, it.isDirectory, it.length(), it.lastModified(), platformId = null)
        }
    }

    override fun find(path: String): FileState = file(path)?.state(root) ?: FileState.NO_ACCESS

    override fun hasFolder(path: String) = file(path)?.isDirectory == true

    override fun open(path: String): BookHandle = PlainFile(file(path) ?: throw FileNotFoundException(path))

    override fun makeFolder(path: String): Boolean = try {
        folderFor(path).isDirectory
    } catch (e: IOException) {
        log.error("cannot create the folder '$path'", e)
        false
    }

    override fun localFile(path: String): File? = file(path)

    override fun create(folder: String, name: String, source: InputStream, size: Long?): String {
        checkFileName(name)
        return finish(prepare(folder, source, size), folder, name)
    }

    /** The first half of [create]: a file that nobody sees yet. [finish] it, or delete it. */
    @Throws(IOException::class)
    fun prepare(folder: String, source: InputStream, size: Long? = null): File {
        val parent = folderFor(folder)
        deleteOldParts(parent)
        val part = File.createTempFile(PART_PREFIX, PART_SUFFIX, parent)
        var isComplete = false
        try {
            FileOutputStream(part).use {
                copyChecked(source, it, size)
                // Without this, a full disk or a power failure can leave a file that only looks complete
                it.fd.sync()
            }
            isComplete = true
            return part
        } finally {
            if (!isComplete) part.delete()
        }
    }

    /** Gives a file of [prepare] its [name], or another one if that is taken. @return the name that it has. */
    @Throws(IOException::class)
    fun finish(part: File, folder: String, name: String): String = try {
        checkFileName(name)
        give(part, folderFor(folder), name) ?: throw IOException("cannot rename the copy of $name")
    } finally {
        part.delete()
    }

    override fun move(path: String, toFolder: String, name: String): String? {
        val source = file(path)?.takeIf { it.isFile } ?: return null
        try {
            checkFileName(name)
            give(source, folderFor(toFolder), name)?.let { return it }
            // Another disk, for example. Now it needs the space twice
            val copy = FileInputStream(source).use { create(toFolder, name, it, source.length()) }
            if (source.delete() || !source.exists()) return copy
            File(file(toFolder), copy).delete()
        } catch (e: IOException) {
            log.error("cannot move '$path' to '$toFolder'", e)
        }
        return null
    }

    override fun delete(path: String): Boolean = file(path)?.let { it.isFile && it.delete() } == true

    /**
     * Gives [source] a free name in [folder].
     *
     * Renaming replaces a file of that name without a word, and another program may just have made one. So the name is taken
     * first, by an empty file, which is the only thing that can be replaced then.
     *
     * @return null if it can't be renamed
     */
    private fun give(source: File, folder: File, name: String): String? {
        val taken = folder.list()?.toMutableList() ?: throw IOException("cannot read $folder")
        while (true) {
            val free = freeName(name, taken)
            val target = File(folder, free)
            // False if somebody was faster
            if (target.createNewFile()) {
                if (source.renameTo(target)) return free
                if (target.length() == 0L) target.delete()
                return null
            }
            taken.add(free)
        }
    }

    private fun folderFor(path: String): File {
        val folder = file(path) ?: throw IOException("'$path' is outside of the folder")
        // Not the root: without it, this is the place of a drive that isn't there
        if (!root.isDirectory) throw IOException("$root is not there")
        if (!folder.isDirectory && !folder.mkdirs() && !folder.isDirectory) throw IOException("cannot create $folder")
        return folder
    }

    /** Of copies that were interrupted because the app was killed. It looks at the whole folder, so not for each copy. */
    private fun deleteOldParts(folder: File) {
        val now = System.nanoTime()
        val last = cleaned.put(folder.path, now)
        if (last != null && now - last < 60 * 60 * 1_000_000_000L) return
        val yesterday = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        folder.listFiles { file -> file.name.startsWith(PART_PREFIX) && file.name.endsWith(PART_SUFFIX) }
            ?.forEach { if (it.isFile && it.lastModified() < yesterday) it.delete() }
    }

    /** @return null if [path] leads out of this folder. */
    private fun file(path: String): File? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        return if (".." in parts) null else if (parts.isEmpty()) root else File(root, parts.joinToString("/"))
    }

    private companion object {
        val log = SRLog.create("plainfolder")

        /** When [deleteOldParts] has looked at a folder. */
        val cleaned = ConcurrentHashMap<String, Long>()
    }
}

/**
 * A file is gone if the folder where it was can be read and doesn't have it.
 *
 * @param root folders below it can be gone too. Without it, a missing folder may as well be a card that was taken out.
 */
internal fun File.state(root: File? = null): FileState {
    if (isFile) return if (canRead()) FileState.FOUND else FileState.NO_ACCESS
    var folder = parentFile
    while (folder != null && folder != root && root != null && !folder.exists()) folder = folder.parentFile
    // Not canRead(): that is also true for folders that Android doesn't let the app list
    return if (folder?.list() != null) FileState.NOT_THERE else FileState.NO_ACCESS
}

/** From the start, wherever others are reading in the same file. */
fun FileChannel.stream(): InputStream = object : InputStream() {
    private var place = 0L

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) == 1) one[0].toInt() and 0xFF else -1
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int =
        if (len == 0) 0 else read(ByteBuffer.wrap(b, off, len), place).also { if (it > 0) place += it }

    override fun available(): Int = (size() - place).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}

fun FileChannel.parts() = ByteSource(size()) { offset, count ->
    val buffer = ByteBuffer.allocate(count)
    while (buffer.hasRemaining() && read(buffer, offset + buffer.position()) > 0) Unit
    if (buffer.hasRemaining()) null else buffer.array()
}
