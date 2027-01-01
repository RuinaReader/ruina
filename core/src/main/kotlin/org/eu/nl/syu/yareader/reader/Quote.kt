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

/**
 * Selected text with what it says about itself, to be shown to others.
 *
 * @property page from 1 on, null if it isn't known
 */
data class Quote(
    val paragraphs: List<Paragraph>,
    val title: String?,
    val authors: String?,
    val chapter: String?,
    val page: Int?
) {
    /**
     * @property isCentered in the middle of the page, such as a headline or a break between scenes
     * @property isIndented its first line is here, and begins a little to the right in the book
     */
    data class Paragraph(val parts: List<Part>, val isCentered: Boolean, val isIndented: Boolean = false) {
        val text: String get() = parts.joinToString("") { it.text }
    }

    data class Part(val text: String, val isItalic: Boolean = false, val isBold: Boolean = false, val isRaised: Boolean = false)

    val text: String get() = paragraphs.joinToString("\n") { it.text }

    /**
     * Whether the first line of a paragraph begins a little to the right: as in the book, or if the book separates
     * paragraphs in another way, after each other one. A single paragraph never does.
     */
    fun isIndented(index: Int): Boolean = when {
        paragraphs.size < 2 || paragraphs[index].isCentered -> false
        paragraphs.any { it.isIndented } -> paragraphs[index].isIndented
        else -> index > 0 && !paragraphs[index - 1].isCentered
    }

    /** Without the numbers of footnotes, which mean nothing outside of the book. */
    fun withoutNotes(): Quote = copy(paragraphs = paragraphs.map { it.copy(parts = it.parts.filterNot { part -> part.isRaised && NOTE.matches(part.text) }) })

    companion object {
        private val NOTE = Regex("""\s*[\[(]?[\d*†‡]+[])]?\s*""")
        private const val NEW_LINE = '\u0001'
        private const val CENTERED = '\u0002'
        private const val STYLE = '\u0003'
        private const val INDENTED = '\u0004'
        private const val SOFT_HYPHEN = "\u00AD"
        private const val ITALIC = 1
        private const val BOLD = 2
        private const val RAISED = 4

        /**
         * Reads what an engine gives back as selected text. A paragraph begins with `\n`, and then `\u0002` if it is
         * centred, or `\u0004` if its first line is indented. `\u0001` is a new line in it. `\u0003` and a digit are before text in another style: the sum of 1 for
         * italic, 2 for bold, and 4 for raised.
         */
        fun parse(text: String): List<Paragraph> = text.split('\n').mapNotNull { line ->
            val isCentered = line.startsWith(CENTERED)
            val isIndented = line.startsWith(INDENTED)
            val parts = line.trimStart(CENTERED, INDENTED).split(STYLE).flatMapIndexed { index, part ->
                val style = if (index == 0) 0 else part.firstOrNull()?.digitToIntOrNull() ?: 0
                val words = (if (index == 0) part else part.drop(1)).replace(NEW_LINE, '\n').replace(SOFT_HYPHEN, "")
                if (words.isEmpty()) emptyList()
                else listOf(Part(words, style and ITALIC != 0, style and BOLD != 0, style and RAISED != 0))
            }
            Paragraph(trim(parts), isCentered, isIndented).takeIf { it.text.isNotBlank() }
        }

        private fun trim(parts: List<Part>): List<Part> = parts.dropWhile { it.text.isBlank() }.dropLastWhile { it.text.isBlank() }.let { left ->
            left.mapIndexed { index, part ->
                var words = part.text
                if (index == 0) words = words.trimStart()
                if (index == left.lastIndex) words = words.trimEnd()
                part.copy(text = words)
            }
        }
    }
}
