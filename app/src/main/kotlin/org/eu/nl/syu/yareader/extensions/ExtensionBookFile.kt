/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * A file that a script reads and the book that it makes of it: a decrypted copy of a book, or the book that a ticket is
 * for. The book only takes its place with [finish]. Until then it is in a file beside it, which [close] deletes.
 *
 * All functions can take a while, and can be called from any thread.
 *
 * @param outputLimit the most bytes that can be written. By default a copy can only be a little bigger than the book.
 * @throws IOException if the book can't be read.
 */
class ExtensionBookFile(private val input: File, private val output: File, private val outputLimit: Long? = null) : Closeable {
    private val source = RandomAccessFile(input, "r")
    val size: Long = source.length()

    private val draft = File(output.path + ".part")
    private var sink: Sink? = null

    /** The entries of the book by name, if it has been opened as a zip file. */
    private var entries: Map<String, ZipEntry>? = null
    private var reader: ZipFile? = null

    private var writer: ZipOutputStream? = null
    private val written = HashSet<String>()
    private var isWriterDone = false

    /** Something was written in part only, so the copy can't be used, whatever the script says. */
    private var isBroken = false
    private var isClosed = false

    /** Something is being written by [writeFrom], which doesn't hold the lock while it waits. */
    private var isReceiving = false

    /** What the file of the book could be called, or null. */
    @Volatile
    var suggestedName: String? = null
        internal set

    /** Set by [close] before it waits for work that is still being done, so that this ends early. */
    @Volatile
    private var isEnding = false

    /** @return less than [length] at the end of the book, and nothing after it. */
    @Synchronized
    internal fun read(offset: Long, length: Long): ByteArray {
        checkOpen()
        if (offset < 0 || length < 0) throw ExtensionDataException("offset and length can't be negative")
        if (length > ExtensionToolkit.MAX_BYTES) throw ExtensionDataException("this is too much to read at once")
        val data = ByteArray(minOf(length, maxOf(size - offset, 0)).toInt())
        if (data.isEmpty()) return data
        source.seek(offset)
        source.readFully(data)
        return data
    }

    @Synchronized
    internal fun write(data: ByteArray) {
        checkOpen()
        if (writer != null) throw ExtensionDataException("the book is being written as a zip file")
        checkNotReceiving()
        change { openSink().write(data) }
    }

    /**
     * Adds all of [data] to the book. It can take minutes to arrive. Until then nothing else can be written, but [close]
     * doesn't wait. If it breaks off, the book can't be used.
     *
     * @return how many bytes there were.
     * @throws IOException if [data] can't be read to its end.
     */
    internal fun writeFrom(data: InputStream): Long {
        synchronized(this) {
            checkOpen()
            if (writer != null) throw ExtensionDataException("the book is being written as a zip file")
            checkNotReceiving()
            change { openSink() }
            isReceiving = true
        }
        var total = 0L
        var isComplete = false
        try {
            data.forEachPart { part, count ->
                synchronized(this) {
                    checkOpen()
                    change { openSink().write(part, 0, count) }
                }
                total += count
                true
            }
            isComplete = true
            return total
        } finally {
            synchronized(this) {
                isReceiving = false
                if (!isComplete && total > 0) isBroken = true
            }
        }
    }

    /** Adds an entry to a zip file that has been written as it is, byte by byte. */
    @Synchronized
    internal fun addToWrittenZip(name: String, data: ByteArray, isStored: Boolean, time: Long?) {
        checkOpen()
        if (writer != null) throw ExtensionDataException("the book is being written as a zip file")
        checkNotReceiving()
        checkName(name)
        if (name.endsWith('/')) throw ExtensionDataException("\"$name\" is a folder and can't have data")
        val sink = sink ?: throw ExtensionDataException("nothing has been written yet")
        // An error so far leaves the book as it is
        val end = try {
            sink.flush()
            RandomAccessFile(draft, "r").use { ExtensionZipEnd.read(it, MAX_ENTRIES) }
        } catch (e: IOException) {
            throw ExtensionDataException("what has been written is not a zip file, or it is damaged", e)
        }
        if (end.hasEntry(name)) throw ExtensionDataException("\"$name\" is already in the zip file")
        change { sink.writeFrom(end.start, end.withEntry(name, data, isStored, timeOf(time))) }
    }

    @Synchronized
    internal fun openZip() {
        entries()
    }

    /** In the order of the book. Folders are there too, if the book has them, and end with a slash. */
    @Synchronized
    internal fun zipNames(): Set<String> = entries().keys

    @Synchronized
    internal fun zipEntry(name: String): ZipEntry? = entries()[name]

    @Synchronized
    internal fun readZip(name: String): ByteArray? {
        val entry = entries()[name] ?: return null
        return try {
            // It may have more than it says
            if (entry.size > ExtensionToolkit.MAX_BYTES) null
            else reader!!.getInputStream(entry).use { ExtensionToolkit.readUpTo(it, ExtensionToolkit.MAX_BYTES) }
        } catch (e: IOException) {
            throw ExtensionDataException("\"$name\" in the zip file is damaged", e)
        } ?: throw ExtensionDataException("\"$name\" in the zip file is too big")
    }

    private fun entries(): Map<String, ZipEntry> {
        checkOpen()
        entries?.let { return it }
        val zip = try {
            ZipFile(input)
        } catch (e: IOException) {
            throw ExtensionDataException("the book is not a zip file, or it is damaged", e)
        } catch (e: IllegalArgumentException) {
            // A name that isn't in UTF-8
            throw ExtensionDataException("the book is not a zip file, or it is damaged", e)
        }
        try {
            if (zip.size() > MAX_ENTRIES) throw ExtensionDataException("the zip file has more than $MAX_ENTRIES entries")
            val found = LinkedHashMap<String, ZipEntry>()
            for (entry in zip.entries()) {
                checkName(entry.name)
                found[entry.name] = entry
            }
            reader = zip
            entries = found
            return found
        } finally {
            if (reader == null) zip.close()
        }
    }

    @Synchronized
    internal fun createZip() {
        checkOpen()
        checkNotReceiving()
        if (writer != null || sink != null) throw ExtensionDataException("something has already been written")
        change { writer = ZipOutputStream(openSink()) }
    }

    /** @param time in milliseconds since 1970, or null for now. */
    @Synchronized
    internal fun addToZip(name: String, data: ByteArray, isStored: Boolean, time: Long?) {
        checkCanAdd(name)
        val checksum = CRC32().apply { update(data) }.value
        putEntry(name, isStored, time, data.size.toLong(), checksum) { it.write(data) }
    }

    /**
     * Copies an entry of the book, which can be bigger than what a script can have at once. It is stored or compressed as
     * it was, with the same time. As in [readZip], its checksum isn't compared with what the book says.
     */
    @Synchronized
    internal fun copyInZip(name: String) {
        checkCanAdd(name)
        val source = entries()[name] ?: throw ExtensionDataException("\"$name\" is not in the book")
        // Read once before anything is written: an entry that is damaged or too big then doesn't spoil the copy
        val checksum = CRC32()
        var length = 0L
        try {
            if (source.size > MAX_INPUT_BYTES) length = source.size
            else reader!!.getInputStream(source).use { input ->
                input.forEachPart { data, count ->
                    checksum.update(data, 0, count)
                    length += count
                    length <= MAX_INPUT_BYTES
                }
            }
        } catch (e: IOException) {
            throw ExtensionDataException("\"$name\" in the zip file is damaged", e)
        }
        if (length > MAX_INPUT_BYTES) throw ExtensionDataException("\"$name\" in the zip file is too big")
        putEntry(name, source.method == ZipEntry.STORED, source.time.takeIf { it >= 0 }, length, checksum.value) { zip ->
            reader!!.getInputStream(source).use { input ->
                input.forEachPart { data, count ->
                    zip.write(data, 0, count)
                    true
                }
            }
        }
    }

    /** Goes on to the end, or until [block] returns false. */
    private inline fun InputStream.forEachPart(block: (data: ByteArray, count: Int) -> Boolean) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            if (isEnding) throw ExtensionDataException("the book is closed")
            val count = read(buffer)
            if (count < 0 || !block(buffer, count)) return
        }
    }

    private fun checkCanAdd(name: String) {
        openWriter()
        checkName(name)
        if (name in written) throw ExtensionDataException("\"$name\" is already in the zip file")
        if (written.size == MAX_ENTRIES) throw ExtensionDataException("the zip file can't have more than $MAX_ENTRIES entries")
    }

    private inline fun putEntry(name: String, isStored: Boolean, time: Long?, size: Long, checksum: Long, write: (ZipOutputStream) -> Unit) {
        val zip = openWriter()
        val isFolder = name.endsWith('/')
        if (isFolder && size > 0) throw ExtensionDataException("\"$name\" is a folder and can't have data")
        val entry = ZipEntry(name)
        // Other times would need an extra field, which the first entry of an EPUB file must not have
        entry.time = timeOf(time)
        if (isStored || isFolder) {
            entry.method = ZipEntry.STORED
            entry.size = size
            entry.compressedSize = size
            entry.crc = checksum
        }
        change {
            zip.putNextEntry(entry)
            write(zip)
            zip.closeEntry()
        }
        written += name
    }

    private fun timeOf(time: Long?) = (time ?: System.currentTimeMillis()).coerceIn(MIN_TIME, MAX_TIME)

    @Synchronized
    internal fun closeZip() {
        val zip = openWriter()
        if (written.isEmpty()) throw ExtensionDataException("the zip file has no entries")
        change { zip.finish() }
        isWriterDone = true
    }

    private fun openWriter(): ZipOutputStream {
        checkOpen()
        val zip = writer ?: throw ExtensionDataException("there is no zip file to write to")
        if (isWriterDone) throw ExtensionDataException("the zip file has been closed")
        return zip
    }

    /**
     * Puts the book in its place. After that, the book is closed.
     *
     * @throws ExtensionScriptException if the script has not written it as a whole.
     * @throws IOException if it can't be saved.
     */
    @Synchronized
    fun finish() {
        if (isClosed) throw IOException("the book is closed")
        if (isReceiving) throw ExtensionScriptException("the script has not waited for the end of a download")
        if (isBroken) throw ExtensionScriptException("the book could not be written")
        val sink = sink
        if (sink == null || sink.count == 0L) throw ExtensionScriptException("the script has not written the book")
        if (writer != null && !isWriterDone) throw ExtensionScriptException("the script has not closed the zip file")
        sink.save()
        if (!draft.renameTo(output)) throw IOException("the book can't be put in its place")
        close()
    }

    /** Ends all work on the book. What has been written is lost, unless [finish] was called before. */
    override fun close() {
        isEnding = true
        closeNow()
    }

    @Synchronized
    private fun closeNow() {
        if (isClosed) return
        isClosed = true
        for (file in listOfNotNull(source, reader, sink)) {
            try {
                file.close()
            } catch (_: IOException) {
                // Such as what is left in a buffer when the disk is full
            }
        }
        // Moved by finish(), or not needed
        if (sink != null) draft.delete()
    }

    private fun openSink(): Sink = sink ?: run {
        output.absoluteFile.parentFile?.mkdirs()
        Sink(FileOutputStream(draft), outputLimit ?: (size + size / 4 + OUTPUT_MARGIN)).also { sink = it }
    }

    private inline fun change(block: () -> Unit) {
        if (isBroken) throw ExtensionDataException("the book could not be written")
        isBroken = true
        try {
            block()
        } catch (e: IOException) {
            val message = when {
                sink?.isFull != true -> "the book could not be written"
                outputLimit != null -> "the book is bigger than ${outputLimit / 1024 / 1024} MB"
                else -> "the decrypted book is much bigger than the encrypted one"
            }
            throw ExtensionDataException(message, e)
        }
        isBroken = false
    }

    private fun checkOpen() {
        if (isClosed) throw ExtensionDataException("the book is closed")
    }

    private fun checkNotReceiving() {
        if (isReceiving) throw ExtensionDataException("a download is still being written")
    }

    private fun checkName(name: String) {
        if (!isSafeName(name)) throw ExtensionDataException("\"${name.take(100)}\" can't be a name in the zip file")
    }

    /** A script can't fill the disk with this. */
    private class Sink(private val file: FileOutputStream, private val limit: Long) : OutputStream() {
        private val buffer = BufferedOutputStream(file, 64 * 1024)
        var count = 0L
            private set
        var isFull = false
            private set

        override fun write(value: Int) = write(byteArrayOf(value.toByte()))

        override fun write(data: ByteArray, offset: Int, length: Int) {
            if (count + length > limit) {
                isFull = true
                throw IOException("more than $limit bytes")
            }
            buffer.write(data, offset, length)
            count += length
        }

        override fun flush() = buffer.flush()

        /** Replaces all from [start] on. */
        fun writeFrom(start: Long, data: ByteArray) {
            buffer.flush()
            file.channel.truncate(start).position(start)
            count = start
            write(data)
        }

        fun save() {
            buffer.flush()
            file.fd.sync()
            file.close()
        }

        override fun close() = file.close()
    }

    companion object {
        const val MAX_INPUT_BYTES = 256L * 1024 * 1024
        private const val OUTPUT_MARGIN = 8L * 1024 * 1024
        private const val MAX_ENTRIES = 20_000
        private const val MAX_NAME_LENGTH = 1000

        /** From 1980-01-02 to 2090-01-01: zip files have no time before 1980, and Java is careful with those after 2097. */
        private const val MIN_TIME = 315_619_200_000L
        private const val MAX_TIME = 3_786_912_000_000L

        private const val MAX_FILE_NAME_BYTES = 200
        private const val MAX_ENDING_LENGTH = 10

        private val DRIVE = Regex("^[A-Za-z]:")

        /** Whether an entry with this name stays in the folder where somebody unpacks the zip file. */
        internal fun isSafeName(name: String): Boolean =
            name.isNotBlank() && name.length <= MAX_NAME_LENGTH && !name.startsWith('/') && '\\' !in name &&
                name.none { it.isISOControl() } && !DRIVE.containsMatchIn(name) && ".." !in name.split('/')

        /** @return a name that is only a name, whatever a script or a server makes of it, or null if nothing is left of it. */
        internal fun fileNameOf(name: String): String? {
            val clean = name.take(1000).map { char ->
                // Some characters can't be seen, or turn the text around so that it seems to end in something else
                val isHidden = char.isISOControl() || char.category == CharCategory.FORMAT || char.category == CharCategory.LINE_SEPARATOR
                if (isHidden || char in "/\\:*?\"<>|") ' ' else char
            }.joinToString("").replace(Regex("\\.{2,}"), ".").replace(Regex("\\s+"), " ").trim(' ', '.')
            if (clean.isEmpty()) return null
            val ending = clean.substringAfterLast('.', "").takeIf { it.length in 1..MAX_ENDING_LENGTH }?.let { ".$it" }.orEmpty()
            val start = StringBuilder()
            var left = MAX_FILE_NAME_BYTES - ending.toByteArray().size
            var i = 0
            val whole = clean.removeSuffix(ending)
            while (i < whole.length) {
                val part = String(Character.toChars(whole.codePointAt(i)))
                left -= part.toByteArray().size
                if (left < 0) break
                start.append(part)
                i += part.length
            }
            return start.toString().trim(' ', '.') + ending
        }
    }
}
