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

package org.eu.nl.syu.yareader.audio

import kotlin.math.max

/** Numbers in names are compared as numbers: chapter 9 comes before chapter 10. */
fun naturalCompare(left: String, right: String): Int {
    val leftParts = splitNatural(left)
    val rightParts = splitNatural(right)
    val count = max(leftParts.size, rightParts.size)
    for (index in 0 until count) {
        val l = leftParts.getOrNull(index) ?: return -1
        val r = rightParts.getOrNull(index) ?: return 1
        val result = when {
            l.isDigits && r.isDigits -> compareNumbers(l.text, r.text)
            l.isDigits -> -1
            r.isDigits -> 1
            else -> l.text.compareTo(r.text, ignoreCase = true)
        }
        if (result != 0) return result
    }
    return left.compareTo(right, ignoreCase = true)
}

/** Of any length: a name can consist of more digits than a number can have. */
private fun compareNumbers(left: String, right: String): Int {
    val l = left.trimStart('0')
    val r = right.trimStart('0')
    return if (l.length != r.length) l.length.compareTo(r.length) else l.compareTo(r)
}

private data class NaturalPart(val text: String, val isDigits: Boolean)

private fun splitNatural(value: String): List<NaturalPart> {
    if (value.isBlank()) return listOf(NaturalPart("", false))
    val parts = mutableListOf<NaturalPart>()
    var start = 0
    var digits = value[0].isDigit()
    for (index in 1..value.length) {
        val isBoundary = index == value.length || value[index].isDigit() != digits
        if (isBoundary) {
            parts += NaturalPart(value.substring(start, index), digits)
            start = index
            if (index < value.length) digits = value[index].isDigit()
        }
    }
    return parts
}
