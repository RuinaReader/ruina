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

package org.eu.nl.syu.yareader.ui.screens.startup

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.annotation.ColorInt
import androidx.annotation.WorkerThread
import androidx.compose.ui.graphics.asAndroidBitmap
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.MarbledPaper

/** The book that [LastBookScene] opens. */
internal interface OpeningBook {
    @get:ColorInt
    val paperColor: Int

    @get:ColorInt
    val inkColor: Int

    @get:ColorInt
    val deskColor: Int

    @get:ColorInt
    val glowColor: Int

    @get:ColorInt
    val clothColor: Int

    @get:ColorInt
    val ribbonColor: Int

    /** Where its cover is on the screen; null for the middle, as in the launch window. */
    val origin: RectF?

    @WorkerThread
    fun loadCover(): Bitmap?

    @WorkerThread
    fun loadEndpaper(): Bitmap?

    /** A picture of the page it opens at, if there is one, and the [place] of it on the screen. */
    @WorkerThread
    fun loadPage(screenWidth: Int, screenHeight: Int, place: RectF): Bitmap?
}

/** A book on a shelf of the app that was just tapped. */
internal class TappedBook(
    private val look: BookLook,
    override val origin: RectF,
    override val paperColor: Int,
    override val inkColor: Int
) : OpeningBook {
    private val colors = look.colors
    override val deskColor = colors.ground(.5f, .085f)
    override val glowColor = colors.ground(.55f, .3f)
    override val clothColor = colors.ground(.55f, .2f)
    override val ribbonColor = colors.accent

    override fun loadCover(): Bitmap = look.cover.asAndroidBitmap()
    override fun loadEndpaper(): Bitmap = MarbledPaper.paint(colors.marble, colors.seed, 160, 228)
    override fun loadPage(screenWidth: Int, screenHeight: Int, place: RectF): Bitmap? = null
}

/** In plain cloth, because it has not been looked into yet. */
internal class UnknownBook(override val paperColor: Int, override val inkColor: Int) : OpeningBook {
    override val deskColor = 0xFF0A1127.toInt()
    override val glowColor = 0xFF2A4384.toInt()
    override val clothColor = 0xFF14234A.toInt()
    override val ribbonColor = 0xFFF0C26B.toInt()
    override val origin: RectF? = null

    override fun loadCover(): Bitmap? = null
    override fun loadEndpaper(): Bitmap = MarbledPaper.paint(BookColors.HOUSE.marble, BookColors.HOUSE.seed, 160, 228)
    override fun loadPage(screenWidth: Int, screenHeight: Int, place: RectF): Bitmap? = null
}
