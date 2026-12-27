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

package org.eu.nl.syu.yareader.reader

object ReaderStyleLimits {
    const val MIN_FONT_SIZE_PT = 3f
    const val MAX_FONT_SIZE_PT = 30f
    // Smaller can't be read, and larger is a title and not a status bar
    const val MIN_STATUS_FONT_SIZE_PT = 4f
    const val MAX_STATUS_FONT_SIZE_PT = 12f
    val STATUS_HEIGHT_PERCENT = 0..400
    val STATUS_LINE_THICKNESS_PERCENT = 25..500
    val STATUS_TEXT_WIDTH_PERCENT = 30..100
    val STATUS_LINE_WIDTH_PERCENT = 10..100
}