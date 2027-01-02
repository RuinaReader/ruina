/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentImage
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.PositionProperties
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.SearchResultItem
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.reader.ScreenShape
import org.eu.nl.syu.yareader.reader.Selection
import java.util.Properties

/**
 * Accessor for crengine-ng' LVDocView instance.
 * All operations on this LVDocView instance must be performed on a special 'BackgroundThread' thread.
 */
@org.eu.nl.syu.yareader.engine.UsedInJNI
class LVDocViewWrapper : EngineDocument {

    // internal native data
    private var mNativeDataPointer: Long = 0
    private val mSyncObject = Any()
    private var mWidth = 0
    private var mHeight = 0

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    @SuppressWarnings("unused") // used in jni
    private var jni_docviewCallback: DocViewCallback? = null

    /**
     * Create new LVDocView instance.
     */
    override fun createDocView() {
        BackgroundThread.ensureBackground()
        synchronized(mSyncObject) {
            mNativeDataPointer = newLVDocView_native()
        }
    }

    override fun recycle() {
        BackgroundThread.ensureBackground()
        synchronized(mSyncObject) {
            if (0L != mNativeDataPointer) {
                deleteLVDocView_native(mNativeDataPointer)
                mNativeDataPointer = 0
            }
        }
    }

    /**
     * Set document callback.
     * Since all operations on this LVDocView instance are performed on a special background thread,
     * all functions in this callback will also be called on the same background thread.
     *
     * @param docviewCallback is callback to set
     */
    override fun setDocViewCallback(docviewCallback: DocViewCallback?) {
        jni_docviewCallback = docviewCallback
    }

    override fun loadDocument(input: EngineInput, name: String, entryInArchive: String?, metadataOnly: Boolean): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            return loadDocument_native(mNativeDataPointer, input.path, input.bytes, input.descriptor, input.fingerprint, name, entryInArchive, metadataOnly)
        }
    }

    override fun loadForPage(input: EngineInput, name: String, entryInArchive: String?, position: String?): EngineDocument.Loaded {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return EngineDocument.Loaded.NOTHING
        }
        val result = synchronized(mSyncObject) {
            loadForPage_native(mNativeDataPointer, input.path, input.bytes, input.descriptor, input.fingerprint, name, entryInArchive, position)
        }
        return EngineDocument.Loaded.entries[result]
    }

    override fun getLoadedFile(): LoadedFile? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        val file = LoadedFile()
        synchronized(mSyncObject) {
            return if (getLoadedFile_native(mNativeDataPointer, file)) file else null
        }
    }

    override fun renderPage(target: PixelTarget): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        val start = System.currentTimeMillis()
        synchronized(mSyncObject) {
            renderPage_native(mNativeDataPointer, target)
        }
        val duration = System.currentTimeMillis() - start
        if (duration > 50)
            log.info("renderPage took $duration ms")
        return true
    }

    override fun renderPageAhead(target: PixelTarget, position: String?): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) return false
        synchronized(mSyncObject) {
            return renderPageAhead_native(mNativeDataPointer, target, position)
        }
    }

    override fun layOut(): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) return true
        synchronized(mSyncObject) {
            return layOut_native(mNativeDataPointer)
        }
    }

    override fun stopLayout() {
        // For any thread, so not `synchronized`: that would wait for the layout
        if (0L != mNativeDataPointer) stopLayout_native(mNativeDataPointer)
    }

    override fun resize(width: Int, height: Int): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        mWidth = width
        mHeight = height
        synchronized(mSyncObject) {
            resize_native(mNativeDataPointer, mWidth, mHeight)
        }
        return true
    }

    override fun processCommand(command: ReaderCommand, param: Int): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        val start = System.currentTimeMillis()
        val res: Boolean
        synchronized(mSyncObject) {
            res = processCommand_native(mNativeDataPointer, command.nativeId, param)
        }
        val duration = System.currentTimeMillis() - start
        if (duration > 50)
            log.info("processCommand($command, $param) took $duration ms")
        return res
    }

    override fun requestRender(): Boolean {
        BackgroundThread.ensureBackground()
        return processCommand(ReaderCommand.DCMD_REQUEST_RENDER, 0)
    }

    override fun getCurrentPageBookmark(): Bookmark? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            return getCurrentPageBookmark_native(mNativeDataPointer)
        }
    }

    /**
     * The text of the current page, one paragraph per line.
     *
     * @return null if there is no text, as in a PDF.
     */
    override fun getPageText(maxLength: Int): String? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            // The engine takes 0 for no limit
            return getPageText_native(mNativeDataPointer, maxLength.coerceAtLeast(1))
        }
    }

    /**
     * Get position properties by xPath.
     *
     * @param xPath   if not null, path to a specific document tag. Null is interpreted as the current position.
     * @param extInfo Specifies whether the fields 'charCount' and 'imageCount' should be filed.
     * For page turn command 'extInfo' must be 'false' for maximum speed.
     * For bookmarking 'extInfo' must be 'true' for more accurate result (y position).
     * @return position properties as a new object if successful, null otherwise.
     */
    override fun getPositionProps(xPath: String?, extInfo: Boolean): PositionProperties? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            return getPositionProps_native(mNativeDataPointer, xPath, extInfo)
        }
    }

    override fun getAvgTextLineHeight(): Int {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return -1
        }
        synchronized(mSyncObject) {
            return getAvgTextLineHeight_native(mNativeDataPointer)
        }
    }

    /**
     * Find a link near to specified window coordinates.
     * @param x
     * @param y
     * @param delta
     * @return
     */
    override fun checkLink(x: Int, y: Int, delta: Int): String? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            return checkLink_native(mNativeDataPointer, x, y, delta)
        }
    }

    /**
     * Check whether point of current document belongs to bookmark.
     *
     * @param x is X coordinate in document window
     * @param y is Y coordinate in document window
     * @return bookmark if point belongs to bookmark, null otherwise
     */
    override fun checkBookmark(x: Int, y: Int): Bookmark? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            val dstBookmark = Bookmark()
            if (checkBookmark_native(mNativeDataPointer, x, y, dstBookmark))
                return dstBookmark
            return null
        }
    }

    /**
     * Returns an image at the specified window coordinates.
     *
     * @param x is X coordinate in document window
     * @param y is Y coordinate in document window
     * @param allocator makes the memory for it
     * @return null if there is no image
     */
    override fun getEmbeddedImage(x: Int, y: Int, allocator: PixelAllocator): PixelTarget? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            return getEmbeddedImage_native(mNativeDataPointer, x, y, allocator)
        }
    }

    /**
     * Returns all images found in the currently loaded document.
     *
     * @return array of DocumentImage with refName, width, height, and raw data,
     *         or null if no document is loaded
     */
    override fun getDocumentImages(): Array<DocumentImage>? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            return getDocumentImages_native(mNativeDataPointer)
        }
    }

    /**
     * Follow link.
     * @param link
     * @return
     */
    override fun goLink(link: String): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            return goLink_native(mNativeDataPointer, link)
        }
    }

    /**
     * Move reading position to specified xPath.
     * @param xPath
     * @return
     */
    override fun goToPosition(xPath: String, saveToHistory: Boolean): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            return goToPosition_native(mNativeDataPointer, xPath, saveToHistory)
        }
    }

    /**
     * Get engine settings
     * @param props object to save settings
     */
    override fun getSettings(props: Properties): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            return getSettings_native(mNativeDataPointer, props)
        }
    }

    /**
     * Apply settings
     * @param props settings to apply
     */
    override fun applySettings(props: Properties): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            return applySettings_native(mNativeDataPointer, props)
        }
    }

    /**
     * Set battery state, type of battery charger, battery charge level.
     * This is necessary to update the battery information in running title.
     *
     * @param batteryState battery state
     * @param batteryCharger battery charger
     * @param chargeLevel battery charge level
     */
    override fun setBatteryState(
        batteryState: BatteryState,
        batteryCharger: BatteryCharger,
        chargeLevel: Int
    ) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            setBatteryState_native(
                mNativeDataPointer,
                nativeCode(batteryState),
                nativeCode(batteryCharger),
                chargeLevel
            )
        }
    }

    /**
     * Checking if the time has changed since the clock was last drawn
     * @return true if time has changed, false otherwise.
     */
    override fun isTimeChanged(): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            return isTimeChanged_native(mNativeDataPointer)
        }
    }

    /**
     * Sets the view mode for scrolling regardless of settings
     * @param value true to set the scrolling mode, false to restore if it was previously changed
     * @return true if view mode is changed
     */
    override fun setForceScrollViewMode(value: Boolean): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        return setForceScrollViewMode_native(mNativeDataPointer, value)
    }

    /**
     * If document uses cache file, save all data to it.
     */
    override fun updateCache(timeout: Long): CacheUpdateResult {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return CacheUpdateResult.ERROR
        }
        synchronized(mSyncObject) {
            return when (updateCache_native(mNativeDataPointer, timeout)) {
                0 -> CacheUpdateResult.DONE
                1 -> CacheUpdateResult.TIMEOUT
                2 -> CacheUpdateResult.ERROR
                else -> CacheUpdateResult.ERROR
            }
        }
    }

    /**
     * Cancel document caching operation.
     */
    override fun cancelLongCachingOperation() {
        // This function can be called from any thread
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        // we can't use `synchronized` here to avoid blocking the calling thread
        cancelLongCachingOperation_native(mNativeDataPointer)
    }

    /**
     * Fill book info fields using metadata from current book.
     * @param info
     */
    override fun updateBookInfo(
        info: BookInfo,
        genresCollection: GenresCollection?
    ) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            updateBookInfo_native(mNativeDataPointer, info)
            // Apply extra data again as some properties may have changed
            info.reApplyExtraData()
            if (DocumentFormat.FB2 == info.format) {
                // TODO: investigate what needed for fb3 format
                // Now we need to convert the "keywords" field into genre codes
                genresCollection?.let { genres ->
                    // FB2 genre codes are written in the "keywords" field in the JNI code.
                    //  see CRJNIEnv::updateBookInfo()
                    val keywords = info.keywords
                    if (keywords?.isNotEmpty() == true) {
                        val unknownGenresFab = HashSet<String>()
                        val genresFab = HashSet<Int>()
                        for (genreCode in keywords) {
                            val code = genreCode.trim()
                            val genre = genres.byCode(code)
                            if (null != genre)
                                genresFab.add(genre.id)
                            else
                                unknownGenresFab.add(code)
                        }
                        if (genresFab.isNotEmpty())
                            info.genresIds = genresFab
                        else
                            info.genresIds = null
                        if (unknownGenresFab.isNotEmpty())
                            info.unsupportedGenres = unknownGenresFab
                        else
                            info.unsupportedGenres = null
                        // nullify after processing, since genres are stored in keywords temporarily
                        info.keywords = null
                    }
                }
            }
        }
    }

    /**
     * create empty document with specified message (e.g. to show errors)
     * @param title document's title
     * @param message document's body
     */
    override fun createDefaultDocument(title: String, message: String) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            createDefaultDocument_native(mNativeDataPointer, title, message)
        }
    }

    /**
     * Set background texture for this docview
     * @param imageData
     * @param tiled
     */
    override fun setPageBackgroundTexture(imageData: ByteArray?, tiled: Boolean) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            setPageBackgroundTexture_native(mNativeDataPointer, imageData, tiled)
        }
    }

    override fun getTOC(): DocumentTOCItem? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            return getTOC_native(mNativeDataPointer)
        }
    }

    override fun canGoBack(): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            return canGoBack_native(mNativeDataPointer)
        }
    }

    override fun getBookCoverData(): ByteArray? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            return getBookCoverData_native(mNativeDataPointer)
        }
    }

    /**
     * Gets the current selection.
     * @param selection selection object where the result will be written
     * @return true if the selection is found in the document and is not empty, otherwise false
     */
    override fun getSelection(selection: Selection): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        var res: Boolean
        synchronized(mSyncObject) {
            res = getSelection_native(mNativeDataPointer, selection)
            if (res && selection.isEmpty)
                res = false
        }
        return res
    }

    /**
     * Gets the current selection.
     * @return selection object, or null if there is no current selection or an error occurred
     */
    override fun getSelection(): Selection? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            val selection = Selection()
            val res = getSelection_native(mNativeDataPointer, selection)
            if (res && selection.isNotEmpty)
                return selection
        }
        return null
    }

    /**
     * Selects text in the specified rectangle.
     * @param startX x coordinate of the start of the selection
     * @param startY Y coordinate of the start of the selection
     * @param endX x coordinate of the end of the selection
     * @param endY y coordinate of the end of the selection
     * @param stickyBounds selection bounds stick to word bounds
     * @param selection selection object where the result will be written (may be null if the result is not needed)
     * @return selection object, or null if there is no current selection or an error occurred
     */
    override fun selectText(
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        stickyBounds: Boolean,
        selection: Selection?
    ): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            var res =
                selectText_native(mNativeDataPointer, startX, startY, endX, endY, stickyBounds)
            if (res && null != selection)
                res = getSelection_native(mNativeDataPointer, selection)
            return res
        }
    }

    override fun extendSelection(from: String, to: String, x: Int, y: Int, isWholeWords: Boolean, selection: Selection): Boolean = onView(false) {
        extendSelection_native(it, from, to, x, y, isWholeWords) && getSelection_native(it, selection)
    }

    override fun getSelectionPlaces(): IntArray = onView(null) { getSelectionPlaces_native(it) } ?: IntArray(0)

    override fun getSelectionText(most: Int): String? = onView(null) { getSelectionText_native(it, most) }

    override fun clearSelection(): Boolean = onView(false) { clearSelection_native(it) }

    /** @return [otherwise] if this is closed already */
    private inline fun <T> onView(otherwise: T, work: (Long) -> T): T {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return otherwise
        }
        return synchronized(mSyncObject) { work(mNativeDataPointer) }
    }

    override fun docToWindowPoint(x: Int, y: Int): PagePoint? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        val point = PagePoint(x, y)
        synchronized(mSyncObject) {
            return if (docToWindowPoint_native(mNativeDataPointer, point)) point else null
        }
    }

    /**
     * Sets bookmarks for the currently open document/book.
     * @param bookInfo book info with bookmarks that need to be set
     */
    override fun setBookmarks(bookInfo: BookInfo) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        val count = bookInfo.bookmarkCount
        val bookmarks = if (count > 0) {
            Array(count) { i -> bookInfo.getBookmark(i) }
        } else {
            null
        }
        synchronized(mSyncObject) {
            setBookmarks_native(mNativeDataPointer, bookmarks)
        }
    }

    /**
     * Set decimal separator char.
     * @param decimalPointChar decimal separator char
     */
    override fun setDecimalPointChar(decimalPointChar: Char) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            setDecimalPointChar_native(mNativeDataPointer, decimalPointChar)
        }
    }

    override fun applyPageInsets(insets: PageInsets, allowPageHeaderOverlap: Boolean) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            applyPageInsets_native(
                mNativeDataPointer,
                insets.left,
                insets.top,
                insets.right,
                insets.bottom,
                allowPageHeaderOverlap
            )
        }
    }

    /**
     * Tell where the screen is rounded or has a camera, the status bar keeps clear of that
     * @param shape in the coordinates of the page image
     */
    override fun setScreenShape(shape: ScreenShape) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            setScreenShape_native(mNativeDataPointer, shape.cornerValues(), shape.cutoutValues())
        }
    }

    /**
     * Set what the status bar calls the book, instead of what the file says
     */
    override fun setShownDetails(title: String, authors: String) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            setShownDetails_native(mNativeDataPointer, title, authors)
        }
    }

    /**
     * Set the color that marks the open page in the status bar
     */
    override fun setStatusAccentColor(color: Int) {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return
        }
        synchronized(mSyncObject) {
            setStatusAccentColor_native(mNativeDataPointer, color)
        }
    }

    /**
     * Find all occurrences of text within a document
     * @param text search text
     * @param caseSensitivity case sensitive search
     * @param maxCount maximum results count
     * @return array of search result items, null if any errors occurred.
     *
     * If nothing is found, a non-null empty array is returned.
     */
    override fun findTextAll(
        text: String,
        caseSensitivity: Boolean,
        maxCount: Int
    ): List<SearchResultItem>? {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return null
        }
        synchronized(mSyncObject) {
            val results = findTextAll_native(mNativeDataPointer, text, caseSensitivity, maxCount)
            if (null != results) {
                val list = ArrayList<SearchResultItem>()
                for (item in results)
                    item?.let { list.add(it) }
                return list
            }
            return null
        }
    }

    /**
     * Select search result item and scroll to it. Clears existing selection.
     * @param searchResultItem search result item
     */
    override fun selectSearchResult(searchResultItem: SearchResultItem): Boolean {
        BackgroundThread.ensureBackground()
        if (0L == mNativeDataPointer) {
            log.error("Attempt to call a native function with an uninitialized object.")
            return false
        }
        synchronized(mSyncObject) {
            return selectSearchResult_native(mNativeDataPointer, searchResultItem)
        }
    }

    private external fun newLVDocView_native(): Long
    private external fun deleteLVDocView_native(instance: Long)

    private external fun loadDocument_native(
        instance: Long,
        path: String?,
        bytes: ByteArray?,
        descriptor: Int,
        fingerprint: String?,
        name: String,
        entryInArchive: String?,
        metadataOnly: Boolean
    ): Boolean

    private external fun loadForPage_native(
        instance: Long,
        path: String?,
        bytes: ByteArray?,
        descriptor: Int,
        fingerprint: String?,
        name: String,
        entryInArchive: String?,
        position: String?
    ): Int

    private external fun getLoadedFile_native(instance: Long, file: LoadedFile): Boolean

    private external fun renderPage_native(instance: Long, target: PixelTarget)
    private external fun renderPageAhead_native(instance: Long, target: PixelTarget, position: String?): Boolean
    private external fun layOut_native(instance: Long): Boolean
    private external fun stopLayout_native(instance: Long)
    private external fun resize_native(instance: Long, width: Int, height: Int)
    private external fun processCommand_native(instance: Long, command: Int, param: Int): Boolean
    private external fun getCurrentPageBookmark_native(instance: Long): Bookmark?
    private external fun getPageText_native(instance: Long, maxLength: Int): String?
    private external fun getPositionProps_native(
        instance: Long,
        xPath: String?,
        extInfo: Boolean
    ): PositionProperties?

    private external fun getAvgTextLineHeight_native(instance: Long): Int
    private external fun checkLink_native(instance: Long, x: Int, y: Int, delta: Int): String?
    private external fun checkBookmark_native(
        instance: Long,
        x: Int,
        y: Int,
        dstBookmark: Bookmark
    ): Boolean

    private external fun getEmbeddedImage_native(instance: Long, x: Int, y: Int, allocator: PixelAllocator): PixelTarget?

    private external fun goLink_native(instance: Long, link: String): Boolean
    private external fun goToPosition_native(
        instance: Long,
        xPath: String,
        saveToHistory: Boolean
    ): Boolean

    private external fun getSettings_native(instance: Long, props: Properties): Boolean
    private external fun applySettings_native(instance: Long, props: Properties): Boolean
    private external fun setBatteryState_native(
        instance: Long,
        batteryState: Int,
        batteryCharger: Int,
        chargeLevel: Int
    )

    private external fun isTimeChanged_native(instance: Long): Boolean
    private external fun updateCache_native(instance: Long, timeout: Long): Int
    private external fun cancelLongCachingOperation_native(instance: Long)
    private external fun updateBookInfo_native(instance: Long, info: BookInfo)
    private external fun createDefaultDocument_native(
        instance: Long,
        title: String,
        message: String
    )

    private external fun setPageBackgroundTexture_native(
        instance: Long,
        imageData: ByteArray?,
        tiled: Boolean
    )

    private external fun getTOC_native(instance: Long): DocumentTOCItem?
    private external fun canGoBack_native(instance: Long): Boolean
    private external fun getBookCoverData_native(instance: Long): ByteArray?
    private external fun getSelection_native(instance: Long, selection: Selection): Boolean
    private external fun selectText_native(
        instance: Long,
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        stickyBounds: Boolean
    ): Boolean

    private external fun extendSelection_native(instance: Long, from: String, to: String, x: Int, y: Int, isWholeWords: Boolean): Boolean
    private external fun getSelectionPlaces_native(instance: Long): IntArray?
    private external fun getSelectionText_native(instance: Long, most: Int): String?
    private external fun clearSelection_native(instance: Long): Boolean
    private external fun docToWindowPoint_native(instance: Long, point: PagePoint): Boolean
    private external fun setBookmarks_native(instance: Long, bookmarks: Array<Bookmark>?)
    private external fun setForceScrollViewMode_native(instance: Long, value: Boolean): Boolean
    private external fun setDecimalPointChar_native(instance: Long, decimalPointChar: Char)
    private external fun applyPageInsets_native(
        instance: Long,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        allowPageHeaderOverlap: Boolean
    )

    private external fun setScreenShape_native(instance: Long, corners: IntArray, cutouts: IntArray)
    private external fun setShownDetails_native(instance: Long, title: String, authors: String)
    private external fun setStatusAccentColor_native(instance: Long, color: Int)

    private external fun findTextAll_native(
        instance: Long,
        text: String,
        caseSensitivity: Boolean,
        maxCount: Int
    ): Array<SearchResultItem?>?

    private external fun selectSearchResult_native(
        instance: Long,
        searchResultItem: SearchResultItem
    ): Boolean

    private external fun getDocumentImages_native(instance: Long): Array<DocumentImage>?

    companion object {
        private val log = SRLog.create("doc")

        // See CR_BATTERY_* in <crengine-ng>/include/lvdocview.h
        private fun nativeCode(state: BatteryState): Int = when (state) {
            BatteryState.NoBattery -> -2
            BatteryState.Discharging -> -3
            BatteryState.Charging -> -1
        }

        private fun nativeCode(charger: BatteryCharger): Int = when (charger) {
            BatteryCharger.None -> 1
            BatteryCharger.AC -> 2
            BatteryCharger.USB -> 3
            BatteryCharger.Wireless -> 4
        }
    }

    init {
        synchronized(mSyncObject) {
            mNativeDataPointer = 0
        }
    }
}

internal val EngineInput.path: String?
    get() = (this as? EngineInput.OnDisk)?.file?.path

internal val EngineInput.bytes: ByteArray?
    get() = (this as? EngineInput.InMemory)?.bytes

internal val EngineInput.descriptor: Int
    get() = (this as? EngineInput.Opened)?.descriptor ?: -1
