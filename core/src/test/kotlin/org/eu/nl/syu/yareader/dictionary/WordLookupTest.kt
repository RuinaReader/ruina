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

package org.eu.nl.syu.yareader.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordLookupTest {
    @Test
    fun addressContainsTheWord() {
        assertEquals("https://www.google.com/search?q=define%20caf%C3%A9%20au%20lait", WordLookup.addressOf(WordLookup.GOOGLE.address!!, "café au lait"))
        assertEquals("https://dict.example/a%26b?x=1", WordLookup.addressOf(" https://dict.example/%s?x=1 ", "a&b"))
        assertEquals("https://dict.example/words/night", WordLookup.addressOf("https://dict.example/words/", "night"))
        assertNull(WordLookup.addressOf("file:///etc/passwd", "night"))
        assertNull(WordLookup.addressOf("dict.example/%s", "night"))
        assertNull(WordLookup.addressOf("", "night"))
    }

    @Test
    fun wordIsOneArgumentWhateverIsInIt() {
        assertEquals(listOf("goldendict", "\$(reboot); 'x' \"y"), WordLookup.commandOf("goldendict", "\$(reboot); 'x' \"y", "/home/a"))
        assertEquals(listOf("/home/a/bin/look up", "-d", "", "au lait"), WordLookup.commandOf(" \"~/bin/look up\"  -d '' ", "au lait", "/home/a"))
        assertEquals(listOf("dict", "help"), WordLookup.commandOf("dict", "--help", "/home/a"))
    }

    @Test
    fun incompleteCommandIsNone() {
        for (line in listOf("", "   ", "\"dict", "'' word")) assertNull(line, WordLookup.commandOf(line, "night", "/home/a"))
        assertNull(WordLookup.commandOf("dict", "--", "/home/a"))
    }
}
