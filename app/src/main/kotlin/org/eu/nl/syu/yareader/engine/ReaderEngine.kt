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

package org.eu.nl.syu.yareader.engine

import org.eu.nl.syu.yareader.core.AppResources
import org.eu.nl.syu.yareader.models.BookInfo
import java.io.File

/**
 * The process-wide part of a reader engine: fonts, metadata and covers of books that are not open.
 *
 * There is one instance, owned by [org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor].
 * Functions that read books or draw covers must be called on the 'BackgroundThread' thread.
 */
interface ReaderEngine {

    /**
     * Prepare cache, hyphenation and fonts. Called on the 'BackgroundThread' thread before a book
     * is shown to the user; later calls do nothing.
     *
     * An import can start before this call: metadata and covers must work without it.
     *
     * Fonts that the user has added are in the folder `fonts` of [EngineFolders.data]. Hyphenation dictionaries
     * of the user are in `hyph`: the engine must add them with
     * [org.eu.nl.syu.yareader.dictionary.LanguagesRegistry.addFromDir].
     *
     * @param resources has the hyphenation dictionaries that come with the app
     * @param fontFolders other folders with fonts, among them that of the fonts that come with the app
     */
    fun setup(folders: EngineFolders, resources: AppResources, fontFolders: List<File>)

    fun initFontsFromDir(dir: File): Boolean

    fun initFontsFromDir(dir: String): Boolean

    fun getFontFaceList(): Array<String>

    fun getFontFaceListFiltered(family: EngineFontFamily, langTag: String): Array<String>

    /**
     * Read the metadata of a book, null if the file is not a supported book.
     * The fields are the same as in [EngineDocument.updateBookInfo].
     */
    fun getBookInfo(filePath: String): BookInfo?

    fun getBookCoverData(filePath: String): ByteArray?

    /** The first page of a PDF as its cover. */
    fun drawPdfCover(filePath: String, maxWidth: Int, maxHeight: Int, allocator: PixelAllocator): PixelTarget?

    fun isPdfSupportEnabled(): Boolean

    /** Draw the cover from [data], or make one from title, authors and series if it is null. It can be transparent. */
    fun drawBookCover(
        data: ByteArray?,
        maxWidth: Int,
        maxHeight: Int,
        respectAspectRatio: Boolean,
        fontFace: String?,
        title: String?,
        authors: String?,
        seriesName: String?,
        seriesNumber: Int,
        allocator: PixelAllocator
    ): PixelTarget?

    /** @param level see [org.eu.nl.syu.yareader.settings.SettingsManager.LoggingLevel.engineLevel] */
    fun setLogLevel(level: Int)
}
