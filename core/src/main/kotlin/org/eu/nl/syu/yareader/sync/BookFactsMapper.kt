/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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
object BookFactsMapper {

    /**
     * @param sessions start and duration.
     * @param pace by the start of the session.
     */
    fun read(book: BookInfo, sessions: Map<Long, Long>, pace: Map<Long, Pace> = emptyMap()): BookFacts {
        val last = book.lastPosition
        val rawAuthors = book.authors
        val authors = when {
            rawAuthors.isNullOrEmpty() -> emptyList()
            rawAuthors.size == 1 -> rawAuthors.first().let { if (it.isBlank()) emptyList() else listOf(it) }
            else -> rawAuthors.filter { it.isNotBlank() }.sorted()
        }
        val marks = if (book.bookmarkCount == 0) emptyMap() else {
            val map = HashMap<String, Mark>(book.bookmarkCount)
            for (i in 0 until book.bookmarkCount) {
                val bm = book.getBookmark(i)
                if (bm.type != Bookmark.TYPE_LAST_POSITION && !bm.startPos.isNullOrEmpty()) map[bm.uniqueKey] = mark(bm)
            }
            map
        }
        return BookFacts(
            fileName = book.fileInfo.fileName.clean(),
            about = About(
                title = book.title.clean(),
                authors = authors,
                series = book.series.clean(),
                seriesNumber = book.seriesNumber?.takeIf { !book.series.isNullOrBlank() }
            ),
            place = last?.startPos.clean()?.let { start ->
                Place(start, last!!.percent, last.endPos.clean(), last.titleText.clean(), last.posText.clean())
            },
            placeAt = last?.timeStamp ?: 0L,
            status = book.readingStatus.ordinal,
            rating = book.rating,
            marks = marks,
            readingTime = last?.readingTime ?: 0L,
            sessions = sessions,
            pace = pace,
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

    /** Whether [after] would write anything different into the database than [before]. */
    fun hasChanges(before: BookState, after: BookState): Boolean {
        if (before === after) return false
        return after.position.value != before.position.value ||
            after.totalReadingTime != before.totalReadingTime ||
            after.status.value != before.status.value ||
            after.rating.value != before.rating.value ||
            after.about.value != before.about.value ||
            marksChanged(before.marks, after.marks)
    }

    private fun marksChanged(before: Map<String, Stamped<Mark?>>, after: Map<String, Stamped<Mark?>>): Boolean {
        if (before === after) return false
        for ((key, mark) in after) if (mark.value != before[key]?.value) return true
        return false
    }

    /**
     * Puts into [book] what is different in [after].
     * @return whether anything was.
     */
    fun write(book: BookInfo, before: BookState, after: BookState): Boolean {
        if (before === after) return false
        val hasNewPlace = after.position.value != before.position.value
        val hasNewMarks = marksChanged(before.marks, after.marks)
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
