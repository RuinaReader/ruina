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

package org.eu.nl.syu.yareader.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverImageUtilsTest {

    @Test
    fun smallCoversAreStoredUnchanged() {
        val data = ByteArray(300 * 1024)
        assertSame(data, CoverImageUtils.limitSize(data))
    }

    @Test
    fun largeCoversStayBigEnoughForFullScreenPreview() {
        assertEquals(1, CoverImageUtils.sampleSize(1600))
        assertEquals(1, CoverImageUtils.sampleSize(2560))
        assertEquals(2, CoverImageUtils.sampleSize(4000))
        for (side in 1500..20000 step 100)
            assertTrue("$side", side / CoverImageUtils.sampleSize(side) in 1500..3000)
    }
}
