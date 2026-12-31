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

import org.eu.nl.syu.yareader.core.Utils
import java.util.Calendar
import kotlin.math.abs

/**
 * What of a book can be seen.
 *
 * @param step how many pages are shown at once, 0 if the book is scrolled
 * @param top of the page in the whole book, in pixels, like [height]
 */
data class PageOnScreen(val number: Int, val step: Int, val count: Int, val top: Int, val height: Int) {
    /** Who scrolls is on another page once nearly all of the old one is gone. */
    fun isSameAs(other: PageOnScreen): Boolean = when {
        step != other.step || height != other.height -> false
        step == 0 -> abs(top - other.top) < height * 9L / 10
        else -> number == other.number && count == other.count
    }

    /** How much was read to get from here to [next], in pages; null if it wasn't by going on reading. */
    fun readUntil(next: PageOnScreen): Double? = when {
        step != next.step || height != next.height || height <= 0 -> null
        step == 0 -> ((next.top - top).toDouble() / height).takeIf { it in 0.0..1.5 }
        else -> 1.0.takeIf { count == next.count && next.number == number + step }
    }
}

/**
 * Counts how long the open book has been read, page by page. Can be asked from any thread.
 *
 * - A page that was turned too fast to be read doesn't count.
 * - A page that stays open for very long only counts for as long as somebody could read it. The user has gone away.
 * - A short look into a book doesn't count at all. What is longer than [LEAST_SITTING] counts from its beginning.
 *
 * @param isCounted false while time doesn't count at all, as in incognito mode
 * @param mayBegin false for a book whose time is complete, because it was finished
 * @param now for durations, in milliseconds
 * @param time of the day, in milliseconds
 * @param onRead gets the sitting each time that it has grown. Its start stays the same. It has no book.
 */
class ReadingClock(
    private val isCounted: () -> Boolean = { true },
    private val mayBegin: () -> Boolean = { true },
    private val now: () -> Long = Utils::uptime,
    private val time: () -> Long = Utils::timeStamp,
    private val onRead: (ReadingSession) -> Unit,
) {
    /** @param isWhole whether it has been read from its first word on */
    private class Page(val place: PageOnScreen?, val words: Int?, val isWhole: Boolean, val since: Long) {
        var spent = 0L
        var isAloud = false

        /** Milliseconds that count. Never gets smaller, so nothing counts before it is known which page it is. */
        val counted: Long
            get() {
                if (place == null) return 0L
                val least = maxOf(LEAST_PAGE, (words ?: 0) * MINUTE / FASTEST)
                val most = if (words == null) MOST_WITHOUT_TEXT else MOST_BESIDES_TEXT + words * MINUTE / SLOWEST
                return if (spent < least) 0L else minOf(spent, most)
            }

        /** Whether it says how fast the user reads: not if they have done something else in between. */
        val showsPace: Boolean
            get() = isWhole && !isAloud && words != null && words >= ENOUGH_WORDS && counted > 0 && spent <= PAUSE + words * MINUTE / SLOWEST_PACE
    }

    private var begin: Long? = null

    /** From before this sitting. */
    private var before = 0L

    private var page = Page(null, null, false, 0L)

    /** The page before, as long as it isn't known whether the user has really left it. */
    private var left: Page? = null

    /** Spent on pages after [left] that nobody has looked at for long enough to know which they were. */
    private var between = 0L

    private var sittingStart: Long? = null
    private var settled = 0L
    private var words = 0
    private var wordsTime = 0L
    private var reported: ReadingSession? = null
    private var lastActive = 0L

    /** Something lies on the page: nothing counts, even if the window comes back to the front. */
    private var isPaused = false

    /** The voice turns the pages, that says nothing about how fast the user reads. */
    @set:Synchronized
    var isAloud = false
        set(value) {
            tick()
            field = value
        }

    /** Milliseconds, with those from before the book was opened. */
    val total: Long
        @Synchronized get() = before + ofSitting

    private val ofSitting: Long
        get() = (settled + (left?.counted ?: 0L) + page.counted).let { if (it < LEAST_SITTING) 0L else it }

    /** For another book, or if the user has changed the number. The clock goes on if it runs. */
    @Synchronized
    fun setTotal(millis: Long) {
        tick()
        before = millis - ofSitting
    }

    /** For a book that is just being opened. */
    @Synchronized
    fun reset(millis: Long) {
        begin = null
        beginSitting()
        page = Page(null, null, false, time())
        before = millis
    }

    @Synchronized
    fun start() {
        if (begin != null || isPaused || !isCounted() || !mayBegin()) return
        if (lastActive != 0L && time() - lastActive > LONG_PAUSE) {
            before += ofSitting
            beginSitting()
        }
        begin = now()
    }

    @Synchronized
    fun stop() {
        update()
        begin = null
    }

    /** Adds the time until now to [total]. */
    @Synchronized
    fun update() {
        tick()
        report()
    }

    @Synchronized
    fun pause() {
        isPaused = true
        stop()
    }

    @Synchronized
    fun resume() {
        isPaused = false
        start()
    }

    /** Another page may be on the screen now. Which one it is, [show] tells when the user stays there. */
    @Synchronized
    fun turn() {
        tick()
        if (page.place == null) between += page.spent
        else {
            left = page
            between = 0L
        }
        page = Page(null, null, false, time()).also { it.isAloud = isAloud }
    }

    /** Whether [show] doesn't need the words of this page. */
    @Synchronized
    fun knows(place: PageOnScreen): Boolean = (page.place ?: left?.place)?.isSameAs(place) == true

    /** @param words how many are on the page, null if that can't be known */
    @Synchronized
    fun show(place: PageOnScreen, words: Int?) {
        tick()
        if (page.place != null) {
            if (page.place!!.isSameAs(place)) return
            turn()
        }
        val old = left
        val oldPlace = old?.place
        if (old != null && oldPlace!!.isSameAs(place)) {
            old.spent += between + page.spent
            old.isAloud = old.isAloud || page.isAloud
            page = old
        } else {
            val isFurther = oldPlace != null && (oldPlace.readUntil(place) != null || oldPlace.count == place.count && place.number > oldPlace.number)
            val new = Page(place, words, isFurther, page.since)
            new.spent = page.spent + if (old == null) between else 0L
            new.isAloud = page.isAloud
            page = Page(null, null, false, 0L)
            if (old != null) settle(old, oldPlace!!.readUntil(place))
            page = new
        }
        left = null
        between = 0L
    }

    /** @param read how much of the page, null if the user didn't just go on */
    private fun settle(old: Page, read: Double?) {
        left = null
        val counted = old.counted
        if (counted > 0) {
            if (sittingStart == null) sittingStart = old.since
            settled += counted
            if (read != null && old.showsPace) {
                words += (old.words!! * read).toInt()
                wordsTime += old.spent
            }
        }
        // The history is one of days
        val isOver = sittingStart?.let { !isSameDay(it, time()) } == true || old.spent > counted + LONG_PAUSE
        if (isOver) {
            report()
            before += ofSitting
            beginSitting()
        }
    }

    /** What was counted has to be a part of [before] already. */
    private fun beginSitting() {
        left = null
        between = 0L
        sittingStart = null
        settled = 0L
        words = 0
        wordsTime = 0L
        reported = null
        lastActive = 0L
        page = Page(page.place, page.words, false, time())
    }

    private fun tick() {
        val since = begin ?: return
        val end = now()
        begin = end
        if (!isCounted()) return
        page.spent += end - since
        page.isAloud = page.isAloud || isAloud
        lastActive = time()
    }

    private fun report() {
        val duration = ofSitting
        if (duration == 0L) return
        val start = sittingStart ?: (left?.takeIf { it.counted > 0 } ?: page).since.also { sittingStart = it }
        val last = reported
        if (last != null && duration - last.duration < LEAST_REPORT && words == last.words) return
        val sitting = ReadingSession(bookId = 0, startTime = start, duration = duration, words = words, wordsTime = wordsTime)
        reported = sitting
        onRead(sitting)
    }

    private fun isSameDay(a: Long, b: Long): Boolean {
        fun day(millis: Long) = Calendar.getInstance().run {
            timeInMillis = millis
            get(Calendar.YEAR) to get(Calendar.DAY_OF_YEAR)
        }
        return day(a) == day(b)
    }

    companion object {
        private const val MINUTE = 60_000L

        /** In words per minute: who is faster doesn't read, and who is slower does something else. */
        const val FASTEST = 900
        private const val SLOWEST = 80
        private const val SLOWEST_PACE = 100

        /** In milliseconds. */
        const val LEAST_SITTING = 30_000L
        private const val LEAST_PAGE = 3_000L
        private const val MOST_WITHOUT_TEXT = 120_000L
        private const val MOST_BESIDES_TEXT = 45_000L
        private const val PAUSE = 5_000L
        private const val LONG_PAUSE = 10 * MINUTE
        private const val LEAST_REPORT = 1_000L

        /** A page with less, such as the end of a chapter, says little about the pace. */
        private const val ENOUGH_WORDS = 20
    }
}
