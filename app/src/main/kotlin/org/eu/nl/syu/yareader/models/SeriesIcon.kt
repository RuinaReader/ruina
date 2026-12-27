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

package org.eu.nl.syu.yareader.models

/**
 * What stands for a series in the library instead of its first book.
 *
 * @property bookId the book whose cover was chosen.
 * @property isPicture whether it is a picture of its own. If it is neither, the user has gone back to the first book.
 * @property changed when it was chosen. Another picture has another time, so this tells them apart in caches.
 */
data class SeriesIcon(val bookId: Long?, val isPicture: Boolean, val changed: Long) {
    val isDefault: Boolean
        get() = bookId == null && !isPicture
}
