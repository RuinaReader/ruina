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
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import org.eu.nl.syu.yareader.engine.EngineInput

/** Only [NOT_THERE] says that a file is gone. */
enum class FileState { FOUND, NOT_THERE, NO_ACCESS }

/** One folder, as this platform gives it. It knows no rules of the library, those are in [BookStorage]. Paths are relative to it. */
interface FolderAccess {
    fun find(path: String): FileState

    /** @return false also if that can't be told. */
    fun hasFolder(path: String): Boolean

    @Throws(IOException::class)
    fun open(path: String): BookHandle
}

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
class PlainFile(private val file: File) : BookHandle {
    private val input = FileInputStream(file)
    override val name: String get() = file.name
    override fun stream(): InputStream = FileInputStream(file)
    override fun parts() = input.channel.parts()
    override fun forEngine() = EngineInput.OnDisk(file)
    override fun close() = input.close()
}

/** A folder with a normal path. */
class PlainFolder(private val root: File) : FolderAccess {

    override fun find(path: String): FileState = File(root, path).state(root)

    override fun hasFolder(path: String) = File(root, path).isDirectory

    override fun open(path: String): BookHandle = PlainFile(File(root, path))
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

internal fun FileChannel.parts() = ByteSource(size()) { offset, count ->
    val buffer = ByteBuffer.allocate(count)
    while (buffer.hasRemaining() && read(buffer, offset + buffer.position()) > 0) Unit
    if (buffer.hasRemaining()) null else buffer.array()
}
