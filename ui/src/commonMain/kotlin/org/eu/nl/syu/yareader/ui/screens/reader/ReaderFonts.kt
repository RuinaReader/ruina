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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.eu.nl.syu.yareader.settings.ReadingDefaults

/** The fonts that come with the app, for the pages of books. */
object ReaderFonts {
    /** The folder with their files, in the files of the app. */
    const val FOLDER = "fonts"

    /** Their names, as the engine reads them from the files, and how the files begin. */
    private val FAMILIES = mapOf(
        ReadingDefaults.FONT to "Literata",
        ReadingDefaults.BOOK_FONT to "EBGaramond"
    )
    val names: Set<String> get() = FAMILIES.keys

    class FontFile(val path: String, val weight: FontWeight, val style: FontStyle)

    /** The system doesn't know the fonts of the app by their names. Null if [face] isn't one of them. */
    fun files(face: String): List<FontFile>? = FAMILIES[face]?.let { name ->
        listOf(
            FontFile("$FOLDER/$name-Regular.ttf", FontWeight.Normal, FontStyle.Normal),
            FontFile("$FOLDER/$name-Italic.ttf", FontWeight.Normal, FontStyle.Italic),
            FontFile("$FOLDER/$name-Bold.ttf", FontWeight.Bold, FontStyle.Normal),
            FontFile("$FOLDER/$name-BoldItalic.ttf", FontWeight.Bold, FontStyle.Italic)
        )
    }
}
