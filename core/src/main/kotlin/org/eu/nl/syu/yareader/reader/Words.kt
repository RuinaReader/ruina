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

import java.lang.Character.UnicodeBlock

object Words {
    /**
     * How many words a text has. Chinese and Japanese are written without spaces between them; there, two characters count
     * as a word.
     */
    fun count(text: String): Int {
        var words = 0
        var characters = 0
        var isInWord = false
        var i = 0
        while (i < text.length) {
            val code = text.codePointAt(i)
            i += Character.charCount(code)
            when {
                isWithoutSpaces(code) -> {
                    characters++
                    isInWord = false
                }
                Character.isLetterOrDigit(code) -> {
                    if (!isInWord) words++
                    isInWord = true
                }
                // Inside of a word: don't, well-known, accents of their own, hyphens that nobody sees
                code == '\''.code || code == '’'.code || code == '-'.code || code == 0xAD -> Unit
                Character.getType(code) == Character.NON_SPACING_MARK.toInt() || Character.getType(code) == Character.COMBINING_SPACING_MARK.toInt() -> Unit
                else -> isInWord = false
            }
        }
        return words + (characters + 1) / 2
    }

    private fun isWithoutSpaces(code: Int): Boolean =
        code >= 0x3040 && (Character.isIdeographic(code) || UnicodeBlock.of(code).let { it == UnicodeBlock.HIRAGANA || it == UnicodeBlock.KATAKANA })
}
