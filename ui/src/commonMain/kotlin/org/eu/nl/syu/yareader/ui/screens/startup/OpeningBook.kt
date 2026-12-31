/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import org.eu.nl.syu.yareader.reader.areTwoPagesShown
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.MarbledPaper

/** The book that [LastBookScene] opens. */
interface OpeningBook {
    val paperColor: Int

    val inkColor: Int

    val deskColor: Int

    val glowColor: Int

    val clothColor: Int

    val ribbonColor: Int

    /** Where its cover is on the screen; null if it isn't there: it appears in the middle. */
    val origin: Rect?

    /** The closed book of the launch window is on screen already, and this one takes its place. */
    val isLaunch: Boolean
        get() = false

    /** How much of it has been read, 0..1: so many of its pages lie on the left. */
    val read: Float
        get() = 0f

    /** What to call it while it loads; empty if that isn't known. */
    val title: String
        get() = ""

    /** Said below the title when loading takes long. */
    val note: String
        get() = ""

    /** Whether the reader will show two pages next to each other on such a screen. */
    fun showsTwoPages(screenWidth: Int, screenHeight: Int): Boolean = false

    fun loadCover(): ImageBitmap?

    fun loadEndpaper(): ImageBitmap?

    /** A picture of the page it opens at, if there is one, and its place on the screen. */
    fun loadPage(screenWidth: Int, screenHeight: Int): Pair<ImageBitmap, Rect>?
}

/** A book that was chosen in the app. */
class TappedBook(
    private val look: BookLook,
    override val origin: Rect?,
    override val paperColor: Int,
    override val inkColor: Int,
    override val title: String,
    override val note: String,
    override val read: Float,
    private val settings: SRProperties
) : OpeningBook {
    private val colors = look.colors
    override val deskColor = colors.ground(.5f, .085f)
    override val glowColor = colors.ground(.55f, .3f)
    override val clothColor = colors.ground(.55f, .2f)
    override val ribbonColor = colors.accent

    override fun showsTwoPages(screenWidth: Int, screenHeight: Int) = areTwoPagesShown(settings, screenWidth, screenHeight)
    override fun loadCover(): ImageBitmap = look.cover
    override fun loadEndpaper(): ImageBitmap = MarbledPaper.paint(colors.marble, colors.seed, 480, 684)
    override fun loadPage(screenWidth: Int, screenHeight: Int): Pair<ImageBitmap, Rect>? = null
}

/** In plain cloth, because it has not been looked into yet. */
class UnknownBook(override val paperColor: Int, override val inkColor: Int, override val title: String) : OpeningBook {
    override val deskColor = 0xFF0A1127.toInt()
    override val glowColor = 0xFF2A4384.toInt()
    override val clothColor = 0xFF14234A.toInt()
    override val ribbonColor = 0xFFF0C26B.toInt()
    override val origin: Rect? = null
    override val isLaunch = true

    override fun loadCover(): ImageBitmap? = null
    override fun loadEndpaper(): ImageBitmap = MarbledPaper.paint(BookColors.HOUSE.marble, BookColors.HOUSE.seed, 480, 684)
    override fun loadPage(screenWidth: Int, screenHeight: Int): Pair<ImageBitmap, Rect>? = null
}
