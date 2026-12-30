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

package org.eu.nl.syu.yareader.ui

import androidx.compose.runtime.Composable
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What can be chosen for a setting: the values that are stored, and what they are called. */
object SettingChoices {
    val actionOnStartup = listOf("0" to Res.string.open_last_book, "1" to Res.string.open_recent_books, "2" to Res.string.open_library)
    val brightnessControl = listOf("0" to Res.string.none, "1" to Res.string.left_edge, "2" to Res.string.right_edge)
    val doubleTap = listOf("0" to Res.string.disabled, "1" to Res.string.select_text, "2" to Res.string.run_action)
    val libraryItemTap = listOf("0" to Res.string.action_open_book, "1" to Res.string.title_dialog_bookinfo)
    val longTap = listOf("0" to Res.string.disabled, "1" to Res.string.select_text, "2" to Res.string.run_action)
    val pageAnimation = listOf("0" to Res.string.none, "2" to Res.string.horizontal_shift, "3" to Res.string.vertical_shift, "1" to Res.string.pseudo_page_flip)
    val screenLock = listOf("0" to Res.string.as_in_the_system, "1" to Res.string._1_min, "2" to Res.string._2_min, "3" to Res.string._3_min, "4" to Res.string._4_min, "5" to Res.string._5_min)
    val bookmarkHighlight = listOf("0" to Res.string.none, "1" to Res.string.highlighting, "2" to Res.string.underline)
    val toolbarPosition = listOf("0" to Res.string.disabled, "1" to Res.string.top, "2" to Res.string.bottom)
    val viewMode = listOf("1" to Res.string.mode_by_page, "0" to Res.string.mode_scroll)
    val fontHinting = listOf("0" to Res.string.disabled, "1" to Res.string.bytecode, "2" to Res.string.auto_hinting, "3" to Res.string.auto_hinting_even)
    // 0 is for engines without HarfBuzz: letters can't be placed between pixels with it
    val textShaping = listOf("1" to Res.string.fast_rendering, "2" to Res.string.full_features)
}

/** The names by the values. */
@Composable
fun List<Pair<String, StringResource>>.names(): Map<String, String> = associate { (value, name) -> value to stringResource(name) }
