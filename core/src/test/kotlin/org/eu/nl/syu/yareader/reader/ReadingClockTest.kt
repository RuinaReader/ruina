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

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingClockTest {
    private var now = 1000L
    private var today = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 30, 12, 0, 0) }.timeInMillis
    private var isCounted = true
    private var mayBegin = true
    private val saved = LinkedHashMap<Long, ReadingSession>()
    private val clock = ReadingClock({ isCounted }, { mayBegin }, { now }, { today }) { saved[it.startTime] = it }

    private fun wait(seconds: Int) {
        now += seconds * 1000L
        today += seconds * 1000L
    }

    private fun page(number: Int, count: Int = 300) = PageOnScreen(number, step = 1, count, top = number * 800, height = 800)

    private fun scrolled(top: Int) = PageOnScreen(0, step = 0, 300, top, height = 800)

    /** Turns to a page and stays there. The app looks at it after two seconds. */
    private fun read(place: PageOnScreen, seconds: Int, words: Int? = 250) {
        clock.turn()
        wait(minOf(seconds, 2))
        if (seconds >= 2) clock.show(place, words)
        wait((seconds - 2).coerceAtLeast(0))
    }

    private fun assertTotal(seconds: Int) {
        clock.update()
        assertEquals(seconds * 1000L, clock.total)
    }

    @Test
    fun pagesThatAreReadCount() {
        clock.reset(5000)
        clock.start()
        for (number in 1..4) read(page(number), 60)
        clock.stop()
        wait(100)
        assertTotal(245)
        val sitting = saved.values.single()
        assertEquals(240_000L, sitting.duration)
        // Neither the first page, which may have been begun before, nor the last one, which isn't finished
        assertEquals(500, sitting.words)
        assertEquals(120_000L, sitting.wordsTime)
    }

    @Test
    fun aShortLookDoesNotCount() {
        clock.reset(7000)
        clock.start()
        read(page(1), 25)
        clock.stop()
        assertTotal(7)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun aLongerOneCountsFromItsBeginning() {
        val start = today
        clock.reset(0)
        clock.start()
        read(page(1), 20)
        read(page(2), 20)
        assertTotal(40)
        assertEquals(start, saved.keys.single())
    }

    @Test
    fun turningPagesQuicklyIsNotReading() {
        clock.start()
        read(page(1), 60)
        for (number in 2..40) read(page(number), 1)
        for (number in 41..50) read(page(number), 5)
        read(page(51), 60)
        clock.stop()
        assertTotal(120)
        assertEquals(0L, saved.values.single().wordsTime)
    }

    @Test
    fun whoFallsAsleepDoesNotReadAllNight() {
        clock.start()
        read(page(1), 60)
        read(page(2), 60)
        read(page(3), 8 * 3600, words = 240)
        // 240 words at 80 a minute, and 45 seconds
        assertTotal(120 + 225)
        read(page(4), 60)
        read(page(5), 60)
        clock.stop()
        assertTotal(120 + 225 + 120)
        assertEquals("the next morning is another sitting", 2, saved.size)
    }

    @Test
    fun aPageThatIsDrawnAgainStaysTheSame() {
        clock.start()
        read(page(1), 60)
        read(page(2), 20)
        read(page(2), 1)
        read(page(2), 1)
        read(page(2), 38)
        read(page(3), 60)
        clock.stop()
        assertTotal(180)
        assertEquals(250 to 60_000L, saved.values.single().let { it.words to it.wordsTime })
    }

    @Test
    fun goingBackIsReadingButShowsNoPace() {
        clock.start()
        read(page(5), 60)
        read(page(4), 60)
        read(page(5), 60)
        clock.stop()
        assertTotal(180)
        assertEquals(0L, saved.values.single().wordsTime)
    }

    @Test
    fun aVoiceShowsNoPace() {
        clock.start()
        clock.isAloud = true
        for (number in 1..4) read(page(number), 60)
        clock.stop()
        assertTotal(240)
        assertEquals(0L, saved.values.single().wordsTime)
    }

    @Test
    fun scrollingCountsByWhatHasGoneBy() {
        clock.start()
        read(scrolled(0), 30)
        for (top in 200..2400 step 200) read(scrolled(top), 15)
        clock.stop()
        // The last 15 seconds are too short for a page
        assertTotal(30 + 11 * 15)
        // From 800 to 2400
        assertEquals(500 to 120_000L, saved.values.single().let { it.words to it.wordsTime })
    }

    @Test
    fun pagesWithoutTextCount() {
        clock.start()
        read(page(1), 40, words = null)
        read(page(2), 1000, words = null)
        clock.stop()
        assertTotal(160)
    }

    @Test
    fun nothingCountsBelowAPanel() {
        clock.start()
        read(page(1), 40)
        clock.pause()
        wait(20)
        // The window comes back to the front, but the panel is still open
        clock.start()
        wait(40)
        clock.resume()
        wait(10)
        clock.stop()
        assertTotal(50)
    }

    @Test
    fun aShortPauseGoesOnAndALongOneIsAnotherSitting() {
        clock.start()
        read(page(1), 40)
        clock.stop()
        wait(300)
        clock.start()
        wait(20)
        clock.stop()
        assertEquals(1, saved.size)
        wait(3600)
        clock.start()
        wait(10)
        clock.stop()
        assertTotal(60)
        clock.start()
        wait(30)
        clock.stop()
        assertTotal(100)
        assertEquals(listOf(60_000L, 40_000L), saved.values.map { it.duration })
    }

    @Test
    fun aNewDayIsAnotherSitting() {
        today = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 31, 23, 57, 0) }.timeInMillis
        clock.start()
        for (number in 1..6) read(page(number), 60)
        clock.stop()
        assertEquals(2, saved.size)
        assertTotal(360)
    }

    @Test
    fun incognitoTimeDoesNotCount() {
        clock.start()
        isCounted = false
        read(page(1), 60)
        clock.stop()
        clock.start()
        isCounted = true
        wait(20)
        clock.stop()
        assertTotal(0)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun aFinishedBookKeepsItsTime() {
        clock.reset(700)
        mayBegin = false
        clock.start()
        read(page(1), 60)
        clock.stop()
        assertEquals(700, clock.total)
    }

    @Test
    fun theNumberCanBeChangedWhileItRuns() {
        clock.start()
        read(page(1), 40)
        clock.setTotal(100_000)
        wait(5)
        clock.stop()
        assertTotal(105)
    }

    @Test
    fun wordsAreCounted() {
        assertEquals(5, Words.count("“Don’t,” said well-known Anne—twice."))
        assertEquals(0, Words.count(" … \n"))
        assertEquals(3, Words.count("我喜欢读书"))
        assertEquals(2, Words.count("Привет, мир"))
    }
}
