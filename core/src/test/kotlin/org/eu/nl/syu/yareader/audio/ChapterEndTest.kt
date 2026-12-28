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

package org.eu.nl.syu.yareader.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterEndTest {
    @Test
    fun aFileThatWasCutOffIsNotFinished() {
        assertFalse(isChapterComplete(60_000, 120_000))
        assertFalse(isChapterComplete(101_200, 120_000))
        // An hour missing at the end of a long one
        assertFalse(isChapterComplete(9 * 3_600_000L, 10 * 3_600_000L))
    }

    @Test
    fun theLastSecondsMayBeMissing() {
        assertTrue(isChapterComplete(119_800, 120_000))
        assertTrue(isChapterComplete(3_599_000, 3_600_000))
        assertTrue(isChapterComplete(30_000, 30_760))
    }

    @Test
    fun aWrongOrUnknownDurationIsNoDamage() {
        assertTrue(isChapterComplete(2_400_000, 2_250_600))
        assertTrue(isChapterComplete(5_000, null))
        assertTrue(isChapterComplete(5_000, 0))
    }

    @Test
    fun aVeryShortFileCanBeCutOffToo() {
        assertFalse(isChapterComplete(500, 2_000))
        assertTrue(isChapterComplete(1_900, 2_000))
    }
}
