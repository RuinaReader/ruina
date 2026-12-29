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

package org.eu.nl.syu.yareader.sync.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ShortCodeTest {
    private val code = ShortCode.random()

    @Test
    fun itIsTheSameHoweverItIsTyped() {
        val letters = code.letters
        assertEquals(ShortCode.LENGTH, letters.length)
        assertFalse(letters.any { it in "ILOU" })
        val typed = letters.lowercase().chunked(4).joinToString(" - ").replace('0', 'o').replace('1', 'l')
        assertEquals(letters, ShortCode.parse(typed)!!.letters)
    }

    @Test
    fun aWrongLetterIsNoticed() {
        val letters = code.letters
        for (i in letters.indices) for (other in "0123456789ABCDEFGHJKMNPQRSTVWXYZ") {
            val typed = letters.replaceRange(i, i + 1, other.toString())
            if (other == letters[i]) assertNotNull(ShortCode.parse(typed)) else assertNull(typed, ShortCode.parse(typed))
        }
        assertNull(ShortCode.parse(letters.dropLast(1)))
        assertNull(ShortCode.parse(letters + "0"))
        assertNull(ShortCode.parse(""))
    }

    /** Both devices have to come to the same, also with other versions: these must never change. */
    @Test
    fun bothMakeTheSameOutOfIt() {
        val known = ShortCode.parse("0123 4567 89AS")!!
        assertEquals("d58093622a4dfe3803565551036d2e4483f5471ef812e8dca6195de77be5faad", known.place.toHexString())
        assertEquals("989c7e34d08c4e734dcd4e67a39db3776b424e9470b1c4c183b90e13967be953", known.secret.toHexString())
        assertNotEquals(ShortCode.random().letters, ShortCode.random().letters)
    }
}
