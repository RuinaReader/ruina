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

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Utils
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
    /** @property isShared whether the shared folder has it, and not an older one. */
    class Entry(val name: String, val stamp: String, val isShared: Boolean = true, private val open: () -> InputStream?) {
        val isStatus: Boolean get() = STATUS_FILE.matches(name)

        fun readBytes(): ByteArray? = open()?.use { it.readBytes() }
        fun read(): String? = readBytes()?.toString(Charsets.UTF_8)
    }

    /** Whether there is a folder for books. */
    val hasBooks: Boolean get() = true

    /** The status files, and the pictures of series. */
    fun list(): List<Entry>

    @Throws(IOException::class)
    fun write(name: String, content: ByteArray)

    fun delete(name: String): Boolean

    /**
     * Copies a book into the folder.
     * @param name may begin with folders below it.
     * @return the name it has there.
     */
    @Throws(IOException::class)
    fun addBook(source: File, name: String): String

    fun deleteBook(name: String)

    fun openBook(name: String): InputStream?

    /** @return the time and the size of a book, or null if it isn't there. */
    fun stampOf(name: String): Pair<Long, Long>?

    companion object {
        /** @return null if there is no folder that can be used. */
        fun open(context: Context, treeUri: Uri): SyncStore? {
            SyncFolder.path(context, treeUri)?.let { root ->
                val books = File(root, SyncFolder.BOOKS)
                if ((books.isDirectory || books.mkdirs()) && books.canWrite()) return FileStore(books)
            }
            val root = DocumentFile.fromTreeUri(context, treeUri)?.takeIf { it.canWrite() } ?: return null
            val books = root.findFile(SyncFolder.BOOKS) ?: root.createDirectory(SyncFolder.BOOKS) ?: return null
            return DocumentStore(context, books)
        }

        /** "Dune.epub", "Dune (2).epub", … */
        internal fun freeName(name: String, isTaken: (String) -> Boolean): String {
            if (!isTaken(name)) return name
            val ending = listOf(".fb2.zip", ".fb2.epub").firstOrNull { name.endsWith(it, ignoreCase = true) }?.length
                ?: name.lastIndexOf('.').takeIf { it > 0 }?.let { name.length - it } ?: 0
            val stem = name.dropLast(ending)
            return generateSequence(2) { it + 1 }.map { "$stem ($it)${name.takeLast(ending)}" }.first { !isTaken(it) }
        }
    }
}

/** With the path of the folder. A file appears under its name only when it is complete. */
internal class FileStore(private val books: File) : SyncStore {
    private val status = File(books, SyncFolder.STATUS)
    private val log = SRLog.create("syncstore")

    override fun list() = status.listFiles { file -> file.isFile && isOurs(file.name) }.orEmpty()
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

    override fun addBook(source: File, name: String): String {
        val free = SyncStore.freeName(name) { File(books, it).exists() }
        val folder = File(books, free).parentFile!!
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("cannot create $folder")
        val part = File(folder, ".${free.substringAfterLast('/')}.tmp")
        try {
            source.inputStream().use { input ->
                part.outputStream().use {
                    input.copyTo(it)
                    it.fd.sync()
                }
            }
            if (!part.renameTo(File(books, free))) throw IOException("cannot rename the copy of $name")
        } finally {
            part.delete()
        }
        return free
    }

    override fun deleteBook(name: String) {
        File(books, name).delete()
    }

    override fun openBook(name: String): InputStream = File(books, name).inputStream()

    override fun stampOf(name: String) = File(books, name).takeIf { it.isFile }?.let { it.lastModified() to it.length() }
}

/** For a folder that the app only knows by its address. */
private class DocumentStore(private val context: Context, private val books: DocumentFile) : SyncStore {
    private val resolver = context.contentResolver

    override fun list(): List<SyncStore.Entry> = books.findFile(SyncFolder.STATUS)?.listFiles().orEmpty().mapNotNull { file ->
        val name = file.name?.takeIf(::isOurs) ?: return@mapNotNull null
        SyncStore.Entry(name, "${file.lastModified()}:${file.length()}") { resolver.openInputStream(file.uri) }
    }

    override fun write(name: String, content: ByteArray) {
        val type = if (name.endsWith(".jpg")) "image/jpeg" else "application/json"
        val folder = books.findFile(SyncFolder.STATUS) ?: books.createDirectory(SyncFolder.STATUS)
            ?: throw IOException("cannot create the folder")
        val file = folder.findFile(name) ?: folder.createFile(type, name) ?: throw IOException("cannot create $name")
        val output = resolver.openOutputStream(file.uri, "wt") ?: throw IOException("cannot write $name")
        output.use { it.write(content) }
    }

    override fun delete(name: String) = books.findFile(SyncFolder.STATUS)?.findFile(name)?.delete() ?: false

    override fun addBook(source: File, name: String): String {
        // Making folders this way is slow and seldom needed
        val free = SyncStore.freeName(name.substringAfterLast('/')) { books.findFile(it) != null }
        val file = books.createFile("application/octet-stream", free) ?: throw IOException("cannot create $free")
        try {
            val output = resolver.openOutputStream(file.uri) ?: throw IOException("cannot write $free")
            output.use { out -> source.inputStream().use { Utils.copyStreamData(it, out) } }
        } catch (e: IOException) {
            file.delete()
            throw e
        }
        return file.name ?: free
    }

    override fun deleteBook(name: String) {
        find(name)?.delete()
    }

    override fun openBook(name: String): InputStream? = find(name)?.let { resolver.openInputStream(it.uri) }

    override fun stampOf(name: String) = find(name)?.takeIf { it.isFile }?.let { it.lastModified() to it.length() }

    private fun find(name: String): DocumentFile? = name.split('/').fold(books as DocumentFile?) { folder, part -> folder?.findFile(part) }
}

/** Not the copies that a sync program makes when it finds two versions of a file. */
internal fun isOurs(name: String) = STATUS_FILE.matches(name) || PictureName.parse(name) != null

private val STATUS_FILE = Regex("[0-9a-f]{8,}\\.json")
