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

import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.PositionProperties

/** What is remembered of a place in a book, in words that the user knows. */
object ReadingPlace {
    private const val SNIPPET_LENGTH = 240
    private val PAGE_COUNTER = Regex("""^\d+/\d+$""")
    private val SPACES = Regex("""\s+""")
    private val NO_TITLES = setOf("", "table of contents", "contents")

    /** @param page from 1 on, null if it isn't known */
    fun chapterAt(page: Int?, contents: DocumentTOCItem?, book: BookInfo?): String? =
        page?.let { contents?.getChapterAtPage(it - 1)?.name?.trim() }?.ifEmpty { null } ?: book?.title

    /** @param candidate what the engine calls the chapter; for some books only "Contents" */
    fun chapterOf(candidate: String?, page: Int?, contents: DocumentTOCItem?, book: BookInfo?): String? =
        candidate?.trim()?.takeIf { it.lowercase() !in NO_TITLES } ?: chapterAt(page, contents, book)

    fun snippet(text: String): String = text.replace(SPACES, " ").trim().take(SNIPPET_LENGTH)

    /**
     * Completes the [place] that the engine has given for its current page.
     *
     * @param position not from the picture of a page: that may show the page before a rotation
     */
    fun describe(place: Bookmark, position: PositionProperties?, contents: DocumentTOCItem?, book: BookInfo?, readingTime: Long, now: Long) {
        val text = place.posText
        val page = position?.pageNo?.plus(1)?.takeIf { it > 0 }
        val count = position?.pageCount?.takeIf { it > 0 }
        place.timeStamp = now
        place.type = Bookmark.TYPE_LAST_POSITION
        place.readingTime = readingTime
        place.titleText = chapterOf(chapterAt(page, contents, book) ?: place.titleText, page, contents, book)
        // Of some formats the engine gives a piece of the text instead
        if (page != null && count != null) {
            place.posText = "$page/$count"
            if (page >= count) place.percent = 10000
        }
        if (!text.isNullOrBlank() && !text.matches(PAGE_COUNTER)) place.snippetText = snippet(text)
    }
}
