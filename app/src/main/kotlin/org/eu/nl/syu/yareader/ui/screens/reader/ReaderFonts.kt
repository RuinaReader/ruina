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

package org.eu.nl.syu.yareader.ui.screens.reader

import android.content.Context
import androidx.annotation.WorkerThread
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.ReadingDefaults
import java.io.File
import java.io.IOException

/** The fonts that come with the app, for the pages of books. */
internal object ReaderFonts {
    private const val ASSETS = "fonts"

    /** Their names, as the engine reads them from the files, and the file that shows what they look like. */
    private val SAMPLES = mapOf(
        ReadingDefaults.FONT to "Literata-Regular.ttf",
        ReadingDefaults.BOOK_FONT to "EBGaramond-Regular.ttf"
    )
    val names: Set<String> get() = SAMPLES.keys
    private val log = SRLog.create("readerfonts")

    /** The system doesn't know the fonts of the app by their names. Null if [face] isn't one of them. */
    fun sample(context: Context, face: String): FontFamily? =
        SAMPLES[face]?.let { FontFamily(Font("$ASSETS/$it", context.assets)) }

    /** The engine only reads fonts from files, so they are copied out of the app once. */
    @WorkerThread
    fun install(context: Context): File {
        val folder = File(context.filesDir, "reader-fonts")
        try {
            folder.mkdirs()
            val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            for (name in context.assets.list(ASSETS).orEmpty()) {
                val file = File(folder, name)
                context.assets.open("$ASSETS/$name").use { input ->
                    if (file.lastModified() < updated || file.length() != input.available().toLong()) {
                        file.outputStream().use { input.copyTo(it) }
                    }
                }
            }
        } catch (e: IOException) {
            log.error("can't install the fonts of the app", e)
        }
        return folder
    }
}
