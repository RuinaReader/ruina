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

/** Where the pages of a [ReaderSession] are shown: the view of a phone, or a part of a window. */
interface PageSurface {
    /** In pixels; 0 as long as it isn't known. */
    val width: Int
    val height: Int

    /** Somebody can see the page. Asked on the main thread. */
    val isInFront: Boolean

    /** False while the page is to stay as it is, such as behind a dialog. It has to be drawn again after that. */
    val isSteady: Boolean

    /** Pages are being turned: their pictures are in use, so nothing else is drawn until that is over. */
    val isTurning: Boolean

    /**
     * Runs [work] so that no page turn can begin in the meantime. On the thread of the engine.
     *
     * @return false if there is one already. Then nothing was done.
     */
    fun unlessTurning(work: () -> Unit): Boolean

    /** The page that is turned to is not the right one any more. On the thread of the engine. */
    fun stopTurning()

    /** If something covers the whole page, such as a picture of the book, draws that. On the thread of the engine. */
    fun drawInstead(): Boolean = false

    /** Shows the current page of [images], which was just drawn. On the thread of the engine. */
    fun show(images: PageImages)
}
