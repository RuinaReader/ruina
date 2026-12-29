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

import org.eu.nl.syu.yareader.settings.ReadingDefaults

/** The fonts that come with the app, for the pages of books. */
object ReaderFonts {
    /** The folder with their files, in the files of the app. */
    const val FOLDER = "fonts"

    /** Their names, as the engine reads them from the files, and the file that shows what they look like. */
    private val SAMPLES = mapOf(
        ReadingDefaults.FONT to "Literata-Regular.ttf",
        ReadingDefaults.BOOK_FONT to "EBGaramond-Regular.ttf"
    )
    val names: Set<String> get() = SAMPLES.keys

    /** The system doesn't know the fonts of the app by their names. Null if [face] isn't one of them. */
    fun sample(face: String): String? = SAMPLES[face]?.let { "$FOLDER/$it" }
}
