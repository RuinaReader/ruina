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

package org.eu.nl.syu.yareader.core

private val HTML = Regex("(<[^>]+>|&(?:#\\d+|#x[0-9a-fA-F]+|[A-Za-z]+);)")
private val MANY_EMPTY_LINES = Regex("\\n{3,}")

/**
 * A description of a book as text. In some books it is HTML, in others it isn't.
 *
 * @param decode makes text of what is HTML
 * @return null if nothing is left
 */
fun htmlToPlainText(value: String?, decode: (String) -> String): String? {
    val text = value?.trim().orEmpty().replace('\u2028', '\n').replace('\u2029', '\n')
    return (if (HTML.containsMatchIn(text)) decode(text) else text)
        .replace('\u00A0', ' ')
        .replace('\r', '\n')
        .replace(MANY_EMPTY_LINES, "\n\n")
        .trim()
        .ifBlank { null }
}
