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

package org.eu.nl.syu.yareader.ui.screens.library

import kotlinx.serialization.Serializable

/**
 * Navigation route arguments for the BookInfo destination.
 * Each book gets its own entry in the navigation back stack.
 */
@Serializable
data class BookInfoRoute(
    /** Absolute path to the book file (or content URI as string) */
    val filePath: String,

    /** Whether this BookInfo was opened from the Reader screen */
    val fromReader: Boolean = false,

    /** Optional database id for an exact book lookup */
    val bookId: Long? = null
)
