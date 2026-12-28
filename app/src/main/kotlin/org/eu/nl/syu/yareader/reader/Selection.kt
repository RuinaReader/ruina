/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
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

import org.eu.nl.syu.yareader.engine.PagePoint


@org.eu.nl.syu.yareader.engine.UsedInJNI
class Selection {
    // Coordinates of the left selection lever relative to the window
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var startHandleWndPos = PagePoint()

    // Coordinates of the right selection lever relative to the window
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var endHandleWndPos = PagePoint()

    // Coordinates of the left selection lever relative to the document
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var startHandleDocPos = PagePoint()

    // Coordinates of the right selection lever relative to the document
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var endHandleDocPos = PagePoint()

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var startXPtr: String? = null

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var endXPtr: String? = null

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var text: String? = null

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var chapter: String? = null

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var percent: Int = 0

    val isEmpty: Boolean
        get() = null == startXPtr || null == endXPtr
    val isNotEmpty: Boolean
        get() = null != startXPtr && null != endXPtr

    override fun toString(): String {
        return "Selection[startHandleWndPos=${startHandleWndPos}; endHandleWndPos=${endHandleWndPos}; startHandleDocPos=${startHandleDocPos}; endHandleDocPos=${endHandleDocPos}; startXPtr=${startXPtr}; endXPtr=${endXPtr}; text=${text}; chapter=${chapter}; percent=${percent}]"
    }
}
