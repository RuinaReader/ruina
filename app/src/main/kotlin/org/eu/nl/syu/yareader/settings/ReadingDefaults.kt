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

package org.eu.nl.syu.yareader.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.TypedValue
import androidx.core.content.edit
import kotlin.math.abs
import kotlin.math.roundToInt

/** How the pages of a book look until someone chooses something else. */
internal object ReadingDefaults {
    /** The font that comes with the app, see ReaderFonts. */
    const val FONT = "Literata"

    /** The other one, with narrow letters like those of many printed novels. */
    const val BOOK_FONT = "EB Garamond"

    /** The margins the engine knows, in pixels. */
    val MARGINS = listOf(
        0, 1, 2, 3, 4, 5, 8, 9,
        10, 11, 12, 13, 14, 15, 16,
        20, 25, 30, 40, 50, 60, 80,
        100, 130, 150, 200
    )

    private const val MARGIN_DP = 20
    private const val WIDE_SCREEN_MARGIN_DP = 40
    private const val WIDE_SCREEN_DP = 600

    /** As the time in the status bar of the system. The engine would take the size for a computer screen. */
    private const val STATUS_FONT_SP = 13f

    fun nearestMargin(px: Int): Int = MARGINS.minBy { abs(it - px) }

    /** Above and below less is enough, as in most books. */
    fun verticalMargin(horizontal: Int): Int = nearestMargin((horizontal * .6f).roundToInt())

    fun forDevice(context: Context): Map<String, String> {
        val resources = context.resources
        val isWide = resources.configuration.smallestScreenWidthDp >= WIDE_SCREEN_DP
        val margin = nearestMargin(
            ((if (isWide) WIDE_SCREEN_MARGIN_DP else MARGIN_DP) * resources.displayMetrics.density).roundToInt()
        )
        val statusFontSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, STATUS_FONT_SP, resources.displayMetrics)
        return mapOf(
            PropNames.Engine.PROP_FONT_FACE to FONT,
            PropNames.Engine.PROP_STATUS_FONT_FACE to FONT,
            PropNames.Engine.PROP_STATUS_FONT_SIZE to "${statusFontSize.roundToInt()}",
            PropNames.Engine.PROP_PAGE_MARGIN_LEFT to "$margin",
            PropNames.Engine.PROP_PAGE_MARGIN_RIGHT to "$margin",
            PropNames.Engine.PROP_PAGE_MARGIN_TOP to "${verticalMargin(margin)}",
            PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM to "${verticalMargin(margin)}",
            // The settings say that this is on, but the engine starts without it, and then it
            // breaks words by a rule of thumb ("wro-ught") and not by those of their language
            PropNames.Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "1",
            // The engine would squeeze the spaces of a line to half their width before it breaks a word
            PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT to "75",
            // A pixel between the letters of a line with little text, or its spaces would be far too wide.
            // Of the font size; with 2 it is still nothing at the usual sizes.
            PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT to "3"
        )
    }

    /** Defaults are stored like a choice of the user. Before the letters could be spaced, this was the one for spaces. */
    fun updateSpacing(saved: SharedPreferences) {
        val spaces = PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT
        if (!saved.contains(PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT) && saved.all[spaces]?.toString() == "85")
            saved.edit { remove(spaces) }
    }
}
