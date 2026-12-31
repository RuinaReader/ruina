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
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.StatsSpan.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingStatsTest {
    private fun at(month: Int, day: Int, hour: Int = 12, minute: Int = 0, year: Int = 2026): Long =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, minute) }.timeInMillis

    private fun sitting(book: Long, start: Long, minutes: Int, pace: Int = 0) =
        ReadingSession(0, book, start, minutes * 60_000L, minutes * pace, if (pace > 0) minutes * 60_000L else 0L)

    private val year = StatsSpan.of(Period.YEAR, at(6, 15))

    @Test
    fun spansHaveTheirDaysAndMonths() {
        assertEquals(12, year.size)
        assertEquals(at(1, 1, 0), year.start)
        assertEquals(at(1, 1, 0, year = 2027), year.end)
        assertEquals(28, StatsSpan.of(Period.MONTH, at(2, 10)).size)
        // The clock is changed in March and October in many places
        for (month in 1..12) assertEquals(at(month, 5, 0), StatsSpan.of(Period.MONTH, at(month, 5)).let { it.borders[it.partOf(at(month, 5, 23))] })
        val week = StatsSpan.of(Period.WEEK, at(12, 31))
        assertEquals(7, week.size)
        assertEquals(true, at(12, 31, 23, 59) in week)
        assertEquals(12, StatsSpan.of(Period.ALL, at(12, 31), at(4, 4)).size)
        assertEquals(3, StatsSpan.of(Period.ALL, at(12, 31), at(4, 4, year = 2024)).size)
    }

    @Test
    fun timeGoesToItsMonthAndBook() {
        val stats = ReadingStats(
            year, listOf(sitting(1, at(4, 4), 30), sitting(2, at(4, 5), 60), sitting(1, at(4, 6), 40), sitting(1, at(12, 31), 5), sitting(1, at(1, 1, year = 2027), 99))
        )
        assertEquals(135 * 60_000L, stats.time)
        assertEquals(listOf(1L to 70L, 2L to 60L), stats.piles[3].map { it.book to it.time / 60_000 })
        assertEquals(listOf(1L, 2L), stats.books.map { it.book })
        assertEquals(4, stats.days)
        assertEquals(3, stats.daysInARow)
        assertNull("nothing is known about the words", stats.words)
        assertNull(stats.pace)
    }

    @Test
    fun entriesOfSinglePagesAreOneSitting() {
        val pages = List(30) { sitting(1, at(4, 4, 22, it * 2), 2) }
        val stats = ReadingStats(year, pages + sitting(1, at(4, 4, 23, 30), 25))
        assertEquals(60 * 60_000L, stats.longest)
        assertEquals(60L to 25L, stats.hours[22] / 60_000 to stats.hours[23] / 60_000)
    }

    @Test
    fun aSittingCanGoOnIntoTheNextHour() {
        val hours = ReadingStats(year, listOf(sitting(1, at(7, 1, 23, 45), 40))).hours
        assertEquals(15L to 25L, hours[23] / 60_000 to hours[0] / 60_000)
    }

    @Test
    fun speedLeavesOutWhatIsNotReading() {
        val read = listOf(sitting(1, at(4, 4), 60, 250), sitting(1, at(4, 5), 40, 300), sitting(2, at(5, 5), 30, 280))
        val stats = ReadingStats(year, read + sitting(2, at(5, 6), 10, 850) + sitting(2, at(5, 7), 10, 90))
        assertEquals(270, stats.paces[3])
        assertEquals(280, stats.paces[4])
        assertNull(stats.paces[5])
        assertEquals(listOf(270, 280), stats.books.map { it.pace })
        // Slowly read words were read, those that flew past weren't
        assertEquals(60 * 250 + 40 * 300 + 30 * 280 + 10 * 90, stats.words)
    }

    @Test
    fun aYearIsLookedBackOnWhenItEnds() {
        val sessions = listOf(sitting(1, at(4, 4), 30))
        assertNull(ReadingStats.yearToLookBackOn(at(12, 19), sessions, firstDay = 20))
        assertEquals(2026, ReadingStats.yearToLookBackOn(at(12, 20), sessions, firstDay = 20))
        assertEquals(2026, ReadingStats.yearToLookBackOn(at(1, 31, year = 2027), sessions))
        assertNull(ReadingStats.yearToLookBackOn(at(2, 1, year = 2027), sessions))
        assertNull("nothing was read", ReadingStats.yearToLookBackOn(at(1, 5), sessions))
    }

    @Test
    fun booksAreFinishedWhenTheyWereLastRead() {
        fun book(id: Long, state: BookInfo.ReadingStatus) = BookInfo().apply { this.id = id; readingStatus = state }
        val sessions = listOf(sitting(1, at(3, 1), 10), sitting(1, at(5, 1), 10), sitting(2, at(4, 1), 10), sitting(3, at(4, 1), 10))
        val books = listOf(book(1, BookInfo.ReadingStatus.DONE), book(2, BookInfo.ReadingStatus.DONE), book(3, BookInfo.ReadingStatus.IN_READING), book(4, BookInfo.ReadingStatus.DONE))
        val finished = ReadingStats.finishedBooks(books, sessions)
        assertEquals(mapOf(1L to at(5, 1, 12, 10), 2L to at(4, 1, 12, 10)), finished)
        assertEquals(listOf(2L, 1L), ReadingStats(year, sessions, finished).finished)
    }
}
