/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.engine

import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.PositionProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** An engine without native code must be able to fill the models that crengine-ng fills in JNI. */
class EngineModelsTest {

    @Test
    fun positionCanBeFilledWithoutJni() {
        val position = PositionProperties().apply {
            y = 450
            fullHeight = 1000
            pageHeight = 100
            pageNo = 4
            pageCount = 10
            pageMode = 1
        }
        assertEquals(5000, position.percent)
        assertTrue(position.canMoveToNextPage)
        assertEquals(position, PositionProperties(position))
    }

    @Test
    fun contentsCanBeFilledWithoutJni() {
        val root = DocumentTOCItem()
        val first = root.addEmptyChild().apply { level = 1; name = "One"; path = "p1"; page = 0 }
        val second = root.addEmptyChild().apply { level = 1; name = "Two"; path = "p2"; page = 7; percent = 5000 }
        assertSame(second, first.nextChapter)
        assertSame(first, root.getChapterAtPage(6))
        assertSame(second, root.getChapterAtPage(7))
    }
}
