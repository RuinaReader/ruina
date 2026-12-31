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

import kotlin.math.abs
import kotlin.math.max

/** Something only the user can decide, because two devices have changed it without knowing of each other. */
enum class SyncQuestionField { Position, Status, Rating, About, Removed }

/**
 * The rules by which what two devices know about a book is brought together. Both devices apply them
 * on their own and have to come to the same result, so nothing here may depend on which one is asking.
 */
object SyncMerge {
    enum class Order { Same, Newer, Older, Concurrent }

    class Result(val book: BookState, val questions: Set<SyncQuestionField>)

    /** How [mine] relates to [theirs]. */
    fun compare(mine: Versions, theirs: Versions): Order {
        val hasMore = mine.any { (device, version) -> version > (theirs[device] ?: 0L) }
        val hasLess = theirs.any { (device, version) -> version > (mine[device] ?: 0L) }
        return when {
            hasMore && hasLess -> Order.Concurrent
            hasMore -> Order.Newer
            hasLess -> Order.Older
            else -> Order.Same
        }
    }

    fun join(mine: Versions, theirs: Versions): Versions {
        if (theirs.isEmpty()) return mine
        if (mine.isEmpty()) return theirs
        var joined: HashMap<String, Long>? = null
        for ((device, version) in theirs) {
            val known = mine[device] ?: 0L
            if (version > known) (joined ?: HashMap(mine).also { joined = it })[device] = version
        }
        return joined ?: mine
    }

    /** [stamped] with a new [value], changed on [device]. The new version is above all that it is based on. */
    fun <T> change(stamped: Stamped<T>, value: T, device: String, now: Long): Stamped<T> =
        Stamped(value, stamped.versions + (device to max(now, (stamped.versions[device] ?: 0L) + 1)), now)

    /**
     * @param reconcile makes one value of two that were changed independently; the same one whichever comes first.
     * @return null if only the user can decide.
     */
    private fun <T> merge(mine: Stamped<T>, theirs: Stamped<T>, reconcile: (Stamped<T>, Stamped<T>) -> Stamped<T>?): Stamped<T>? =
        when (compare(mine.versions, theirs.versions)) {
            Order.Newer -> mine
            Order.Older -> theirs
            Order.Same, Order.Concurrent -> {
                val versions = join(mine.versions, theirs.versions)
                if (mine.value == theirs.value) mine.copy(versions = versions)
                else reconcile(mine, theirs)?.copy(versions = versions)
            }
        }

    /** Whether the device that says [theirs] knows everything that the user has done according to [mine]. */
    fun knowsAll(theirs: BookState, mine: BookState): Boolean {
        fun isKnown(mine: Versions, theirs: Versions) = compare(mine, theirs).let { it == Order.Same || it == Order.Older }
        return isKnown(mine.about.versions, theirs.about.versions) && isKnown(mine.position.versions, theirs.position.versions) &&
            isKnown(mine.status.versions, theirs.status.versions) && isKnown(mine.rating.versions, theirs.rating.versions) &&
            isKnown(mine.removed.versions, theirs.removed.versions) &&
            mine.marks.all { (key, mark) -> isKnown(mark.versions, theirs.marks[key]?.versions.orEmpty()) }
    }

    fun merge(mine: BookState, theirs: BookState): Result {
        if ((mine === theirs || mine == theirs) && mine.readingTime.size <= 1) return Result(mine, emptySet())
        val questions = HashSet<SyncQuestionField>()
        fun <T> decide(field: SyncQuestionField, mine: Stamped<T>, theirs: Stamped<T>, reconcile: (Stamped<T>, Stamped<T>) -> Stamped<T>? = { _, _ -> null }) =
            merge(mine, theirs, reconcile) ?: mine.also { questions.add(field) }

        val position = decide(SyncQuestionField.Position, mine.position, theirs.position, ::nearest)
        val book = BookState(
            fileName = mine.fileName ?: theirs.fileName,
            about = decide(SyncQuestionField.About, mine.about, theirs.about) { a, b ->
                // Nothing is known about a book that has never been looked into
                if (a.value == About()) b else if (b.value == About()) a else null
            },
            position = position,
            status = decide(SyncQuestionField.Status, mine.status, theirs.status) { a, b -> notDefault(a, b, 0) },
            rating = decide(SyncQuestionField.Rating, mine.rating, theirs.rating) { a, b -> notDefault(a, b, 0) },
            marks = mergeMarks(mine.marks, theirs.marks),
            readingTime = mergeReadingTime(mine.readingTime, theirs.readingTime),
            sessions = mergeSessions(mine.sessions, theirs.sessions),
            pace = mergePace(mine.pace, theirs.pace),
            // Whoever still has the book is asked about it
            removed = merge(mine.removed, theirs.removed) { a, b -> if (a.value) b else a } ?: mine.removed,
            chosen = mergeChosen(mine.chosen, theirs.chosen),
            deleteFrom = mergeDeleteFrom(mine.deleteFrom, theirs.deleteFrom)
        )
        return Result(book, questions)
    }

    /**
     * For a book that isn't in the library here. That the user has removed it on this device is only over when another
     * one brings it back after that.
     */
    fun mergeAway(mine: BookState, theirs: BookState): BookState = mine.copy(
        removed = if (mine.removed.value && compare(mine.removed.versions, theirs.removed.versions) == Order.Older) theirs.removed else mine.removed,
        chosen = mergeChosen(mine.chosen, theirs.chosen),
        deleteFrom = mergeDeleteFrom(mine.deleteFrom, theirs.deleteFrom)
    )

    private fun mergeChosen(mine: Stamped<Boolean>, theirs: Stamped<Boolean>) = merge(mine, theirs) { a, b -> if (a.value) a else b }!!

    private fun mergeDeleteFrom(mine: Stamped<Set<String>>, theirs: Stamped<Set<String>>) =
        merge(mine, theirs) { a, b -> Stamped(a.value + b.value, at = max(a.at, b.at)) }!!

    /** Neither has been set by the user, if both are without a version; then the one that says something is better. */
    private fun notDefault(a: Stamped<Int>, b: Stamped<Int>, default: Int): Stamped<Int>? = when (default) {
        a.value -> if (a.versions.isEmpty()) b else null
        b.value -> if (b.versions.isEmpty()) a else null
        else -> null
    }

    /** Nobody wants to be asked about a page or two: the later one is right. */
    private fun nearest(a: Stamped<Place?>, b: Stamped<Place?>): Stamped<Place?>? {
        val placeA = a.value ?: return b
        val placeB = b.value ?: return a
        if (!isNearby(placeA, placeB)) return null
        if (a.at != b.at) return if (a.at > b.at) a else b
        return if (placeA.startPos >= placeB.startPos) a else b
    }

    /** Within two pages or so. */
    fun isNearby(a: Place, b: Place): Boolean =
        abs(a.percent - b.percent) <= max(MIN_DISTANCE, 2 * max(a.pageShare, b.pageShare))

    private fun mergeMarks(mine: Map<String, Stamped<Mark?>>, theirs: Map<String, Stamped<Mark?>>): Map<String, Stamped<Mark?>> {
        if (theirs.isEmpty()) return mine
        val merged = LinkedHashMap(mine)
        for ((key, mark) in theirs) {
            val known = merged[key]
            merged[key] = if (known == null) mark else merge(known, mark, ::keepBoth)!!
        }
        return merged
    }

    /** Never loses something that was written: a note wins over its deletion, and two notes become one. */
    private fun keepBoth(a: Stamped<Mark?>, b: Stamped<Mark?>): Stamped<Mark?> {
        val markA = a.value ?: return b
        val markB = b.value ?: return a
        val (first, second) = if (compareBy<Mark>({ it.timeStamp }, { it.comment.orEmpty() }, { it.toString() }).compare(markA, markB) <= 0)
            markA to markB else markB to markA
        val early = first.comment.orEmpty().trim()
        val late = second.comment.orEmpty().trim()
        val comment = when {
            late.contains(early) -> late
            early.contains(late) -> early
            else -> "$early\n\n$late"
        }
        return Stamped(second.copy(comment = comment.ifEmpty { null }), at = max(a.at, b.at))
    }

    private fun mergeReadingTime(mine: Map<String, ReadingShare>, theirs: Map<String, ReadingShare>): Map<String, ReadingShare> {
        if (theirs.isEmpty()) return mine
        var merged: HashMap<String, ReadingShare>? = null
        for ((device, share) in theirs) {
            val known = mine[device]
            if (known == null || share.version > known.version) (merged ?: HashMap(mine).also { merged = it })[device] = share
        }
        val result = merged ?: return mine
        if (result.size <= 1) return result
        // The same time on two devices to the millisecond was read once and copied with a backup: one of them keeps it
        var hasDuplicate = false
        val seen = HashSet<ReadingShare>(result.size)
        for (share in result.values) {
            if (share.duration > 0 && !seen.add(share)) {
                hasDuplicate = true
                break
            }
        }
        if (!hasDuplicate) return result
        for ((share, devices) in result.entries.filter { it.value.duration > 0 }.groupBy({ it.value }, { it.key })) {
            if (devices.size > 1) for (device in devices - devices.min()) result[device] = ReadingShare(0L, share.version + 1)
        }
        return result
    }

    /** A session only grows, so the one with more time is newer. */
    private fun mergePace(mine: Map<Long, Pace>, theirs: Map<Long, Pace>): Map<Long, Pace> {
        if (theirs.isEmpty()) return mine
        val merged = HashMap(mine)
        for ((start, pace) in theirs) if (pace.time > (merged[start]?.time ?: 0L)) merged[start] = pace
        return merged
    }

    private fun mergeSessions(mine: Map<Long, Long>, theirs: Map<Long, Long>): Map<Long, Long> {
        if (theirs.isEmpty()) return mine
        val merged = HashMap(mine)
        for ((start, duration) in theirs) {
            val known = merged[start]
            merged[start] = when {
                known == null -> duration
                known == BookState.DELETED || duration == BookState.DELETED -> BookState.DELETED
                else -> max(known, duration)
            }
        }
        return merged
    }

    /**
     * Two devices know the same book under another title or series, and neither has changed it since they talk to
     * each other. One that says the same as the [file] has only read it there, so the user must have edited the other.
     *
     * @return null if that doesn't tell which one is right.
     */
    fun edited(mine: Stamped<About>, device: String, theirs: Stamped<About>, other: String, file: About): Stamped<About>? {
        if (compare(mine.versions, theirs.versions) != Order.Same) return null
        fun Stamped<About>.by(editor: String) = copy(versions = versions + (editor to (versions[editor] ?: 0L) + 1))
        return when (file) {
            mine.value -> theirs.by(other)
            theirs.value -> mine.by(device)
            else -> null
        }
    }

    /** What the user has decided: [chosen] instead of all that was known, on every device. */
    fun resolve(mine: BookState, chosen: BookState, others: Collection<BookState>, fields: Set<SyncQuestionField>, device: String, now: Long): BookState {
        fun <T> decide(field: SyncQuestionField, of: (BookState) -> Stamped<T>): Stamped<T> {
            if (field !in fields) return of(mine)
            val versions = others.fold(of(mine).versions) { all, other -> join(all, of(other).versions) }
            // The time stays that of the reading, not that of the answer
            return change(Stamped(of(chosen).value, versions), of(chosen).value, device, now).copy(at = of(chosen).at)
        }
        return mine.copy(
            position = decide(SyncQuestionField.Position, BookState::position),
            status = decide(SyncQuestionField.Status, BookState::status),
            rating = decide(SyncQuestionField.Rating, BookState::rating),
            about = decide(SyncQuestionField.About, BookState::about),
            removed = decide(SyncQuestionField.Removed, BookState::removed)
        )
    }

    /** Half a percent. */
    private const val MIN_DISTANCE = 50
}
