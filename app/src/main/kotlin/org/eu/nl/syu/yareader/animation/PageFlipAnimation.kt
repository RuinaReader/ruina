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

package org.eu.nl.syu.yareader.animation

import android.graphics.Canvas
import android.graphics.Rect
import org.eu.nl.syu.yareader.image.bitmap
import org.eu.nl.syu.yareader.reader.PageImage

internal class PageFlipAnimation constructor(
    dir: Int,
    page1: PageImage,
    page2: PageImage
) : AbstractAnimation(dir, page1.position.pageWidth - 1, isVertical = false) {

    private val mPage1: PageImage = page1
    private val mPage2: PageImage = page2
    private val mSrcRect1 = Rect()
    private val mDstRect1 = Rect()
    private val mSrcRect2 = Rect()
    private val mDstRect2 = Rect()

    override fun renderFrame(canvas: Canvas): Boolean {
        if (mPage1.isReleased || mPage2.isReleased) return false
        if (direction > 0) {
            // from right to left
            mSrcRect1.set(motion.position, 0, mPage1.position.pageWidth, mPage1.position.pageHeight)
            mDstRect1.set(0, 0, mPage1.position.pageWidth - motion.position, mPage1.position.pageHeight)
            mSrcRect2.set(0, 0, motion.position, mPage2.position.pageHeight)
            mDstRect2.set(
                mPage2.position.pageWidth - motion.position,
                0,
                mPage2.position.pageWidth,
                mPage2.position.pageHeight
            )
        } else {
            // from left to right
            mSrcRect1.set(0, 0, mPage1.position.pageWidth - motion.position, mPage1.position.pageHeight)
            mDstRect1.set(motion.position, 0, mPage1.position.pageWidth, mPage1.position.pageHeight)
            mSrcRect2.set(
                mPage2.position.pageWidth - motion.position,
                0,
                mPage2.position.pageWidth,
                mPage2.position.pageHeight
            )
            mDstRect2.set(0, 0, motion.position, mPage2.position.pageHeight)
        }
        if (mSrcRect1.width() > 0)
            canvas.drawBitmap(mPage1.pixels.bitmap, mSrcRect1, mDstRect1, null)
        if (mSrcRect2.width() > 0)
            canvas.drawBitmap(mPage2.pixels.bitmap, mSrcRect2, mDstRect2, null)
        return true
    }
}
