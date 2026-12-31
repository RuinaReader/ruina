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
import org.eu.nl.syu.yareader.settings.SRProperties

/** How one book is laid out: what can be set for each of them. */
object BookStyles {

    /** What the engine has to be told before it opens the [book]. */
    fun commands(book: BookInfo): Map<ReaderCommand, Int> = linkedMapOf(
        ReaderCommand.DCMD_SET_INTERNAL_STYLES to if (book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG)) 0 else 1,
        ReaderCommand.DCMD_SET_DOC_FONTS to if (book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG)) 0 else 1,
        ReaderCommand.DCMD_SET_TEXT_FORMAT to if (book.isFlagSet(BookInfo.DONT_REFLOW_TXT_FILES_FLAG)) 0 else 1,
        ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION to book.domVersion,
        ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS to if (book.domVersion == 0) 0 else book.blockRenderingFlags,
    )

    /** What the engine has to be told if the open book is to look like [after]. */
    fun changes(before: BookInfo, after: BookInfo): Map<ReaderCommand, Int> {
        val old = commands(before)
        return commands(after).filter { (command, value) -> old[command] != value }
    }

    /** Whether new books use the book's own styles; old engine keys are ignored. */
    fun areStylesWanted(settings: SRProperties): Boolean =
        settings.getInt(App.PROP_DOC_EMBEDDED_STYLES_DEF, -1) != 0

    /** Whether new books use the book's own fonts; old engine keys are ignored. */
    fun areFontsWanted(settings: SRProperties): Boolean =
        settings.getInt(App.PROP_DOC_EMBEDDED_FONTS_DEF, -1) != 0

    /** For a book that nobody has read yet. */
    fun useDefaults(book: BookInfo, areStylesUsed: Boolean, areFontsUsed: Boolean = true) {
        book.set(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG, !areStylesUsed)
        book.set(BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG, !areFontsUsed)
    }

    /** As the page for the style of a book shows them. */
    fun write(book: BookInfo, to: SRProperties) {
        to.setBool(Document.PROP_PER_DOC_TXT_OPTION_PREFORMATTED, book.isFlagSet(BookInfo.DONT_REFLOW_TXT_FILES_FLAG))
        to.setBool(Document.PROP_PER_DOC_EMBEDDED_STYLES, !book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG))
        to.setBool(Document.PROP_PER_DOC_EMBEDDED_FONTS, !book.isFlagSet(BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG))
        to.setInt(Document.PROP_PER_DOC_REQUESTED_DOM_VERSION, book.domVersion)
        to.setInt(Document.PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS, book.blockRenderingFlags)
    }

    /** Changes only what [from] has. */
    fun read(from: SRProperties, book: BookInfo, default: EngineRenderingMode) {
        fun flag(key: String, flag: Int, isSetBy: Boolean) {
            if (from.haveProperty(key)) book.set(flag, from.getBool(key, !isSetBy) == isSetBy)
        }
        flag(Document.PROP_PER_DOC_EMBEDDED_STYLES, BookInfo.DONT_USE_DOCUMENT_STYLES_FLAG, isSetBy = false)
        flag(Document.PROP_PER_DOC_EMBEDDED_FONTS, BookInfo.DONT_USE_DOCUMENT_FONTS_FLAG, isSetBy = false)
        flag(Document.PROP_PER_DOC_TXT_OPTION_PREFORMATTED, BookInfo.DONT_REFLOW_TXT_FILES_FLAG, isSetBy = true)
        if (from.haveProperty(Document.PROP_PER_DOC_REQUESTED_DOM_VERSION)) {
            book.domVersion = from.getInt(Document.PROP_PER_DOC_REQUESTED_DOM_VERSION, default.domVersion)
        }
        if (from.haveProperty(Document.PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS)) {
            book.blockRenderingFlags = from.getInt(Document.PROP_PER_DOC_RENDER_BLOCK_RENDERING_FLAGS, default.blockRenderingFlags)
        }
    }

    private fun BookInfo.set(flag: Int, value: Boolean) {
        flags = if (value) flags or flag else flags and flag.inv()
    }
}
