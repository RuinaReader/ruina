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

package org.eu.nl.syu.yareader.reader.helpers

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.Toast
import org.eu.nl.syu.yareader.image.ImageNames
import org.eu.nl.syu.mygesturedetector.MyGestureDetector
import org.eu.nl.syu.yareader.helpers.OnCloseListener
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.image.ImageExporter
import org.eu.nl.syu.yareader.image.PageImageCache
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReaderView
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

internal class ImageViewer(
    private val mReaderView: ReaderView,
    private val mImage: PageImageCache,
    private val mBookTitle: String? = null,
    private val mBookId: Long? = null
) :
    MyGestureDetector.MyOnGestureListener,
    ScaleGestureDetector.OnScaleGestureListener {
    internal var onCloseListener: OnCloseListener? = null
    private var mX: Int = 0
    private var mY: Int = 0
    private val mWidth = mImage.bitmap!!.width
    private val mHeight = mImage.bitmap!!.height
    private val mBufWidth = mReaderView.mRenderWidth
    private val mBufHeight = mReaderView.mRenderHeight
    private var mScaledWidth = mWidth
    private var mScaledHeight = mHeight
    private var mScaleFactor = 1f
    private val mDetector = MyGestureDetector(mReaderView.context, this)
    private val mScaleDetector: ScaleGestureDetector =
        ScaleGestureDetector(mReaderView.context, this)
    private var mGestScaleActive = false
    private var mControlsVisible = false
    private val mHandler = Handler(Looper.getMainLooper())
    private val mHideControlsRunnable: Runnable = Runnable { hideButtonBar() }
    private val mFilterBitmapPaint: Paint
    private val mQuickPaint: Paint

    private fun lockOrientation() {
        mReaderView.activityControl?.lockOrientation()
    }

    private fun unlockOrientation() {
        mReaderView.activityControl?.unlockOrientation()
    }

    private fun centerIfLessThanScreen() {
        if (mScaledHeight < mBufHeight)
            mY = (mBufHeight - mScaledHeight) / 2
        if (mScaledWidth < mBufWidth)
            mX = (mBufWidth - mScaledWidth) / 2
    }

    private fun fixScreenBounds() {
        if (mScaledHeight >= mBufHeight) {
            if (mY < mBufHeight - mScaledHeight)
                mY = mBufHeight - mScaledHeight
            if (mY > 0)
                mY = 0
        }
        if (mScaledWidth >= mBufWidth) {
            if (mX < mBufWidth - mScaledWidth)
                mX = mBufWidth - mScaledWidth
            if (mX > 0)
                mX = 0
        }
    }

    private fun updatePosition() {
        centerIfLessThanScreen()
        fixScreenBounds()
        mReaderView.asyncDrawPage()
    }

    private fun showButtonBar() {
        mControlsVisible = true
        mHandler.removeCallbacks(mHideControlsRunnable)
        mReaderView.activityControl?.showImageViewerControls(
            onZoomIn = {
                zoomIn()
                showButtonBar()
            },
            onZoom100 = {
                zoom100()
                showButtonBar()
            },
            onZoomFit = {
                zoomToFit()
                showButtonBar()
            },
            onZoomOut = {
                zoomOut()
                showButtonBar()
            },
            onSave = {
                saveCurrentImage()
                showButtonBar()
            },
            onClose = { close() }
        )
        mHandler.postDelayed(mHideControlsRunnable, 3000)
    }

    private fun hideButtonBar() {
        mHandler.removeCallbacks(mHideControlsRunnable)
        if (!mControlsVisible)
            return
        mControlsVisible = false
        mReaderView.activityControl?.hideImageViewerControls()
    }

    private fun zoomIn() {
        zoomIn(mBufWidth / 2, mBufHeight / 2)
    }

    private fun zoomIn(refPointX: Int, refPointY: Int) {
        if (mScaleFactor < 4) {
            val lx: Float = (refPointX - mX) / mScaleFactor
            val ly: Float = (refPointY - mY) / mScaleFactor
            val oldScale = mScaleFactor
            mScaleFactor *= 2f
            mX += (lx * (oldScale - mScaleFactor)).toInt()
            mY += (ly * (oldScale - mScaleFactor)).toInt()
            mScaledHeight = (mHeight * mScaleFactor).toInt()
            mScaledWidth = (mWidth * mScaleFactor).toInt()
            updatePosition()
        }
    }

    private fun zoomOut() {
        zoomOut(mBufWidth / 2, mBufHeight / 2)
    }

    private fun zoomOut(refPointX: Int, refPointY: Int) {
        if (mScaledWidth >= mWidth || mScaledHeight >= mHeight) {
            val lx: Float = (refPointX - mX) / mScaleFactor
            val ly: Float = (refPointY - mY) / mScaleFactor
            val oldScale = mScaleFactor
            mScaleFactor /= 2f
            mX += (lx * (oldScale - mScaleFactor)).toInt()
            mY += (ly * (oldScale - mScaleFactor)).toInt()
            mScaledHeight = (mHeight * mScaleFactor).toInt()
            mScaledWidth = (mWidth * mScaleFactor).toInt()
            updatePosition()
        }
    }

    private fun zoom100() {
        zoom100(mBufWidth / 2, mBufHeight / 2)
    }

    private fun zoom100(refPointX: Int, refPointY: Int) {
        val lx: Float = (refPointX - mX) / mScaleFactor
        val ly: Float = (refPointY - mY) / mScaleFactor
        val oldScale = mScaleFactor
        mScaleFactor = 1f
        mX += (lx * (oldScale - mScaleFactor)).toInt()
        mY += (ly * (oldScale - mScaleFactor)).toInt()
        mScaledWidth = mWidth
        mScaledHeight = mHeight
        updatePosition()
    }

    private fun zoomToFit() {
        val xscale = mBufWidth.toFloat() / mWidth.toFloat()
        val yscale = mBufHeight.toFloat() / mHeight.toFloat()
        if (xscale < yscale) {
            mScaledWidth = mBufWidth
            mScaledHeight = (mHeight.toFloat() * xscale).toInt()
        } else {
            mScaledWidth = (mWidth.toFloat() * yscale).toInt()
            mScaledHeight = mBufHeight
        }
        mScaleFactor = mScaledWidth.toFloat() / mWidth.toFloat()
        updatePosition()
    }

    private val step: Int
        get() {
            var max = mBufHeight
            if (max < mBufWidth)
                max = mBufWidth
            return max / 10
        }

    private fun moveBy(dx: Int, dy: Int) {
        mX += dx
        mY += dy
        updatePosition()
    }

    fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        var code = keyCode
        if (code == 0)
            code = event.scanCode
        when (code) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                zoomIn()
                return true
            }

            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                zoomOut()
                return true
            }

            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ENDCALL -> {
                close()
                return true
            }

            KeyEvent.KEYCODE_DPAD_LEFT -> {
                moveBy(step, 0)
                return true
            }

            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                moveBy(-step, 0)
                return true
            }

            KeyEvent.KEYCODE_DPAD_UP -> {
                moveBy(0, step)
                return true
            }

            KeyEvent.KEYCODE_DPAD_DOWN -> {
                moveBy(0, -step)
                return true
            }
        }
        return false
    }

    fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        var code = keyCode
        if (code == 0)
            code = event.scanCode
        when (code) {
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ENDCALL -> {
                close()
                return true
            }
        }
        return false
    }

    fun onTouchEvent(event: MotionEvent): Boolean {
        val res1 = mDetector.onTouchEvent(event)
        val res2 = mScaleDetector.onTouchEvent(event)
        return res1 or res2
    }

    override fun onFling(
        e1: MotionEvent?,
        e2: MotionEvent,
        velocityX: Float,
        velocityY: Float
    ): Boolean {
        //Log.v(TAG, "onFling()")
        if (mGestScaleActive)
            return false
        return true
    }

    override fun onScroll(
        e1: MotionEvent?,
        e2: MotionEvent,
        distanceX: Float,
        distanceY: Float
    ): Boolean {
        //Log.v(TAG, "onScroll() $distanceX, $distanceY")
        if (mGestScaleActive)
            return false
        moveBy(-distanceX.toInt(), -distanceY.toInt())
        return true
    }

    override fun onLongPress(e: MotionEvent) {
        if (mGestScaleActive)
            return
        close()
    }

    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
        if (mGestScaleActive)
            return false
        if (mControlsVisible)
            hideButtonBar()
        else
            showButtonBar()
        return true
    }

    override fun onDoubleTap(e: MotionEvent): Boolean {
        if (mGestScaleActive)
            return false
        //if (null == e)
        //    return false
        // Zoom in on double tap
        zoomIn(e.x.toInt(), e.y.toInt())
        showButtonBar()
        return true
    }

    override fun onDoubleTapEvent(e: MotionEvent): Boolean {
        if (mGestScaleActive)
            return false
        return true
    }

    override fun onUp(e: MotionEvent): Boolean {
        if (mGestScaleActive)
            return false
        return true
    }

    override fun onDown(e: MotionEvent): Boolean {
        if (mGestScaleActive)
            return false
        return true
    }

    override fun onShowPress(e: MotionEvent) {
    }

    override fun onSingleTapUp(e: MotionEvent): Boolean {
        if (mGestScaleActive)
            return false
        return true
    }

    override fun onScale(det: ScaleGestureDetector): Boolean {
        if (!mGestScaleActive)
            return false
        //if (null == det)
        //    return false
        if ((det.scaleFactor > 1f && mScaleFactor < 4f) ||
            (det.scaleFactor < 1f && (mScaledWidth >= mBufWidth || mScaledHeight >= mBufHeight))
        ) {
            val lx: Float = (det.focusX - mX) / mScaleFactor
            val ly: Float = (det.focusY - mY) / mScaleFactor
            val oldScale = mScaleFactor
            mScaleFactor *= det.scaleFactor
            mX += (lx * (oldScale - mScaleFactor)).toInt()
            mY += (ly * (oldScale - mScaleFactor)).toInt()
            mScaledWidth = (mScaleFactor * mWidth).toInt()
            mScaledHeight = (mScaleFactor * mHeight).toInt()
            updatePosition()
            log.debug("onScale(): new scale=$mScaleFactor")
        }
        return true
    }

    override fun onScaleBegin(det: ScaleGestureDetector): Boolean {
        mGestScaleActive = true
        return true
    }

    override fun onScaleEnd(det: ScaleGestureDetector) {
        mGestScaleActive = false
        showButtonBar()
        mReaderView.asyncDrawPage()
    }

    private fun saveCurrentImage() {
        val bitmap = mImage.bitmap ?: return
        val context = mReaderView.context
        val appPrefs = context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        val syncDirUriString = appPrefs.getString(PropNames.App.SYNC_DIR, "") ?: ""
        if (syncDirUriString.isEmpty()) {
            Toast.makeText(context, textOf(Res.string.sync_dir_not_set), Toast.LENGTH_SHORT).show()
            return
        }

        val bookTitle = mBookTitle
        val subfolder = ImageNames.bookSubfolderName(bookTitle, mBookId)
        val fileName = if (bookTitle != null) {
            val sanitizedTitle = ImageNames.sanitizeFileName(bookTitle)
            "${sanitizedTitle}_image_${System.currentTimeMillis()}.png"
        } else {
            String.format("embedded_image_%d.png", System.currentTimeMillis())
        }

        Toast.makeText(context, textOf(Res.string.saving_images), Toast.LENGTH_SHORT).show()

        BackgroundThread.postBackground {
            try {
                val stream = java.io.ByteArrayOutputStream()
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
                val pngData = stream.toByteArray()
                val exporter = ImageExporter(context)
                val syncDirUri = Uri.parse(syncDirUriString)
                val result = exporter.exportImageToSyncDir(syncDirUri, pngData, fileName, subfolder)

                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (result != null) {
                        Toast.makeText(context, textOf(Res.string.image_saved), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, textOf(Res.string.image_save_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                log.error("Failed to save image: ${e.message}")
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(context, textOf(Res.string.image_save_failed), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun close() {
        hideButtonBar()
        mImage.recycle()
        unlockOrientation()
        onCloseListener?.onClose()
    }

    fun draw(canvas: Canvas) {
        // TODO: draw background
        val dst = Rect(mX, mY, mX + mScaledWidth, mY + mScaledHeight)
        val src = Rect(0, 0, mImage.bitmap!!.width, mImage.bitmap!!.height)
        if (dst.width() != canvas.width || dst.height() != canvas.height)
            canvas.drawColor(Color.rgb(32, 32, 32))
        canvas.drawBitmap(
            mImage.bitmap!!,
            src,
            dst,
            if (mGestScaleActive) mQuickPaint else mFilterBitmapPaint
        )
    }

    init {
        lockOrientation()
        zoomToFit()
        mFilterBitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        mQuickPaint = Paint(0)
        showButtonBar()
        updatePosition()
    }

    companion object {
        private val log = SRLog.create("imgview")
    }
}