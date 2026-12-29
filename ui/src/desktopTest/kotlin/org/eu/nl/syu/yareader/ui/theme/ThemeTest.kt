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
package org.eu.nl.syu.yareader.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeTest {

    private fun hex(color: Color) = "%08X".format(color.toArgb())
    private fun some(scheme: ColorScheme) = scheme.run { listOf(primary, onPrimary, surface, onSurfaceVariant, surfaceContainerHigh, outline, error).map(::hex) }

    /** As Google's own library for Android makes them. Another version of ours must not change the look of the app. */
    @Test
    fun theColoursAreThoseOfMaterial() {
        val cloth = BookTint(0xFF1C2F60.toInt(), 0xFFF0C26B.toInt())
        assertEquals(listOf("FF7B5806", "FFFFFFFF", "FFFAF8FF", "FF424656", "FFE7E7F3", "FF727688", "FFBA1A1A"), some(bookColorScheme(cloth, isDark = false)))
        assertEquals(listOf("FFEDC069", "FF412D00", "FF0E1322", "FFBEC5E3", "FF24293A", "FF8890AC", "FFFFB4AB"), some(bookColorScheme(cloth, isDark = true)))
    }

    @Test
    fun aColourIsReadFromItsNumber() {
        assertEquals("FF102030", colorOfHex("102030")?.let(::hex))
        assertEquals("80F02030", colorOfHex("80f02030")?.let(::hex))
        for (wrong in listOf("", "12345", "1234567", "red", "+1234567", "GG000000")) assertEquals(wrong, null, colorOfHex(wrong))
    }
}
