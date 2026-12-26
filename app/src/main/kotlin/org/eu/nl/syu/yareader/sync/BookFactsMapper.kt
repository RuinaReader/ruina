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
package org.eu.nl.syu.yareader.sync

import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark

/** Between the records of the database and what is shared of them. */
internal object BookFactsMapper {

    /** @param sessions start and duration. */
    fun read(book: BookInfo, sessions: Map<Long, Long>): BookFacts {
        val last = book.lastPosition
        return BookFacts(
            fileName = book.fileInfo.fileName.clean(),
            about = About(
                title = book.title.clean(),
                authors = book.authors.orEmpty().filter { it.isNotBlank() }.sorted(),
                series = book.series.clean(),
                seriesNumber = book.seriesNumber?.takeIf { !book.series.isNullOrBlank() }
            ),
            place = last?.startPos.clean()?.let { start ->
                Place(start, last!!.percent, last.endPos.clean(), last.titleText.clean(), last.posText.clean())
            },
            placeAt = last?.timeStamp ?: 0L,
            status = book.readingStatus.ordinal,
            rating = book.rating,
            marks = (0 until book.bookmarkCount).map(book::getBookmark)
                .filter { it.type != Bookmark.TYPE_LAST_POSITION && !it.startPos.isNullOrEmpty() }
                .associate { it.uniqueKey to mark(it) },
            readingTime = last?.readingTime ?: 0L,
            sessions = sessions,
            lastRead = book.fileInfo.lastAccessTime
        )
    }

    private fun mark(bookmark: Bookmark) = Mark(
        type = bookmark.type,
        startPos = bookmark.startPos!!,
        endPos = bookmark.endPos.clean(),
        percent = bookmark.percent,
        timeStamp = bookmark.timeStamp,
        chapter = bookmark.titleText.clean(),
        posText = bookmark.posText.clean(),
        snippet = bookmark.snippetText.clean(),
        comment = bookmark.commentText.clean()
    )

    /**
     * Puts into [book] what is different in [after].
     * @return whether anything was.
     */
    fun write(book: BookInfo, before: BookState, after: BookState): Boolean {
        val hasNewPlace = after.position.value != before.position.value
        val hasNewMarks = after.marks.any { (key, mark) -> mark.value != before.marks[key]?.value }
        val hasNewTime = after.totalReadingTime != before.totalReadingTime
        val isChanged = hasNewPlace || hasNewMarks || hasNewTime || after.status.value != before.status.value ||
            after.rating.value != before.rating.value || after.about.value != before.about.value
        if (!isChanged) return false
        if (after.about.value != before.about.value) {
            val about = after.about.value
            book.title = about.title
            book.authors = about.authors.toSet()
            book.series = about.series
            book.seriesNumber = about.seriesNumber
        }
        book.readingStatus = BookInfo.ReadingStatus.byOrdinal(after.status.value)
        book.rating = after.rating.value
        val place = after.position.value
        val last = when {
            place == null -> null
            hasNewPlace || book.lastPosition == null -> Bookmark().apply {
                type = Bookmark.TYPE_LAST_POSITION
                startPos = place.startPos
                endPos = place.endPos
                percent = place.percent
                titleText = place.chapter
                posText = place.pageCounter
                timeStamp = after.position.at
            }
            else -> Bookmark(book.lastPosition!!)
        }
        last?.readingTime = after.totalReadingTime
        val marks = if (hasNewMarks) after.marks.values.mapNotNull { it.value?.let(::bookmark) } else (0 until book.bookmarkCount).map(book::getBookmark)
        book.setBookmarks(listOfNotNull(last) + marks)
        // So that it stands among the books that were read last
        if (hasNewPlace && book.fileInfo.lastAccessTime < after.position.at) book.fileInfo.lastAccessTime = after.position.at
        return true
    }

    private fun bookmark(mark: Mark) = Bookmark().apply {
        type = mark.type
        startPos = mark.startPos
        endPos = mark.endPos
        percent = mark.percent
        timeStamp = mark.timeStamp
        titleText = mark.chapter
        posText = mark.posText
        snippetText = mark.snippet
        setCommentText(mark.comment)
    }

    private fun String?.clean() = this?.ifBlank { null }
}
