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

package org.eu.nl.syu.yareader.library

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.eu.nl.syu.yareader.models.BookEncryption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EncryptionDetectorTest {

    private fun zip(vararg files: Pair<String, ByteArray>, comment: String? = null): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            comment?.let(zip::setComment)
            for ((name, data) in files) {
                val entry = ZipEntry(name)
                if (name == "mimetype") {
                    entry.method = ZipEntry.STORED
                    entry.size = data.size.toLong()
                    entry.crc = CRC32().apply { update(data) }.value
                }
                zip.putNextEntry(entry)
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun epub(vararg files: Pair<String, String>, comment: String? = null) = zip(
        "mimetype" to "application/epub+zip".toByteArray(),
        "META-INF/container.xml" to "<container/>".toByteArray(),
        *files.map { it.first to it.second.toByteArray() }.toTypedArray(),
        "text.xhtml" to ByteArray(50_000) { (it * 31).toByte() },
        comment = comment
    )

    private fun encryption(vararg algorithms: String, keyInfo: String = "") = "META-INF/encryption.xml" to buildString {
        append("""<?xml version="1.0"?><encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:enc="http://www.w3.org/2001/04/xmlenc#">""")
        for (algorithm in algorithms)
            append("""<enc:EncryptedData><enc:EncryptionMethod Algorithm="$algorithm"/>$keyInfo<enc:CipherData><enc:CipherReference URI="text.xhtml"/></enc:CipherData></enc:EncryptedData>""")
        append("</encryption>")
    }

    private fun detect(data: ByteArray, entry: String? = null) = EncryptionDetector.detect(ByteSource(data), entry)

    @Test
    fun anOrdinaryBookIsNotEncrypted() {
        assertEquals(BookEncryption.None, detect(epub()))
        assertEquals(BookEncryption.None, detect(epub(comment = "made by a program")))
    }

    @Test
    fun obfuscatedFontsAreNoEncryption() {
        assertEquals(BookEncryption.None, detect(epub(encryption(IDPF_FONTS, ADOBE_FONTS))))
    }

    @Test
    fun obfuscatedFontsDoNotHideEncryptedText() {
        assertEquals(BookEncryption.Unknown, detect(epub(encryption(IDPF_FONTS, AES))))
    }

    @Test
    fun recognizesAdobe() {
        val rights = "META-INF/rights.xml" to """<adept:rights xmlns:adept="http://ns.adobe.com/adept"/>"""
        assertEquals(BookEncryption.AdobeAdept, detect(epub(encryption(AES), rights)))
        val resource = """<KeyInfo xmlns="http://www.w3.org/2000/09/xmldsig#"><resource xmlns="http://ns.adobe.com/adept">urn:uuid:1</resource></KeyInfo>"""
        assertEquals(BookEncryption.AdobeAdept, detect(epub(encryption(AES, keyInfo = resource))))
        // What is left after somebody else has prepared the book
        assertEquals(BookEncryption.None, detect(epub(rights)))
    }

    @Test
    fun recognizesReadium() {
        assertEquals(BookEncryption.ReadiumLcp, detect(epub(encryption(AES), "META-INF/license.lcpl" to "{}")))
        val key = """<ds:KeyInfo xmlns:ds="http://www.w3.org/2000/09/xmldsig#"><ds:RetrievalMethod URI="license.lcpl#/encryption/content_key" Type="http://readium.org/2014/01/lcp#EncryptedContentKey"/></ds:KeyInfo>"""
        assertEquals(BookEncryption.ReadiumLcp, detect(epub(encryption(AES, keyInfo = key))))
    }

    @Test
    fun recognizesApple() {
        assertEquals(BookEncryption.AppleFairPlay, detect(epub("META-INF/sinf.xml" to "<sinf/>")))
    }

    @Test
    fun whatIsFoundBeforeAMistakeCounts() {
        val (name, xml) = encryption(AES)
        assertEquals(BookEncryption.Unknown, detect(epub(name to xml.removeSuffix("</encryption>"))))
    }

    @Test
    fun looksIntoArchives() {
        val encrypted = epub(encryption(AES))
        val archive = zip("read me.txt" to ByteArray(9), "a.epub" to epub(), "b.epub" to encrypted)
        assertEquals(BookEncryption.None, detect(archive))
        assertEquals(BookEncryption.Unknown, detect(archive, "b.epub"))
        assertNull(detect(archive, "c.epub"))
        assertEquals(BookEncryption.None, detect(zip("book.fb2" to ByteArray(200))))
    }

    @Test
    fun recognizesMobipocket() {
        fun mobi(encryption: Int) = ByteArray(200).also { file ->
            "BOOKMOBI".toByteArray().copyInto(file, 60)
            file[81] = 100
            file[113] = encryption.toByte()
        }
        assertEquals(BookEncryption.None, detect(mobi(0)))
        assertEquals(BookEncryption.Mobipocket, detect(mobi(2)))
    }

    @Test
    fun aDamagedArchiveIsNotJudged() {
        val book = epub(encryption(AES))
        assertNull(detect(book.copyOf(book.size / 2)))
    }

    @Test
    fun otherFilesAreNotEncrypted() {
        assertEquals(BookEncryption.None, detect(ByteArray(0)))
        assertEquals(BookEncryption.None, detect("Call me Ishmael.".toByteArray()))
        assertEquals(BookEncryption.None, detect(ByteArray(5000) { 'a'.code.toByte() }))
    }

    @Test
    fun theStoredNumbersNeverChange() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5), BookEncryption.entries.map { it.id })
        assertNull(BookEncryption.byId(null))
        assertEquals(BookEncryption.Unknown, BookEncryption.byId(99))
    }

    private companion object {
        const val AES = "http://www.w3.org/2001/04/xmlenc#aes256-cbc"
        const val IDPF_FONTS = "http://www.idpf.org/2008/embedding"
        const val ADOBE_FONTS = "http://ns.adobe.com/pdf/enc#RC"
    }
}
