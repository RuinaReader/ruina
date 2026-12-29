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

import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.library.SyncFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

/**
 * The files in the folder that all devices share. How they get from one device to another is not our
 * business: that is done by Syncthing, or by any other program that keeps folders the same.
 */
interface SyncStore {
    /** @property isShared whether the shared folder has it, and not only this device. */
    class Entry(val name: String, val stamp: String, val isShared: Boolean = true, private val open: () -> InputStream?) {
        val isStatus: Boolean get() = STATUS_FILE.matches(name)

        fun readBytes(): ByteArray? = open()?.use { it.readBytes() }
        fun read(): String? = readBytes()?.toString(Charsets.UTF_8)
    }

    /** The status files, and the pictures of series. */
    fun list(): List<Entry>

    @Throws(IOException::class)
    fun write(name: String, content: ByteArray)

    fun delete(name: String): Boolean

    companion object {
        /** Whether a file of this name belongs to this. Not the copies that a sync program makes when it finds two versions of a file. */
        fun isOurs(name: String) = STATUS_FILE.matches(name) || PictureName.parse(name) != null

        /**
         * @param root the library folder
         * @return null if it can't be used. Its folder for books is only made when the user chooses it: without that, this may be
         * the place of a drive that isn't there.
         */
        fun inFolder(root: File): SyncStore? = File(root, SyncFolder.BOOKS).takeIf { it.isDirectory && it.canWrite() }?.let(::FileStore)
    }
}

/** With the path of the folder. A file appears under its name only when it is complete. */
internal class FileStore(private val books: File) : SyncStore {
    private val status = File(books, SyncFolder.STATUS)
    private val log = SRLog.create("syncstore")

    override fun list() = status.listFiles { file -> file.isFile && SyncStore.isOurs(file.name) }.orEmpty()
        .map { file -> SyncStore.Entry(file.name, "${file.lastModified()}:${file.length()}") { file.inputStream() } }

    override fun write(name: String, content: ByteArray) {
        if (!status.isDirectory && !status.mkdirs()) throw IOException("cannot create $status")
        val part = File(status, ".$name.tmp")
        part.outputStream().use {
            it.write(content)
            it.fd.sync()
        }
        val file = File(status, name)
        if (!part.renameTo(file)) {
            part.delete()
            throw IOException("cannot replace $name")
        }
        rewriteLastByte(file)
    }

    /**
     * On newer versions of Android a program that watches the folder is not told that a file was replaced, only that
     * one was written to. Syncthing would find the change an hour later, with its next look at the whole folder.
     */
    private fun rewriteLastByte(file: File) {
        try {
            RandomAccessFile(file, "rw").use {
                if (it.length() == 0L) return
                it.seek(it.length() - 1)
                val last = it.read()
                it.seek(it.length() - 1)
                it.write(last)
            }
        } catch (e: IOException) {
            log.error("$file is saved, but other programs may notice it late", e)
        }
    }

    override fun delete(name: String) = File(status, name).delete()
}

private val STATUS_FILE = Regex("[0-9a-f]{8,}\\.json")
