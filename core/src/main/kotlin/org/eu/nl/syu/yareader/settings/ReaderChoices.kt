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

package org.eu.nl.syu.yareader.settings

// Settings hold the number of the entry: new ones go to the end

enum class PageAnimationType {
    None, Paper, Slide, VertSlide;

    companion object {
        fun byOrdinal(ord: Int): PageAnimationType {
            if (ord >= 0 && ord < entries.size)
                return entries[ord]
            return None
        }
    }
}

enum class BrightnessControlType {
    None,
    LeftEdge,
    RightEdge;

    companion object {
        fun byOrdinal(ord: Int): BrightnessControlType {
            if (ord >= 0 && ord < entries.size)
                return entries[ord]
            return None
        }
    }
}
