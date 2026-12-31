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

package org.eu.nl.syu.yareader.reader

import java.util.Calendar
import java.util.TimeZone
import org.eu.nl.syu.yareader.models.BookInfo

/**
 * A stretch of time that is looked at, and the parts it is made of.
 *
 * @property borders where each part begins, and at last where the stretch ends.
 * @property parts what a part is: a day, a month or a year.
 */
class StatsSpan(val period: Period, val borders: List<Long>, val parts: Part) {
    enum class Period { WEEK, MONTH, YEAR, ALL }
    enum class Part { DAY, MONTH, YEAR }

    val start: Long get() = borders.first()
    val end: Long get() = borders.last()
    val size: Int get() = borders.size - 1

    operator fun contains(time: Long) = time in start until end

    /** The index of the part, -1 if [time] is in none of them. */
    fun partOf(time: Long): Int = if (time in this) borders.indexOfLast { it <= time } else -1

    companion object {
        /** The week, month or year in which [time] is. For everything, the time since [first] was read. */
        fun of(period: Period, time: Long, first: Long = time): StatsSpan {
            val day = startOfDay(time)
            return when (period) {
                Period.WEEK -> {
                    day.add(Calendar.DAY_OF_YEAR, -Math.floorMod(day.get(Calendar.DAY_OF_WEEK) - day.firstDayOfWeek, 7))
                    StatsSpan(period, borders(day, Calendar.DAY_OF_YEAR, 7), Part.DAY)
                }
                Period.MONTH -> {
                    day.set(Calendar.DAY_OF_MONTH, 1)
                    StatsSpan(period, borders(day, Calendar.DAY_OF_YEAR, day.getActualMaximum(Calendar.DAY_OF_MONTH)), Part.DAY)
                }
                Period.YEAR -> {
                    day.set(Calendar.DAY_OF_YEAR, 1)
                    StatsSpan(period, borders(day, Calendar.MONTH, 12), Part.MONTH)
                }
                Period.ALL -> {
                    val begin = startOfDay(minOf(first, time)).apply { set(Calendar.DAY_OF_YEAR, 1) }
                    val years = day.get(Calendar.YEAR) - begin.get(Calendar.YEAR) + 1
                    // A single year is one pile, which says nothing
                    if (years == 1) StatsSpan(period, borders(begin, Calendar.MONTH, 12), Part.MONTH)
                    else StatsSpan(period, borders(begin, Calendar.YEAR, years), Part.YEAR)
                }
            }
        }

        private fun borders(from: Calendar, step: Int, count: Int) = buildList {
            // Step by step: a day isn't always 24 hours long
            for (i in 0..count) add(from.timeInMillis).also { from.add(step, 1) }
        }

        private fun startOfDay(time: Long): Calendar = Calendar.getInstance().apply {
            timeInMillis = time
            for (field in intArrayOf(Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND)) set(field, 0)
        }
    }
}

/** What was read of a book. [pace] is in words a minute, null if too little is known. */
class BookReading(val book: Long, val time: Long, val pace: Int?)

/**
 * What was read in a [span], from the sittings of the history. All times are in milliseconds.
 *
 * @param sessions all there are, also those outside of the span: they say how fast the user reads.
 * @param finished when each finished book was read to its end, see [finishedBooks].
 */
class ReadingStats(val span: StatsSpan, sessions: List<ReadingSession>, finished: Map<Long, Long> = emptyMap()) {
    private val own = sessions.filter { it.startTime in span }
    private val usual = usualPace(sessions)
    private val zone = TimeZone.getDefault()

    val time: Long = own.sumOf { it.duration }

    /** For each part of the span the books that were read and for how long, the longest first. */
    val piles: List<List<BookReading>>

    /** The words a minute in each part of the span. */
    val paces: List<Int?>

    init {
        val parts = own.groupBy { span.partOf(it.startTime) }
        piles = List(span.size) { booksOf(parts[it].orEmpty()) }
        paces = List(span.size) { paceOf(parts[it].orEmpty()) }
    }

    val books: List<BookReading> = booksOf(own)
    val pace: Int? = paceOf(own)

    /** Null if it isn't known for most of the time: a small number would look like all there was. */
    val words: Int? = own.filter { it.wordsTime > 0 }.let { known ->
        if (time == 0L || known.sumOf { it.duration } < time * .8) null
        else known.filterNot { isSkimmed(it) }.sumOf { it.words }
    }

    /** The books that were finished, the first one first. */
    val finished: List<Long>

    /** When the books in [finished] were finished. */
    val finishedAt: List<Long>

    init {
        val own = finished.entries.filter { it.value in span }.sortedBy { it.value }
        this.finished = own.map { it.key }
        finishedAt = own.map { it.value }
    }

    private val daysRead = own.groupBy { Math.floorDiv(local(it.startTime), DAY) }
        .filterValues { day -> day.sumOf { it.duration } >= MINUTE }.keys.sorted()

    /** On how many days something was read. */
    val days: Int = daysRead.size

    /** The most days in a row on which something was read. */
    val daysInARow: Int

    init {
        var most = 0
        var row = 0
        daysRead.forEachIndexed { index, day ->
            row = if (index > 0 && daysRead[index - 1] == day - 1) row + 1 else 1
            most = maxOf(most, row)
        }
        daysInARow = most
    }

    /** The longest time without a pause worth mentioning. */
    val longest: Long

    init {
        var most = 0L
        var current = 0L
        var end = Long.MIN_VALUE
        // Older versions have an entry for every page
        for (session in own.sortedBy { it.startTime }) {
            current = if (end != Long.MIN_VALUE && session.startTime - end <= PAUSE) current + session.duration else session.duration
            end = maxOf(end, session.startTime + session.duration)
            most = maxOf(most, current)
        }
        longest = most
    }

    /** How long was read in each of the 24 hours of the day. */
    val hours: LongArray = LongArray(24).also { hours ->
        for (session in own) {
            var at = local(session.startTime)
            val end = at + session.duration
            while (at < end) {
                val next = minOf(end, (Math.floorDiv(at, HOUR) + 1) * HOUR)
                hours[Math.floorMod(Math.floorDiv(at, HOUR), 24L).toInt()] += next - at
                at = next
            }
        }
    }

    private fun local(time: Long) = time + zone.getOffset(time)

    private fun booksOf(sessions: List<ReadingSession>) = sessions.groupBy { it.bookId }
        .map { (book, list) -> BookReading(book, list.sumOf { it.duration }, paceOf(list)) }
        .sortedByDescending { it.time }

    private fun paceOf(sessions: List<ReadingSession>): Int? {
        val fair = sessions.filter { it.wordsTime > 0 && isUsual(it) }
        val time = fair.sumOf { it.wordsTime }
        return if (time < LEAST_TIME) null else speed(fair.sumOf { it.words.toLong() }, time)
    }

    /** What is much faster or slower than usual isn't reading: somebody looks for a place, or thinks of something else. */
    private fun isUsual(session: ReadingSession) =
        usual == null || speed(session.words.toLong(), session.wordsTime).let { it >= usual / 2 && it <= usual * 2 }

    private fun isSkimmed(session: ReadingSession) = usual != null && speed(session.words.toLong(), session.wordsTime) > usual * 2

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR
        private const val PAUSE = 10 * MINUTE

        /** Less than this says nothing about the speed. */
        private const val LEAST_TIME = 5 * MINUTE

        private fun speed(words: Long, time: Long) = (words * MINUTE / time).toInt()

        /** The speed at which half of the time was read faster, and half of it slower. */
        private fun usualPace(sessions: List<ReadingSession>): Int? {
            val known = sessions.filter { it.wordsTime > 0 && it.words > 0 }.sortedBy { speed(it.words.toLong(), it.wordsTime) }
            val half = known.sumOf { it.wordsTime } / 2
            var time = 0L
            return known.firstOrNull { time += it.wordsTime; time > half }?.let { speed(it.words.toLong(), it.wordsTime) }
        }

        /**
         * The year that is almost over, and in January the one before it. Null if there is none, or nothing was read in it.
         *
         * @param firstDay the day of December from which on it is almost over.
         */
        fun yearToLookBackOn(now: Long, sessions: List<ReadingSession>, firstDay: Int = 1): Int? {
            val day = Calendar.getInstance().apply { timeInMillis = now }
            when (day.get(Calendar.MONTH)) {
                Calendar.DECEMBER -> if (day.get(Calendar.DAY_OF_MONTH) < firstDay) return null
                Calendar.JANUARY -> day.add(Calendar.YEAR, -1)
                else -> return null
            }
            val span = StatsSpan.of(StatsSpan.Period.YEAR, day.timeInMillis)
            return day.get(Calendar.YEAR).takeIf { sessions.any { it.startTime in span } }
        }

        /** When the finished books were read to their end: that is only known from the last time they were read. */
        fun finishedBooks(books: List<BookInfo>, sessions: List<ReadingSession>): Map<Long, Long> {
            val last = HashMap<Long, Long>()
            for (session in sessions) last[session.bookId] = maxOf(last[session.bookId] ?: 0L, session.startTime + session.duration)
            return buildMap {
                for (book in books) {
                    val id = book.id ?: continue
                    if (book.readingStatus != BookInfo.ReadingStatus.DONE) continue
                    // A look into it later on moves the place, but isn't a sitting
                    val time = last[id] ?: book.lastPosition?.timeStamp ?: continue
                    if (time > 0) put(id, time)
                }
            }
        }
    }
}
