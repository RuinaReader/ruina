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

package org.eu.nl.syu.yareader.settings

import kotlin.math.abs
import kotlin.math.roundToInt

/** How many pixels the units of this screen have. */
interface ScreenUnits {
    val smallestWidthDp: Int
    fun dpToPx(dp: Int): Float
    /** Follows the size of text that the user has set for the system. */
    fun spToPx(sp: Float): Float

    /** Of the text of books, in pixels. Null if the engine should choose one. */
    val fontSize: Int? get() = null
}

/** How the pages of a book look until someone chooses something else. */
object ReadingDefaults {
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

    fun nearestMargin(px: Int): Int = nearestMargin(px.toFloat())

    fun nearestMargin(px: Float): Int = MARGINS.minBy { abs(it - px) }

    /** What is stored for one of [SettingKind.sizes]. */
    fun sizeText(setting: String, pixels: Float): String =
        "${if (setting in PAGE_MARGINS) nearestMargin(pixels) else pixels.roundToInt()}"

    private val PAGE_MARGINS = setOf(
        PropNames.Engine.PROP_PAGE_MARGIN_TOP, PropNames.Engine.PROP_PAGE_MARGIN_BOTTOM,
        PropNames.Engine.PROP_PAGE_MARGIN_LEFT, PropNames.Engine.PROP_PAGE_MARGIN_RIGHT,
    )

    /**
     * Sizes are stored in pixels. When the [screen] has got others, because the size of the display was changed in the
     * settings of the system or the app was moved to another device, text and margins are still as large as they were.
     */
    fun fitSizes(saved: KeyValueStore, screen: ScreenUnits) {
        val density = screen.dpToPx(1)
        if (!density.isFinite() || density <= 0) return
        val old = saved.all[SettingsPrefs.PREF_KEY_SIZES_DENSITY]?.toString()?.toFloatOrNull()
        if (old == density) return
        val changes = hashMapOf<String, String?>(SettingsPrefs.PREF_KEY_SIZES_DENSITY to "$density")
        if (old != null && old.isFinite() && old > 0) {
            for (name in SettingKind.sizes) {
                val pixels = saved.all[name]?.toString()?.toFloatOrNull() ?: continue
                changes[name] = sizeText(name, pixels * density / old)
            }
        }
        saved.change(changes)
    }

    /** Above and below less is enough, as in most books. */
    fun verticalMargin(horizontal: Int): Int = nearestMargin((horizontal * .6f).roundToInt())

    fun forScreen(screen: ScreenUnits): Map<String, String> {
        val isWide = screen.smallestWidthDp >= WIDE_SCREEN_DP
        val margin = nearestMargin(screen.dpToPx(if (isWide) WIDE_SCREEN_MARGIN_DP else MARGIN_DP).roundToInt())
        val statusFontSize = screen.spToPx(STATUS_FONT_SP)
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
            // This one too. Without it there are holes in "To" and "AV"
            PropNames.Engine.PROP_FONT_KERNING_ENABLED to "1",
            // Full HarfBuzz shaping gives ligatures and right-to-left scripts on phones too
            PropNames.Engine.PROP_FONT_SHAPING to "2",
            PropNames.Engine.PROP_AVOID_SINGLE_LINES to "1",
            // The engine would squeeze the spaces of a line to half their width before it breaks a word
            PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT to "75",
            // A pixel between the letters of a line with little text, or its spaces would be far too wide.
            // Of the font size; with 2 it is still nothing at the usual sizes.
            PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT to "3"
        ) + screen.fontSize?.let { mapOf(PropNames.Engine.PROP_FONT_SIZE to "$it") }.orEmpty()
    }

    /** Defaults are stored like a choice of the user. Before the letters could be spaced, this was the one for spaces. */
    fun updateSpacing(saved: KeyValueStore) {
        val spaces = PropNames.Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT
        if (PropNames.Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT !in saved && saved.all[spaces]?.toString() == "85")
            saved.change(spaces to null)
    }

    /**
     * Until December 2026, "Fast rendering" and "Full features" were stored in the settings as the values below them.
     * Who had chosen the full features, with ligatures such as "ff", gets them now. Only once: later the values are right.
     */
    fun updateShaping(saved: KeyValueStore) {
        if (SettingsPrefs.PREF_KEY_SHAPING_UPDATED in saved) return
        val shaping = PropNames.Engine.PROP_FONT_SHAPING
        val changes = hashMapOf<String, String?>(SettingsPrefs.PREF_KEY_SHAPING_UPDATED to "1")
        when (saved.all[shaping]?.toString()) {
            "0" -> changes[shaping] = null
            "1" -> changes[shaping] = "2"
        }
        saved.change(changes)
    }

    /**
     * For the large pixels of a computer: the letters get all of their features, and are placed where they belong and not
     * at whole pixels. The hinting that everybody had at first makes the gaps between them uneven, so it is replaced, once.
     */
    fun updateForComputers(saved: KeyValueStore) {
        val changes = hashMapOf<String, String?>()
        if (PropNames.Engine.PROP_FONT_SHAPING !in saved) changes[PropNames.Engine.PROP_FONT_SHAPING] = "2"
        if (SettingsPrefs.PREF_KEY_HINTING_UPDATED !in saved) {
            changes[SettingsPrefs.PREF_KEY_HINTING_UPDATED] = "1"
            if (saved.all[PropNames.Engine.PROP_FONT_HINTING]?.toString() in listOf(null, "2")) changes[PropNames.Engine.PROP_FONT_HINTING] = "3"
        }
        if (changes.isNotEmpty()) saved.change(changes)
    }
}
