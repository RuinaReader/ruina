/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.ui.screens.startup

private const val QUOTE_LENGTH = 190
private const val SHORTEST_CUT = 50
private const val ENOUGH_TEXT = 40

private val SENTENCE_END = Regex("[.!?…]+[”’\"»)]*\\s+(?=[“‘\"«(\\p{Lu}])")
private val SPACES = Regex("\\s+")

/**
 * One or two sentences to remember a page by.
 *
 * @param pageText the text of the page, one paragraph per line. It starts and ends anywhere.
 */
internal fun quoteFrom(pageText: String): String {
    val paragraphs = pageText.lines().map { it.replace(SPACES, " ").trim() }.filter { it.isNotEmpty() }
    // Headings stand at the top and don't end like a sentence
    val text = paragraphs.dropWhile { it.length < ENOUGH_TEXT && it.last() !in ".!?…”’\"»" }.ifEmpty { paragraphs }
    var quote = text.joinToString(" ")
    if (quote.firstOrNull()?.isLowerCase() == true) {
        // In the middle of a sentence: begin with the next one if there is enough left
        val next = SENTENCE_END.find(quote)?.range?.last?.plus(1)
        if (next != null && quote.length - next >= ENOUGH_TEXT) quote = quote.substring(next)
    }
    if (quote.length <= QUOTE_LENGTH) return quote
    val end = SENTENCE_END.findAll(quote).map { it.range.last + 1 }.lastOrNull { it in SHORTEST_CUT..QUOTE_LENGTH }
    if (end != null) return quote.substring(0, end).trim()
    return quote.substring(0, QUOTE_LENGTH).substringBeforeLast(' ').trimEnd(',', ';', ':', '—', '-', ' ') + "…"
}
