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

/** What the engine is doing while the user waits. @property percent of all work until the page can be shown */
data class ReaderProgress(val step: Step, val percent: Int) {
    enum class Step { LOADING, FORMATTING }
}

/**
 * What the screen around a page has to know.
 *
 * @property page from 1 on, 0 as long as it isn't known
 * @property chapter or the title of the book, if it has no chapters
 * @property canGoBack the user has followed a link or a bookmark
 */
data class ReaderState(
    val isOpen: Boolean = false,
    val progress: ReaderProgress? = null,
    val page: Int = 0,
    val pageCount: Int = 0,
    val percent: Int = 0,
    val chapter: String? = null,
    val canGoBack: Boolean = false,
)
