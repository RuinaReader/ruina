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

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import javax.xml.parsers.SAXParserFactory
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** A file that is only read where it is needed. */
class ByteSource(val size: Long, private val readAt: (offset: Long, count: Int) -> ByteArray?) {

    constructor(data: ByteArray) : this(data.size.toLong(), { offset, count -> data.copyOfRange(offset.toInt(), offset.toInt() + count) })

    /** @return null if there are not that many bytes. */
    fun read(offset: Long, count: Int): ByteArray? =
        if (offset < 0 || count < 0 || offset + count > size) null else readAt(offset, count)?.takeIf { it.size == count }
}

/**
 * Tells whether the text of a book is encrypted, and how. The kind of file is known by its content, not
 * by its name. Nothing is decrypted.
 */
object EncryptionDetector {

    /** Fonts are often made unusable outside of their book this way. The text can still be read. */
    private val FONT_OBFUSCATION = setOf("http://www.idpf.org/2008/embedding", "http://ns.adobe.com/pdf/enc#RC")

    private const val ADEPT = "http://ns.adobe.com/adept"
    private const val LCP = "http://readium.org/2014/01/lcp"

    /**
     * @param entry the name of the book, if [file] is an archive that contains it.
     * @return null if the file is damaged or can't be read.
     */
    fun detect(file: ByteSource, entry: String? = null): BookEncryption? {
        val start = file.read(0, minOf(file.size, 78L).toInt()) ?: return null
        if (start.size >= 4 && start.u32le(0) == 0x04034b50L) {
            val zip = ZipIndex.open(file) ?: return null
            val book = when {
                "META-INF/container.xml" in zip -> return detectEpub(zip)
                entry != null -> entry
                else -> zip.names.firstOrNull { it.endsWith(".epub", ignoreCase = true) } ?: return BookEncryption.None
            }
            // One archive inside of another: no deeper than that
            val inner = ByteSource(zip.read(book) ?: return null)
            if (inner.size >= 4 && inner.read(0, 4)!!.u32le(0) == 0x04034b50L)
                return ZipIndex.open(inner)?.let(::detectEpub)
            return detectMobi(inner)
        }
        return detectMobi(file)
    }

    private fun detectEpub(zip: ZipIndex): BookEncryption? {
        // Only books that were bought from Apple have this file
        if ("META-INF/sinf.xml" in zip) return BookEncryption.AppleFairPlay
        if ("META-INF/encryption.xml" !in zip) return BookEncryption.None
        val list = EncryptionList()
        list.parse(zip.read("META-INF/encryption.xml") ?: return null)
        if (list.algorithms.all { it in FONT_OBFUSCATION }) return BookEncryption.None
        return when {
            "META-INF/license.lcpl" in zip || list.isLcp -> BookEncryption.ReadiumLcp
            list.isAdept || zip.read("META-INF/rights.xml")?.toString(Charsets.UTF_8)?.contains(ADEPT) == true -> BookEncryption.AdobeAdept
            else -> BookEncryption.Unknown
        }
    }

    /** What is listed in META-INF/encryption.xml. */
    private class EncryptionList : DefaultHandler() {
        val algorithms = HashSet<String>()
        var isAdept = false
        var isLcp = false

        fun parse(xml: ByteArray) {
            try {
                val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
                factory.newSAXParser().parse(ByteArrayInputStream(xml), this)
            } catch (_: Exception) {
                // What was found before the mistake still counts
            }
        }

        override fun startElement(uri: String?, localName: String, qName: String, attributes: Attributes) {
            if (uri == ADEPT) isAdept = true
            when (localName) {
                "EncryptionMethod" -> attributes.getValue("Algorithm")?.let { algorithms.add(it.trim()) }
                "RetrievalMethod" -> if (attributes.getValue("Type")?.startsWith(LCP) == true) isLcp = true
            }
        }

        // Nothing is loaded from outside of the book
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
    }

    /** The first record of a Mobipocket file says whether the others are encrypted. */
    private fun detectMobi(file: ByteSource): BookEncryption? {
        val header = file.read(0, 82) ?: return BookEncryption.None
        if (String(header, 60, 8, Charsets.ISO_8859_1) != "BOOKMOBI") return BookEncryption.None
        val type = file.read(header.u32be(78) + 12, 2) ?: return null
        return if (type.all { it.toInt() == 0 }) BookEncryption.None else BookEncryption.Mobipocket
    }
}

/** The kind of container a book is. Taking encryption off must never change it. */
enum class BookShape { Epub, Mobipocket }

/**
 * Tells what kind of book a file is, by looking at the structure every reader needs rather than at
 * the name. A file that is not a book at all gives null, which is the point: an extension hands back
 * whatever it likes, and arbitrary bytes must not be mistaken for a decrypted book.
 */
fun bookShapeOf(file: ByteSource): BookShape? {
    val start = file.read(0, minOf(file.size, 68L).toInt()) ?: return null
    if (start.size >= 4 && start.u32le(0) == 0x04034b50L) {
        val zip = ZipIndex.open(file) ?: return null
        if ("META-INF/container.xml" !in zip) return null
        // The container has to name a package document, and that document has to be in the book
        val container = zip.read("META-INF/container.xml") ?: return null
        val path = packagePathOf(container) ?: return null
        if (path !in zip) return null
        val opf = zip.read(path) ?: return null
        if (!parsesAsXml(opf)) return null
        return BookShape.Epub
    }
    if (start.size >= 68 && String(start, 60, 8, Charsets.ISO_8859_1) == "BOOKMOBI") return BookShape.Mobipocket
    return null
}

/** @return the path of the package document named in META-INF/container.xml. */
private fun packagePathOf(container: ByteArray): String? {
    var found: String? = null
    val handler = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String, qName: String, attributes: Attributes) {
            if (found == null && localName == "rootfile") {
                found = attributes.getValue("full-path")?.trim()?.takeIf { it.isNotEmpty() }
            }
        }

        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
    }
    return try {
        SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            .newSAXParser().parse(ByteArrayInputStream(container), handler)
        found
    } catch (_: Exception) {
        found
    }
}

/** Noise does not parse, which is how a book written with the wrong key is caught. */
private fun parsesAsXml(data: ByteArray): Boolean = try {
    val handler = object : DefaultHandler() {
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
    }
    SAXParserFactory.newInstance().apply { isNamespaceAware = true }
        .newSAXParser().parse(ByteArrayInputStream(data), handler)
    true
} catch (_: Exception) {
    false
}

/** The table of contents of a ZIP archive. Unlike a stream it gives a small file without reading all before it. */
internal class ZipIndex private constructor(private val file: ByteSource, private val entries: Map<String, Entry>) {

    private class Entry(val method: Int, val packedSize: Long, val offset: Long)

    val names: Collection<String> get() = entries.keys

    operator fun contains(name: String): Boolean = name in entries

    /** @return null if there is no such file, or if it is damaged or too big. */
    fun read(name: String): ByteArray? {
        val entry = entries[name] ?: return null
        val header = file.read(entry.offset, 30) ?: return null
        if (header.u32le(0) != 0x04034b50L || entry.packedSize > MOST_BYTES) return null
        val packed = file.read(entry.offset + 30 + header.u16le(26) + header.u16le(28), entry.packedSize.toInt()) ?: return null
        return when (entry.method) {
            0 -> packed
            8 -> inflate(packed)
            else -> null
        }
    }

    private fun inflate(packed: ByteArray): ByteArray? {
        val inflater = Inflater(true)
        return try {
            val result = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            // Some versions of the library ask for one more byte at the end
            InflaterInputStream(ByteArrayInputStream(packed + 0), inflater).use { input ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    result.write(buffer, 0, count)
                    if (result.size() > MOST_BYTES) return null
                }
            }
            result.toByteArray()
        } catch (_: java.io.IOException) {
            null
        } finally {
            inflater.end()
        }
    }

    companion object {
        private const val MOST_BYTES = 64L * 1024 * 1024

        /** @return null if this is not a complete archive. */
        fun open(file: ByteSource): ZipIndex? {
            // The table is announced at the very end, only a comment can follow
            val tailSize = minOf(file.size, 22L + 0xffff).toInt()
            val tail = file.read(file.size - tailSize, tailSize) ?: return null
            val end = (tailSize - 22 downTo 0).firstOrNull { tail.u32le(it) == 0x06054b50L } ?: return null
            val tableSize = tail.u32le(end + 12)
            if (tableSize > MOST_BYTES) return null
            val table = file.read(tail.u32le(end + 16), tableSize.toInt()) ?: return null
            val entries = LinkedHashMap<String, Entry>()
            var at = 0
            while (at + 46 <= table.size && table.u32le(at) == 0x02014b50L) {
                val nameSize = table.u16le(at + 28)
                if (at + 46 + nameSize > table.size) return null
                val name = String(table, at + 46, nameSize, Charsets.UTF_8)
                entries[name] = Entry(table.u16le(at + 10), table.u32le(at + 20), table.u32le(at + 42))
                at += 46 + nameSize + table.u16le(at + 30) + table.u16le(at + 32)
            }
            return if (entries.isEmpty()) null else ZipIndex(file, entries)
        }
    }
}

private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xff

private fun ByteArray.u16le(at: Int): Int = u8(at) or (u8(at + 1) shl 8)

private fun ByteArray.u32le(at: Int): Long = u16le(at).toLong() or (u16le(at + 2).toLong() shl 16)

private fun ByteArray.u32be(at: Int): Long = (u8(at).toLong() shl 24) or (u8(at + 1).toLong() shl 16) or (u8(at + 2).toLong() shl 8) or u8(at + 3).toLong()

/** The book may be inside an archive. @return null if the file can't be read. */
fun BookStorage.detectEncryption(address: BookAddress): BookEncryption? = read(address) { EncryptionDetector.detect(it.parts(), address.entryInArchive) }

/**
 * Looks into the file of this book, which can take a moment.
 *
 * @return null if the file can't be read.
 */
fun BookInfo.detectEncryption(storage: BookStorage): BookEncryption? {
    // Other kinds of books are never encrypted
    if (format != DocumentFormat.EPUB && format != DocumentFormat.PDB && format != DocumentFormat.NONE) return BookEncryption.None
    return storage.detectEncryption(fileInfo.address ?: return null)
}
