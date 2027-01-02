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

package org.eu.nl.syu.yareader.ui

import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.components.book.Endpapers
import org.eu.nl.syu.yareader.ui.components.tape.TapeLooks

/** The pictures of books and cassettes that are kept because they may be shown again. Up to 72 MB. */
object PictureMemory {
    /** When nobody sees the app. What is on a screen stays, the rest is read again when it is needed. */
    fun clear() {
        BookCovers.clearMemory()
        BookLooks.clearPictures()
        TapeLooks.clear()
        Endpapers.clear()
    }
}
