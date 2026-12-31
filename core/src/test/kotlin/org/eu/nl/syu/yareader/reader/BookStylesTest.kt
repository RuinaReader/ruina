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

package org.eu.nl.syu.yareader.reader

import org.eu.nl.syu.yareader.engine.EngineRenderingMode
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.settings.PropNames.App
import org.eu.nl.syu.yareader.settings.PropNames.Document
import org.eu.nl.syu.yareader.settings.PropNames.Engine
import org.eu.nl.syu.yareader.settings.SRProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookStylesTest {
    private val book = BookInfo("/books/one.epub").apply {
        domVersion = 20200824
        blockRenderingFlags = 7
        flags = 0
    }
    private val default = EngineRenderingMode(20200824, 0)

    @Test
    fun isSetBeforeTheBookIsOpened() {
        book.flags = BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG
        assertEquals(listOf(1, 0, 1, 20200824, 7), BookStyles.commands(book).values.toList())
        // The oldest way to lay out a book knows no such flags
        book.domVersion = 0
        assertEquals(0, BookStyles.commands(book)[ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS])
    }

    @Test
    fun whatIsWrittenCanBeReadAgain() {
        for (flags in listOf(0, BookInfo.DONT_REFLOW_TXT_FILES_FLAG, BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG or BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG)) {
            book.flags = flags
            val props = SRProperties().also { BookStyles.write(book, it) }
            val other = BookInfo("/books/two.epub").apply { this.flags = flags.inv() }
            BookStyles.read(props, other, default)
            assertEquals(emptyMap<ReaderCommand, Int>(), BookStyles.changes(book, other))
        }
    }

    @Test
    fun onlyWhatIsThereIsChanged() {
        val before = BookInfo(book)
        BookStyles.read(SRProperties().apply { setBool(Document.PROP_PER_DOC_EMBEDDED_STYLES, false) }, book, default)
        assertTrue(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG))
        assertEquals(mapOf(ReaderCommand.DCMD_SET_INTERNAL_STYLES to 0), BookStyles.changes(before, book))
    }

    @Test
    fun aNewBookLooksAsTheUserWantsAllOfThem() {
        BookStyles.useDefaults(book, areStylesUsed = false, areFontsUsed = false)
        assertTrue(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG))
        assertTrue(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG))
        BookStyles.useDefaults(book, areStylesUsed = true, areFontsUsed = true)
        assertFalse(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG))
        assertFalse(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG))
    }

    @Test
    fun oldUnusedEngineValuesDoNotTurnOffBookStylesOrFonts() {
        val oldOff = SRProperties().apply {
            setBool(Engine.PROP_EMBEDDED_STYLES, false)
            setBool(Engine.PROP_EMBEDDED_FONTS, false)
        }
        assertTrue(BookStyles.areStylesWanted(oldOff))
        assertTrue(BookStyles.areFontsWanted(oldOff))
        BookStyles.useDefaults(book, BookStyles.areStylesWanted(oldOff), BookStyles.areFontsWanted(oldOff))
        assertFalse(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG))
        assertFalse(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG))

        val explicitlyUnset = SRProperties(oldOff).apply {
            setInt(App.PROP_DOC_EMBEDDED_STYLES_DEF, -1)
            setInt(App.PROP_DOC_EMBEDDED_FONTS_DEF, -1)
        }
        assertTrue(BookStyles.areStylesWanted(explicitlyUnset))
        assertTrue(BookStyles.areFontsWanted(explicitlyUnset))

        val turnedOff = SRProperties().apply {
            setInt(App.PROP_DOC_EMBEDDED_STYLES_DEF, 0)
            setInt(App.PROP_DOC_EMBEDDED_FONTS_DEF, 0)
        }
        assertFalse(BookStyles.areStylesWanted(turnedOff))
        assertFalse(BookStyles.areFontsWanted(turnedOff))
        BookStyles.useDefaults(book, BookStyles.areStylesWanted(turnedOff), BookStyles.areFontsWanted(turnedOff))
        assertTrue(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG))
        assertTrue(book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG))

        val turnedOn = SRProperties(oldOff).apply {
            setInt(App.PROP_DOC_EMBEDDED_STYLES_DEF, 1)
            setInt(App.PROP_DOC_EMBEDDED_FONTS_DEF, 1)
        }
        assertTrue(BookStyles.areStylesWanted(turnedOn))
        assertTrue(BookStyles.areFontsWanted(turnedOn))
    }
}
