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

package org.eu.nl.syu.yareader.desktop.db

/**
 * Patterns for SQLite's GLOB that ignore case in every alphabet: `мир` becomes `*[мМ][иИ][рР]*`.
 *
 * LIKE does that on Android, but SQLite by itself knows only the letters A to Z there.
 */
internal object GlobSearch {

    /** Matches a text that contains [words] in this order. */
    fun pattern(words: List<String>): String = buildString {
        append('*')
        for (word in words) {
            // SQLite ends a pattern at U+0000, and texts in the database have none
            word.codePoints().filter { it != 0 }.forEach { appendLetter(it) }
            append('*')
        }
    }

    private fun StringBuilder.appendLetter(letter: Int) {
        val variants = variants[letter]
        when {
            variants != null -> {
                append('[')
                variants.forEach(::appendCodePoint)
                append(']')
            }
            letter == '*'.code || letter == '?'.code || letter == '['.code -> append('[').appendCodePoint(letter).append(']')
            else -> appendCodePoint(letter)
        }
    }

    /** All letters that differ only by case, for each of them. Some have more than two forms: σ, ς, Σ. */
    private val variants: Map<Int, IntArray> by lazy {
        (0..Character.MAX_CODE_POINT)
            .filter { fold(it) != it }
            .groupBy(::fold)
            .flatMap { (folded, others) ->
                val all = (others + folded).toIntArray()
                all.map { it to all }
            }
            .toMap()
    }

    /** İ and ı of Turkish stand only for themselves, as on Android. */
    private fun fold(letter: Int): Int =
        if (letter == 0x130 || letter == 0x131) letter else Character.toLowerCase(Character.toUpperCase(letter))
}
