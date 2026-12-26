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

package org.eu.nl.syu.yareader.models

@org.eu.nl.syu.yareader.engine.UsedInJNI
class PositionProperties() : Cloneable {

    // this position x-coordinate
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var x: Int = 0
        internal set

    // this position y-coordinate
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var y: Int = 0
        internal set

    // full document height
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var fullHeight: Int = 0
        internal set

    // page width
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var pageWidth: Int = 0
        internal set

    // page height
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var pageHeight: Int = 0
        internal set

    // Current page number (starting from 0)
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var pageNo: Int = 0
        internal set

    // Total page count
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var pageCount: Int = 0
        internal set

    // 1, 2 for page mode, 0 for scroll mode
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var pageMode: Int = 0
        internal set

    // number of non-whitespace characters per page
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var charCount: Int = 0
        internal set

    // number of images per page
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var imageCount: Int = 0
        internal set

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    constructor(v: PositionProperties) : this() {
        x = v.x
        y = v.y
        fullHeight = v.fullHeight
        pageHeight = v.pageHeight
        pageWidth = v.pageWidth
        pageNo = v.pageNo
        pageCount = v.pageCount
        pageMode = v.pageMode
        charCount = v.charCount
        imageCount = v.imageCount
    }

    val percent: Int
        get() {
            if (fullHeight - pageHeight <= 0)
                return 0
            var p = (10000L * y / (fullHeight - pageHeight)).toInt()
            if (p < 0)
                p = 0
            if (p > 10000)
                p = 10000
            return p
        }

    val canMoveToNextPage: Boolean
        get() {
            if (0 == pageMode)  // scroll mode
                return fullHeight > pageHeight && y < fullHeight - pageHeight
            // page mode
            return pageNo < pageCount - pageMode
        }

    @Throws(CloneNotSupportedException::class)
    public override fun clone(): Any {
        return super.clone()
    }

    override fun toString(): String {
        return ("PositionProperties(pageMode=" + pageMode + ", pageNo="
                + pageNo + ", pageCount=" + pageCount + ", x=" + x + ", y="
                + y + ", pageHeight=" + pageHeight + ", pageWidth=" + pageWidth
                + ", fullHeight=" + fullHeight + ")")
    }

    override fun hashCode(): Int {
        val prime = 31
        var result = 1
        result = prime * result + fullHeight
        result = prime * result + pageCount
        result = prime * result + pageHeight
        result = prime * result + pageMode
        result = prime * result + pageNo
        result = prime * result + pageWidth
        result = prime * result + x
        result = prime * result + y
        return result
    }

    override fun equals(other: Any?): Boolean {
        if (this === other)
            return true
        if (other == null)
            return false
        if (javaClass != other.javaClass)
            return false
        val obj = other as PositionProperties
        return fullHeight == obj.fullHeight &&
                pageCount == obj.pageCount &&
                pageWidth == obj.pageWidth &&
                pageHeight == obj.pageHeight &&
                pageNo == obj.pageNo &&
                pageMode == obj.pageMode &&
                x == obj.x &&
                y == obj.y
    }

    fun isCompatible(other: PositionProperties?): Boolean {
        if (this === other)
            return true
        if (null == other)
            return false
        return fullHeight == other.fullHeight &&
                pageCount == other.pageCount &&
                pageWidth == other.pageWidth &&
                pageHeight == other.pageHeight &&
                pageMode == other.pageMode
    }
}
