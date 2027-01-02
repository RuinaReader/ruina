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

package org.eu.nl.syu.yareader.ui.screens.importexport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPlaybackTest {
    private val frame = 1 / 60f

    /** An import of [total] files that is over at once. @return how long it was shown, in seconds */
    private fun ImportPlayback.playAll(total: Int, eachFrame: () -> Unit = {}): Float {
        repeat(total) { add("Book ${it + 1}") }
        var frames = 0
        while (!advance(frame, total, total, "Book $total")) {
            eachFrame()
            check(++frames < 1000) { "it never ends" }
        }
        return frames * frame
    }

    @Test
    fun anImportThatIsOverAtOnceCanStillBeFollowed() {
        val times = listOf(1, 15, 1000, 20000).map { ImportPlayback().playAll(it) }
        assertTrue(times.toString(), times.first() in .4f..1f)
        assertTrue(times.toString(), times.drop(1).all { it in 1f..2f })
    }

    @Test
    fun theCountOnlyGrowsAndNeverJumps() {
        val playback = ImportPlayback()
        val counts = ArrayList<Int>()
        playback.playAll(1000) { counts += playback.count }
        // The last one stays for a moment
        assertTrue(counts.count { it == 1000 } * frame > .2f)
        assertTrue(counts.zipWithNext().all { (a, b) -> b - a in 0..20 })
        assertEquals(1000, playback.count)
        assertEquals(1f, playback.share, 0f)
    }

    @Test
    fun aNameStaysLongEnoughToBeRead() {
        val playback = ImportPlayback()
        val names = ArrayList<String>()
        playback.playAll(1000) { names += playback.name }
        val lengths = names.groupingBy { it }.eachCount().values.toList()
        assertTrue(lengths.toString(), lengths.size in 3..5 && lengths.dropLast(1).all { it * frame >= .39f })
    }

    @Test
    fun aSlowImportIsShownAsItIs() {
        val playback = ImportPlayback()
        repeat(60) { playback.advance(frame, 0, 3, "First") }
        assertEquals(0 to "First", playback.count to playback.name)
        assertTrue(playback.isResting)
        playback.add("First")
        playback.advance(frame, 1, 3, "Second")
        assertTrue(!playback.isResting)
        repeat(120) { playback.advance(frame, 1, 3, "Second") }
        assertEquals(1 to "Second", playback.count to playback.name)
    }

    @Test
    fun aPageThatIsOpenedLaterBeginsThere() {
        val playback = ImportPlayback(start = 40)
        playback.advance(frame, 40, 50, "Book 41")
        assertEquals(40 to "Book 41", playback.count to playback.name)
    }
}
