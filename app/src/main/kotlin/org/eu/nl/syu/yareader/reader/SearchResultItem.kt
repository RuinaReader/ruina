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

@org.eu.nl.syu.yareader.engine.UsedInJNI
class SearchResultItem() {
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var title = ""

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var textFragment = ""

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var startPtr = ""

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var endPtr = ""

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var offset = -1

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var length = -1

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var percent = -1

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    constructor(
        title: String,
        textFragment: String,
        startPtr: String,
        endPtr: String,
        offset: Int,
        length: Int,
        percent: Int
    ) : this() {
        this.title = title
        this.textFragment = textFragment
        this.startPtr = startPtr
        this.endPtr = endPtr
        this.offset = offset
        this.length = length
        this.percent = percent
    }
}
