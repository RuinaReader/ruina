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

import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentImage
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.PositionProperties
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.reader.ScreenShape
import org.eu.nl.syu.yareader.reader.SearchResultItem
import org.eu.nl.syu.yareader.reader.Quote
import org.eu.nl.syu.yareader.reader.Selection
import java.util.Properties

/**
 * One document opened by a reader engine: loading, layout, drawing, navigation, selection and search.
 *
 * Made by [ReaderEngineProvider.createDocument]. Unless stated otherwise, all functions must be called
 * on the 'BackgroundThread' thread.
 */
interface EngineDocument {

    /**
     * Allocate the resources of the document. Must be called once before use;
     * until then all other functions do nothing and report a failure.
     */
    fun createDocView()

    /** Release the document. The object must not be used afterwards. */
    fun recycle()

    /**
     * Set document callback.
     * Since all operations on this document are performed on a special background thread,
     * all functions in this callback will also be called on the same background thread.
     *
     * @param docviewCallback is callback to set
     */
    fun setDocViewCallback(docviewCallback: DocViewCallback?)

    /**
     * Open a book.
     *
     * @param name of the file, without folders. The engine tells formats apart by it, and may use it for its cache:
     * the same book must have the same name each time.
     * @param entryInArchive which book of an archive, null for the one the engine finds best
     * @param metadataOnly the book will not be shown, only [updateBookInfo], [getLoadedFile] and covers are wanted
     * @return false if it can't be opened, also if the archive has no such entry
     */
    fun loadDocument(
        input: EngineInput,
        name: String,
        entryInArchive: String? = null,
        metadataOnly: Boolean = false
    ): Boolean

    /** What [loadForPage] has done. */
    enum class Loaded { NOTHING, PART, WHOLE }

    /**
     * Open a book so that one of its pages can be drawn as soon as possible. If it takes long to lay out all of it, only
     * what is around that page is loaded. That page has to look as it will in the whole book, but doesn't have to know its number.
     *
     * After [Loaded.PART], nothing but drawing that page is asked of the document until [loadDocument] has loaded the rest.
     * An engine that is always fast, or can't do this, doesn't need this function.
     *
     * @param position made by this engine, null for the first page
     */
    fun loadForPage(input: EngineInput, name: String, entryInArchive: String?, position: String?): Loaded =
        if (loadDocument(input, name, entryInArchive)) Loaded.WHOLE else Loaded.NOTHING

    /** Null if no book is open. */
    fun getLoadedFile(): LoadedFile?

    /** Draw the current page. [target] must have the size that was given to [resize]. */
    fun renderPage(target: PixelTarget): Boolean

    /**
     * Draw the current page as it will be when the book is laid out again, before that is done. Only of use if laying out
     * the book takes so long that a user would notice it, and this doesn't.
     *
     * The text has to be the same as [renderPage] would draw, but the number of the page need not be known yet.
     *
     * @param position go there before, as [goToPosition] does. null to stay
     * @return false if nothing was drawn: the book is laid out already, or that page can't be known before
     */
    fun renderPageAhead(target: PixelTarget, position: String? = null): Boolean = false

    /**
     * Lay out the book again if something has changed that needs it. Everything that asks for a place in the book would do
     * that by itself, but only this can be ended by [stopLayout].
     *
     * @return false if it was ended. Nothing is lost then: it is done again the next time.
     */
    fun layOut(): Boolean = true

    /**
     * End [layOut] if it runs now, because something else is about to change. Can be called from any thread, and must not
     * wait for it.
     */
    fun stopLayout() = Unit

    fun resize(width: Int, height: Int): Boolean

    /**
     * Execute a reader command.
     * @return true if the command was executed, false if it failed or the engine does not support it
     */
    fun processCommand(command: ReaderCommand, param: Int): Boolean

    fun requestRender(): Boolean

    fun getCurrentPageBookmark(): Bookmark?

    /**
     * The text of the current page, one paragraph per line.
     *
     * @return null if there is no text, as in a PDF.
     */
    fun getPageText(maxLength: Int): String?

    /**
     * Get position properties by xPath.
     *
     * @param xPath   if not null, path to a specific document tag. Null is interpreted as the current position.
     * @param extInfo Specifies whether the fields 'charCount' and 'imageCount' should be filed.
     * For page turn command 'extInfo' must be 'false' for maximum speed.
     * For bookmarking 'extInfo' must be 'true' for more accurate result (y position).
     * @return position properties as a new object if successful, null otherwise.
     */
    fun getPositionProps(xPath: String?, extInfo: Boolean = false): PositionProperties?

    fun getAvgTextLineHeight(): Int

    /**
     * Find a link near to specified window coordinates.
     * @param x
     * @param y
     * @param delta
     * @return
     */
    fun checkLink(x: Int, y: Int, delta: Int): String?

    /**
     * Check whether point of current document belongs to bookmark.
     *
     * @param x is X coordinate in document window
     * @param y is Y coordinate in document window
     * @return bookmark if point belongs to bookmark, null otherwise
     */
    fun checkBookmark(x: Int, y: Int): Bookmark?

    /**
     * Returns an image at the specified window coordinates.
     *
     * @param x is X coordinate in document window
     * @param y is Y coordinate in document window
     * @param allocator makes the memory for it. It can be transparent
     * @return null if there is no image, or a very small one
     */
    fun getEmbeddedImage(x: Int, y: Int, allocator: PixelAllocator): PixelTarget?

    /**
     * Returns all images found in the currently loaded document.
     *
     * @return array of DocumentImage with refName, width, height, and raw data,
     *         or null if no document is loaded
     */
    fun getDocumentImages(): Array<DocumentImage>?

    /**
     * Follow link.
     * @param link
     * @return
     */
    fun goLink(link: String): Boolean

    /**
     * Move the reading position.
     * @param xPath position made by this engine, see [ReaderEngineProvider]
     * @return false if the position is not found in the document
     */
    fun goToPosition(xPath: String, saveToHistory: Boolean): Boolean

    /**
     * Get engine settings
     * @param props object to save settings
     */
    fun getSettings(props: Properties): Boolean

    /**
     * Apply settings
     * @param props settings to apply, with the keys of [org.eu.nl.syu.yareader.settings.PropNames.Engine].
     * The keys are named after crengine-ng, but every engine gets the same ones; unknown keys must be ignored.
     */
    fun applySettings(props: Properties): Boolean

    /**
     * Set battery state, type of battery charger, battery charge level.
     * This is necessary to update the battery information in running title.
     *
     * @param batteryState battery state
     * @param batteryCharger battery charger
     * @param chargeLevel battery charge level
     */
    fun setBatteryState(
        batteryState: BatteryState,
        batteryCharger: BatteryCharger,
        chargeLevel: Int
    )

    /**
     * Checking if the time has changed since the clock was last drawn
     * @return true if time has changed, false otherwise.
     */
    fun isTimeChanged(): Boolean

    /**
     * Sets the view mode for scrolling regardless of settings
     * @param value true to set the scrolling mode, false to restore if it was previously changed
     * @return true if view mode is changed
     */
    fun setForceScrollViewMode(value: Boolean): Boolean

    /**
     * If document uses cache file, save all data to it.
     */
    fun updateCache(timeout: Long): CacheUpdateResult

    /**
     * Cancel document caching operation. Can be called from any thread, also while [updateCache] runs,
     * and must not wait for it.
     */
    fun cancelLongCachingOperation()

    /**
     * Fill book info fields using metadata from current book.
     *
     * Besides title, authors and so on, the engine must set `format` and `fileInfo.fingerprint`:
     * "sha256:" and the hash of the file. Copies and moved files are recognised by it.
     * After that it must call [BookInfo.reApplyExtraData].
     *
     * @param info
     * @param genresCollection to convert the genre codes of FB2 books to `genresIds`
     */
    fun updateBookInfo(
        info: BookInfo,
        genresCollection: GenresCollection? = null
    )

    /**
     * create empty document with specified message (e.g. to show errors)
     * @param title document's title
     * @param message document's body
     */
    fun createDefaultDocument(title: String, message: String)

    /**
     * Set background texture for this document
     * @param imageData
     * @param tiled
     */
    fun setPageBackgroundTexture(imageData: ByteArray?, tiled: Boolean)

    fun getTOC(): DocumentTOCItem?

    fun canGoBack(): Boolean

    fun getBookCoverData(): ByteArray?

    /**
     * Gets the current selection.
     * @param selection selection object where the result will be written
     * @return true if the selection is found in the document and is not empty, otherwise false
     */
    fun getSelection(selection: Selection): Boolean

    /**
     * Gets the current selection.
     * @return selection object, or null if there is no current selection or an error occurred
     */
    fun getSelection(): Selection?

    /**
     * Selects text in the specified rectangle. See [getSelectionPlaces] for how it gets to be seen.
     * @param startX x coordinate of the start of the selection
     * @param startY Y coordinate of the start of the selection
     * @param endX x coordinate of the end of the selection
     * @param endY y coordinate of the end of the selection
     * @param stickyBounds selection bounds stick to word bounds
     * @param selection selection object where the result will be written (may be null if the result is not needed)
     * @return true if the text is selected, false otherwise
     */
    fun selectText(
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        stickyBounds: Boolean,
        selection: Selection? = null
    ): Boolean

    /**
     * Selects what is between a place on the page and something that stays selected.
     *
     * @param from where that begins, as in [Selection.startXPtr]. @param to where it ends; can be the same
     * @param isWholeWords both ends go on to the end of their word
     * @param selection is told about the result
     * @return false if there is no text
     */
    fun extendSelection(from: String, to: String, x: Int, y: Int, isWholeWords: Boolean, selection: Selection): Boolean

    /**
     * Where the selected text is on the page that is shown. The engine doesn't draw it, except for what it has found
     * or chosen by itself: a search result or a sentence.
     *
     * @return left, top, right and bottom of each line
     */
    fun getSelectionPlaces(): IntArray

    /** The selected text in whole words, with what is left of its look, see [Quote.parse]. Not much longer than [most] characters. */
    fun getSelectionText(most: Int): String?

    /** @return whether the engine has drawn something of it, so that the page looks different now */
    fun clearSelection(): Boolean

    /** Where a point of the document is on the screen now. The end of a page still belongs to it. Null if it can't be seen, or no book is open. */
    fun docToWindowPoint(x: Int, y: Int): PagePoint?

    /**
     * Sets bookmarks for the currently open document/book.
     * @param bookInfo book info with bookmarks that need to be set
     */
    fun setBookmarks(bookInfo: BookInfo)

    /**
     * Set decimal separator char.
     * @param decimalPointChar decimal separator char
     */
    fun setDecimalPointChar(decimalPointChar: Char)

    fun applyPageInsets(insets: PageInsets, allowPageHeaderOverlap: Boolean)

    /**
     * Tell where the screen is rounded or has a camera, so that the status bar keeps clear of that.
     * An engine that draws no status bar can ignore it.
     *
     * @param shape in the coordinates of the page image
     */
    fun setScreenShape(shape: ScreenShape)

    /**
     * Set what the status bar calls the book, until another one is loaded. If a text is empty, then what the
     * file says is shown. The metadata of the document stay the same.
     */
    fun setShownDetails(title: String, authors: String)

    /** Set the color that marks the open page in the status bar. */
    fun setStatusAccentColor(color: Int)

    /**
     * Find all occurrences of text within a document
     * @param text search text
     * @param caseSensitivity case sensitive search
     * @param maxCount maximum results count
     * @return array of search result items, null if any errors occurred.
     *
     * If nothing is found, a non-null empty array is returned.
     */
    fun findTextAll(
        text: String,
        caseSensitivity: Boolean,
        maxCount: Int
    ): List<SearchResultItem>?

    /**
     * Select search result item and scroll to it. Clears existing selection.
     * @param searchResultItem search result item
     */
    fun selectSearchResult(searchResultItem: SearchResultItem): Boolean
}
