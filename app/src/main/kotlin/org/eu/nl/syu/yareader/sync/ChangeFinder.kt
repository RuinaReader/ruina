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

import kotlin.math.abs

/** What the database of this device says about a book now, without any history. */
data class BookFacts(
    val fileName: String?,
    val about: About,
    val place: Place?,
    val placeAt: Long,
    val status: Int,
    val rating: Int,
    val marks: Map<String, Mark>,
    val readingTime: Long,
    val sessions: Map<Long, Long>,
    val lastRead: Long
)

/**
 * Finds out what has been changed on this device by comparing the database with what it contained last time.
 * That way nothing that writes to the database has to know about the sync, and nothing can forget it.
 */
object ChangeFinder {

    /** A book that this device has not shared yet, or that has come back to its library. */
    fun first(now: BookFacts, device: String): BookState {
        // What isn't set says nothing, and must not win against what another device knows
        fun <T> stamp(value: T, isSet: Boolean, at: Long) =
            if (isSet) Stamped(value, mapOf(device to at.coerceAtLeast(1L)), at) else Stamped(value)
        val lastRead = maxOf(now.placeAt, now.lastRead)
        return BookState(
            fileName = now.fileName,
            about = Stamped(now.about),
            position = stamp(now.place, now.place != null, now.placeAt),
            status = stamp(now.status, now.status != 0, lastRead),
            rating = stamp(now.rating, now.rating != 0, lastRead),
            marks = now.marks.mapValues { (_, mark) -> stamp<Mark?>(mark, true, mark.timeStamp) },
            readingTime = if (now.readingTime > 0) mapOf(device to ReadingShare(now.readingTime, lastRead.coerceAtLeast(1L))) else emptyMap(),
            sessions = now.sessions
        )
    }

    /** @param before what the database contained when it was last looked at, with its history. */
    fun next(before: BookState, now: BookFacts, device: String, time: Long): BookState {
        val marks = LinkedHashMap(before.marks)
        for ((key, mark) in now.marks) {
            val known = before.marks[key]
            if (known?.value != mark)
                marks[key] = SyncMerge.change(known ?: Stamped<Mark?>(null), mark, device, time)
        }
        for ((key, known) in before.marks) {
            if (known.value != null && key !in now.marks)
                marks[key] = SyncMerge.change(known, null, device, time)
        }
        val sessions = HashMap(before.sessions)
        sessions.putAll(now.sessions)
        for ((start, duration) in before.sessions) {
            if (duration != BookState.DELETED && start !in now.sessions) sessions[start] = BookState.DELETED
        }
        val read = now.readingTime - before.totalReadingTime
        val own = before.readingTime[device]
        return before.copy(
            fileName = now.fileName ?: before.fileName,
            about = if (now.about == before.about.value) before.about else SyncMerge.change(before.about, now.about, device, time),
            position = if (isMoved(before.position.value, now.place))
                SyncMerge.change(before.position, now.place, device, time).copy(at = now.placeAt) else before.position,
            status = if (now.status == before.status.value) before.status else SyncMerge.change(before.status, now.status, device, time),
            rating = if (now.rating == before.rating.value) before.rating else SyncMerge.change(before.rating, now.rating, device, time),
            marks = marks,
            // Without a place there is nothing the database could keep the time with
            readingTime = if (read == 0L || now.place == null) before.readingTime
                else before.readingTime + (device to ReadingShare((own?.duration ?: 0L) + read, maxOf(time, (own?.version ?: 0L) + 1))),
            sessions = sessions,
            removed = if (before.removed.value) SyncMerge.change(before.removed, false, device, time) else before.removed
        )
    }

    /**
     * Opening a book already changes its place: it becomes the beginning of the page that is shown, which
     * on another screen is a little before the place where it was left. That is not reading.
     */
    private fun isMoved(before: Place?, now: Place?): Boolean {
        if (now == null || before == null) return now != null
        if (now.startPos == before.startPos) return abs(now.percent - before.percent) > maxOf(500, 2 * now.pageShare)
        val page = maxOf(now.pageShare, before.pageShare)
        return now.percent !in before.percent - 2 * page..before.percent + page / 2
    }
}
