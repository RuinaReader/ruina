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

import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties

/** The engine only shows two pages if a line then still has room for so many letters. */
private const val LETTERS_FOR_TWO = 20

/** Before a book is open: whether it will have two pages next to each other. The engine decides it in the same way. */
fun areTwoPagesShown(settings: SRProperties, width: Int, height: Int): Boolean =
    settings.getInt(PropNames.Engine.PROP_LANDSCAPE_PAGES, 2) == 2 &&
        settings.getInt(PropNames.Engine.PROP_PAGE_VIEW_MODE, 1) != 0 &&
        width >= settings.getInt(PropNames.Engine.PROP_FONT_SIZE, 0) * LETTERS_FOR_TWO &&
        width * 5 >= height * 6
