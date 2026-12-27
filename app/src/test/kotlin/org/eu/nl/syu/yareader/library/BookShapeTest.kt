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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * An extension hands back a file of its own making, and the app has to decide whether it is a book
 * at all. Saying yes to the wrong thing used to cost the reader the encrypted original.
 */
class BookShapeTest {

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, data) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun shape(data: ByteArray) = bookShapeOf(ByteSource(data))

    private val container =
        """<?xml version="1.0"?><container xmlns="urn:oasis:names:tc:opendocument:xmlns:container">""" +
            """<rootfiles><rootfile full-path="OEBPS/book.opf"/></rootfiles></container>"""

    private val opf = """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf"><manifest/></package>"""

    private fun epub(
        containerXml: String = container,
        opfXml: String? = opf,
        opfName: String = "OEBPS/book.opf"
    ): ByteArray {
        val files = mutableListOf(
            "mimetype" to "application/epub+zip".toByteArray(),
            "META-INF/container.xml" to containerXml.toByteArray()
        )
        if (opfXml != null) files.add(opfName to opfXml.toByteArray())
        return zip(*files.toTypedArray())
    }

    private fun mobi(): ByteArray {
        val data = ByteArray(200)
        "BOOKMOBI".toByteArray(Charsets.ISO_8859_1).copyInto(data, 60)
        return data
    }

    @Test
    fun anOrdinaryBookIsAnEpub() {
        assertEquals(BookShape.Epub, shape(epub()))
    }

    @Test
    fun aMobipocketFileIsOne() {
        assertEquals(BookShape.Mobipocket, shape(mobi()))
    }

    @Test
    fun aShortTextIsNotABook() {
        assertNull(shape("hello".toByteArray()))
    }

    @Test
    fun noiseIsNotABook() {
        assertNull(shape(ByteArray(40_000) { (it * 7 + 3).toByte() }))
    }

    @Test
    fun anEmptyFileIsNotABook() {
        assertNull(shape(ByteArray(0)))
    }

    @Test
    fun aZipWithoutAContainerIsNotABook() {
        assertNull(shape(zip("readme.txt" to "nothing here".toByteArray())))
    }

    @Test
    fun aBookWhosePackageIsMissingIsNotOne() {
        assertNull(shape(epub(opfXml = null)))
    }

    @Test
    fun aBookWhosePackageIsElsewhereIsNotOne() {
        assertNull(shape(epub(opfName = "OEBPS/somewhere-else.opf")))
    }

    @Test
    fun aBookWhosePackageIsNoiseIsNotOne() {
        // What a resource decrypted with the wrong key looks like
        assertNull(shape(epub(opfXml = "\u0000\u00ff\u0012 not xml at all <<<")))
    }

    @Test
    fun aContainerThatNamesNothingIsNotABook() {
        assertNull(shape(epub(containerXml = "<container><rootfiles/></container>")))
    }

    @Test
    fun aBookIsNotMistakenForTheOtherKind() {
        assertEquals(BookShape.Epub, shape(epub()))
        assertEquals(BookShape.Mobipocket, shape(mobi()))
    }
}
