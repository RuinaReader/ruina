/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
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

package org.eu.nl.syu.yareader.image

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.engine.CREngineNGBinding
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.ui.screens.library.bookCoverFallbackBackgroundArgb
import org.eu.nl.syu.yareader.ui.screens.library.bookCoverFallbackForegroundArgb
import org.eu.nl.syu.yareader.ui.screens.library.bookCoverFallbackGlyph
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable

class BookCoverManager(
    private val context: Context,
    private val dbServiceAccessor: DBServiceAccessor,
    internal val crEngineNGBinding: CREngineNGBinding
) {

    interface BookCoverDrawableResultCallback {
        fun onResult(drawable: Drawable?)
    }

    private class UnavailableDrawable(
        context: Context,
        private val baseDrawable: Drawable,
        overlayResId: Int
    ) : Drawable() {
        private val mOverlayDrawable: Drawable?

        override fun draw(canvas: Canvas) {
            baseDrawable.draw(canvas)
            mOverlayDrawable?.draw(canvas)
        }

        override fun setBounds(bounds: Rect) {
            super.setBounds(bounds)
            baseDrawable.bounds = bounds
            mOverlayDrawable?.bounds = bounds
        }

        override fun setBounds(left: Int, top: Int, right: Int, bottom: Int) {
            super.setBounds(left, top, right, bottom)
            baseDrawable.bounds = bounds
            mOverlayDrawable?.bounds = bounds
        }

        override fun setAlpha(alpha: Int) {
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int {
            return PixelFormat.OPAQUE
        }

        init {
            mOverlayDrawable = ResourcesCompat.getDrawable(context.resources, overlayResId, null)
        }
    }

    /**
     * Get book cover as drawable.
     * If no book is found for this file, or the file cannot be processed, the callback is called with null as the drawable.
     */
    fun getBookCoverDrawable(
        bookFilePath: String,
        maxWidth: Int,
        maxHeight: Int,
        resultCallback: BookCoverDrawableResultCallback
    ) {
        // Find book in DB to get metadata (or fetch it from real book by engine)
        dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.findBooksByPathName(bookFilePath, object : DBService.BookSearchCallback {
                    override fun onBooksFound(books: Collection<BookInfo>?) {
                        var bookInfo: BookInfo? = null
                        books?.let {
                            val iter = it.iterator()
                            if (iter.hasNext())
                                bookInfo = iter.next()
                        }
                        if (null == bookInfo) {
                            // No such book in DB
                            // Retrieve metadata for book at this path from engine
                            //  and save to DB
                            BackgroundThread.postBackground {
                                val newBookInfo = crEngineNGBinding.getBookInfo(bookFilePath)
                                if (null != newBookInfo) {
                                    getBookCoverDrawable(
                                        newBookInfo,
                                        maxWidth,
                                        maxHeight,
                                        resultCallback
                                    )
                                    dbServiceAccessor.runWithService(object :
                                        DBServiceAccessor.Callback {
                                        override fun run(binder: DBServiceBinder) {
                                            binder.saveBookInfo(newBookInfo)
                                        }
                                    })
                                } else {
                                    resultCallback.onResult(null)
                                }
                            }
                        } else {
                            getBookCoverDrawable(bookInfo, maxWidth, maxHeight, resultCallback)
                        }
                    }
                })
            }
        })
    }

    fun getBookCoverDrawable(
        bookInfo: BookInfo,
        maxWidth: Int,
        maxHeight: Int,
        resultCallback: BookCoverDrawableResultCallback
    ) {
        val cacheKey = buildCoverCacheKey(bookInfo, maxWidth, maxHeight)
        synchronized(bitmapCacheLocker) {
            bitmapCache.get(cacheKey)
        }?.let { cachedBitmap ->
            if (!cachedBitmap.isRecycled) {
                deliverDrawableResult(resultCallback, makeCoverDrawable(cachedBitmap, bookInfo))
                return
            }
            synchronized(bitmapCacheLocker) {
                bitmapCache.remove(cacheKey)
            }
        }

        val shouldStartLoading = synchronized(pendingRequestsLocker) {
            val callbacks = pendingCoverRequests[cacheKey]
            if (callbacks != null) {
                callbacks.add(resultCallback)
                false
            } else {
                pendingCoverRequests[cacheKey] = mutableListOf(resultCallback)
                true
            }
        }
        if (!shouldStartLoading)
            return

        getBookCoverImageData(
            bookInfo,
            maxWidth,
            maxHeight,
            object : DBService.BookCoverDataResultCallback {
                override fun onResult(data: ByteArray?) {
                    if (null != data) {
                        BackgroundThread.postBackground {
                            val bitmap = crEngineNGBinding.drawBookCover(
                                data,
                                maxWidth,
                                maxHeight,
                                true,
                                null,
                                null,
                                null,
                                null,
                                0,
                                16
                            )
                            if (null != bitmap) {
                                log.debug("Successfully drawing cover on bitmap")
                                synchronized(bitmapCacheLocker) {
                                    bitmapCache.put(cacheKey, bitmap)
                                }
                                notifyPendingRequests(cacheKey, makeCoverDrawable(bitmap, bookInfo))
                            } else {
                                log.error("Failed to draw cover on bitmap for book $bookInfo")
                                notifyPendingRequests(cacheKey, null)
                            }
                        }
                    } else {
                        log.error("Failed obtain/generate cover for book $bookInfo")
                        notifyPendingRequests(cacheKey, null)
                    }
                }
            })
    }

    fun warmUpBookCoverDrawables(
        books: Collection<BookInfo>,
        maxWidth: Int,
        maxHeight: Int,
        maxCount: Int = DEFAULT_WARMUP_COUNT
    ) {
        if (books.isEmpty() || maxWidth <= 0 || maxHeight <= 0 || maxCount <= 0) {
            return
        }

        BackgroundThread.postBackground {
            val warmupBooks = ArrayList<BookInfo>(minOf(books.size, maxCount))
            val seenKeys = HashSet<String>()
            for (book in books) {
                val key = warmUpCacheKey(book)
                if (seenKeys.add(key)) {
                    warmupBooks.add(book)
                }
                if (warmupBooks.size >= maxCount) {
                    break
                }
            }

            for (book in warmupBooks) {
                try {
                    getBookCoverDrawable(book, maxWidth, maxHeight, NO_OP_DRAWABLE_RESULT)
                } catch (e: Exception) {
                    log.debug("Cover warmup failed for $book: $e")
                }
            }
        }
    }

    fun getBookCoverImageData(
        bookInfo: BookInfo,
        maxWidth: Int,
        maxHeight: Int,
        result: DBService.BookCoverDataResultCallback
    ) {
        if (bookInfo.fileInfo.pathNameWA != null) {
            dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                override fun run(binder: DBServiceBinder) {
                    binder.getBookCoverData(
                        bookInfo,
                        object : DBService.BookCoverDataResultCallback {
                            override fun onResult(data: ByteArray?) {
                                if (null == data) {
                                    log.debug("Book cover not found in database")
                                    // Not found in DB, fetch cover from file
                                    BackgroundThread.postBackground {
                                        var imgData = extractCoverDataFromBookSource(bookInfo, maxWidth, maxHeight)
                                if (null == imgData) {
                                    // there is no cover in the book file or it could not be obtained
                                    // generate a minimalistic fallback cover from the title/file name.
                                    log.debug("Book without cover or cover can't be obtained, generating fallback cover...")
                                            var titleOrFileName = ""
                                            if (!bookInfo.title.isNullOrEmpty())
                                                titleOrFileName = bookInfo.title!!
                                            if (bookInfo.authors.isNullOrEmpty() && bookInfo.series.isNullOrEmpty())
                                                bookInfo.fileInfo.fileName?.let {
                                                    titleOrFileName = it
                                                }
                                            val bitmap = createFallbackCoverBitmap(bookInfo, maxWidth, maxHeight)
                                            if (null != bitmap) {
                                                imgData = bitmapToPng(bitmap)
                                                if (imgData == null) {
                                                    log.error("Failed to compress generated book cover to png")
                                                }
                                            }
                                        }
                                        if (null != imgData) {
                                            binder.saveBookCoverData(bookInfo, imgData, null)
                                        }
                                        deliverCoverDataResult(result, imgData)
                                    }
                                } else {
                                    // Found in DB
                                    log.debug("Book cover found in DB")
                                    deliverCoverDataResult(result, data)
                                }
                            }
                        })
                }
            })
        } else {
            throw RuntimeException("postBookCoverDataQuery(): pathNameWA can't be null!")
        }
    }

    companion object {
        private val log = SRLog.create("bcover")
        private val bitmapCacheLocker = Any()
        private val fallbackGlyphLocker = Any()
        private val fallbackGlyphMap = HashMap<String, String>()
        private val pendingRequestsLocker = Any()
        private val pendingCoverRequests = HashMap<String, MutableList<BookCoverDrawableResultCallback>>()
        private val NO_OP_DRAWABLE_RESULT = object : BookCoverDrawableResultCallback {
            override fun onResult(drawable: Drawable?) = Unit
        }
        private const val DEFAULT_WARMUP_COUNT = 24
        private val bitmapCache: LruCache<String, Bitmap> by lazy {
            val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
            val cacheSizeKb = (maxMemoryKb / 16).coerceAtLeast(2048)
            object : LruCache<String, Bitmap>(cacheSizeKb) {
                override fun sizeOf(key: String, value: Bitmap): Int {
                    return (value.byteCount / 1024).coerceAtLeast(1)
                }
            }
        }

        fun clearMemoryCache() {
            synchronized(bitmapCacheLocker) {
                bitmapCache.evictAll()
            }
            synchronized(pendingRequestsLocker) {
                pendingCoverRequests.clear()
            }
        }
    }

    /**
     * Return a canonical fallback glyph for the given book. If a glyph was
     * previously used to generate a fallback bitmap for this book, that glyph is
     * returned so UI fallback rendering matches generated images.
     */
    fun getFallbackGlyph(bookInfo: BookInfo): String {
        val key = warmUpCacheKey(bookInfo)
        synchronized(fallbackGlyphLocker) {
            val existing = fallbackGlyphMap[key]
            if (existing != null) return existing
        }
        val computed = bookCoverFallbackGlyph(bookInfo)
        synchronized(fallbackGlyphLocker) {
            fallbackGlyphMap[key] = computed
        }
        return computed
    }

    private fun warmUpCacheKey(bookInfo: BookInfo): String {
        val fileInfo = bookInfo.fileInfo
        return fileInfo.pathNameWA
            ?: fileInfo.fingerprint
            ?: fileInfo.fileName
            ?: bookInfo.id?.toString()
            ?: "unknown"
    }

    private fun makeCoverDrawable(bitmap: Bitmap, bookInfo: BookInfo): Drawable {
        var drawable: Drawable = bitmap.toDrawable(context.resources)
        if (!isBookProbablyReadableFast(bookInfo.fileInfo)) {
            drawable = UnavailableDrawable(
                context,
                drawable,
                R.drawable.overlay_book_unavailable
            )
        }
        return drawable
    }

    private fun createFallbackCoverBitmap(bookInfo: BookInfo, maxWidth: Int, maxHeight: Int): Bitmap? {
        if (maxWidth <= 0 || maxHeight <= 0) {
            return null
        }

        val bitmap = createBitmap(maxWidth, maxHeight)
        val canvas = Canvas(bitmap)

        val backgroundArgb = bookCoverFallbackBackgroundArgb(bookInfo)
        canvas.drawColor(backgroundArgb)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.isDither = true

        val accent = Color.argb(36, 255, 255, 255)
        paint.color = accent
        canvas.drawRoundRect(
            RectF(0f, 0f, maxWidth.toFloat(), maxHeight.toFloat()),
            maxWidth * 0.08f,
            maxHeight * 0.08f,
            paint
        )

        // Use the canonical glyph so the bitmap renderer and UI agree.
        val glyph = getFallbackGlyph(bookInfo)
        // Log the glyph used to create the fallback bitmap so we can trace mismatches
        log.debug("createFallbackCoverBitmap: glyph='${glyph}', id=${bookInfo.id}, title='${bookInfo.title}', file='${bookInfo.fileInfo.fileName}'")
        paint.color = bookCoverFallbackForegroundArgb(backgroundArgb)
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = maxHeight * 0.58f

        val x = maxWidth / 2f
        val y = maxHeight / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(glyph, x, y, paint)

        return bitmap
    }

    private fun buildCoverCacheKey(bookInfo: BookInfo, maxWidth: Int, maxHeight: Int): String {
        val fileInfo = bookInfo.fileInfo
        val identity = fileInfo.pathNameWA
            ?: fileInfo.fingerprint
            ?: fileInfo.fileName
            ?: "unknown"
        return "$identity|${fileInfo.modificationTime}|$maxWidth|$maxHeight"
    }

    private fun notifyPendingRequests(cacheKey: String, drawable: Drawable?) {
        val callbacks = synchronized(pendingRequestsLocker) {
            pendingCoverRequests.remove(cacheKey)
        }
        callbacks?.forEach { cb ->
            try {
                deliverDrawableResult(cb, drawable)
            } catch (e: Exception) {
                log.error("Failed to notify cover callback: $e")
            }
        }
    }

    private fun deliverDrawableResult(
        callback: BookCoverDrawableResultCallback,
        drawable: Drawable?
    ) {
        BackgroundThread.postGUI(Runnable {
            callback.onResult(drawable)
        })
    }

    private fun deliverCoverDataResult(
        callback: DBService.BookCoverDataResultCallback,
        data: ByteArray?
    ) {
        BackgroundThread.postGUI(Runnable {
            callback.onResult(data)
        })
    }

    private fun isBookProbablyReadableFast(fileInfo: FileInfo): Boolean {
        val path = fileInfo.pathNameWA ?: return false
        if (path.startsWith("stream:/") || path.contains("://"))
            return true
        return fileInfo.isFileReadable
    }

    private fun extractCoverDataFromBookSource(
        bookInfo: BookInfo,
        maxWidth: Int,
        maxHeight: Int
    ): ByteArray? {
        val pathName = bookInfo.fileInfo.pathNameWA ?: return null
        if (!pathName.contains("://") && !pathName.startsWith("stream:/")) {
            var imgData = crEngineNGBinding.getBookCoverData(pathName)
            if (imgData == null && pathName.lowercase().endsWith(".pdf") && crEngineNGBinding.isPdfSupportEnabled()) {
                val pdfBitmap = crEngineNGBinding.getPdfCoverBitmap(pathName, maxWidth, maxHeight)
                if (pdfBitmap != null)
                    imgData = bitmapToPng(pdfBitmap)
            }
            return imgData
        }

        val uri = bookInfo.fileInfo.getReadableUri(context) ?: return null
        val tmpFile = if (uri.scheme == "file") {
            uri.path?.let { File(it) }
        } else {
            copyUriToTempFile(uri, bookInfo.fileInfo.fileName ?: "cover_source")
        }
        tmpFile ?: return null

        try {
            var imgData = crEngineNGBinding.getBookCoverData(tmpFile.absolutePath)
            if (imgData == null && tmpFile.name.lowercase().endsWith(".pdf") && crEngineNGBinding.isPdfSupportEnabled()) {
                val pdfBitmap = crEngineNGBinding.getPdfCoverBitmap(
                    tmpFile.absolutePath,
                    maxWidth,
                    maxHeight
                )
                if (pdfBitmap != null)
                    imgData = bitmapToPng(pdfBitmap)
            }
            return imgData
        } finally {
            if (uri.scheme != "file") {
                try {
                    tmpFile.delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun copyUriToTempFile(uri: Uri, fileNameHint: String): File? {
        val safeName = fileNameHint.replace('/', '_').replace('\\', '_')
        val outFile = File(context.cacheDir, "cover_${Utils.timeStamp()}_${safeName}")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            outFile
        } catch (e: Exception) {
            log.error("Failed to copy cover source to temp file: $e")
            outFile.delete()
            null
        }
    }

    private fun bitmapToPng(bitmap: Bitmap): ByteArray? {
        return try {
            val outputStream = ByteArrayOutputStream()
            // parameter quality is ignored for PNG format
            val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 0, outputStream)
            val bytes = if (ok) outputStream.toByteArray() else null
            outputStream.close()
            bytes
        } catch (e: IOException) {
            log.error("I/O error: $e")
            null
        }
    }
}
