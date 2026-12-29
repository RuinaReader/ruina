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

package org.eu.nl.syu.yareader.ui.screens.library

import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource

/** @property isMovable the user can choose its place among the others that are. */
internal enum class HomePart(val code: String, val title: StringResource, val isMovable: Boolean, val isShownAtFirst: Boolean = true) {
    CurrentBook("current", Res.string.home_current_book, false),
    Passage("passage", Res.string.home_passage, false),
    SyncStatus("sync", Res.string.home_sync_status, false),
    AlsoOpen("open", Res.string.home_also_open, true),
    ThisWeek("week", Res.string.home_this_week, true),
    NewBooks("new", Res.string.home_new_books, true, isShownAtFirst = false)
}

/** What stands on Home, and in which order. */
internal class HomeLayout private constructor(private val parts: List<Pair<HomePart, Boolean>>) {
    val movable: List<HomePart> = parts.map { it.first }.filter { it.isMovable }

    fun shows(part: HomePart): Boolean = parts.any { it.first == part && it.second }

    fun with(part: HomePart, isShown: Boolean) = HomeLayout(parts.map { if (it.first == part) part to isShown else it })

    /** Puts [part] where [target] is now. */
    fun move(part: HomePart, target: HomePart): HomeLayout {
        val from = parts.indexOfFirst { it.first == part }
        val to = parts.indexOfFirst { it.first == target }
        if (from == to || !part.isMovable || !target.isMovable) return this
        return HomeLayout(parts.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** For the settings: "current,open,-week", where the minus is for what isn't shown. */
    override fun toString(): String = parts.joinToString(",") { (part, isShown) -> if (isShown) part.code else "-${part.code}" }

    companion object {
        /** Parts that [text] doesn't mention are newer than it, and come last. */
        fun of(text: String?): HomeLayout {
            val known = text.orEmpty().split(',').mapNotNull { word ->
                val part = HomePart.entries.firstOrNull { it.code == word.trim().removePrefix("-") }
                part?.let { it to !word.trim().startsWith("-") }
            }.distinctBy { it.first }
            return HomeLayout(known + HomePart.entries.filter { part -> known.none { it.first == part } }.map { it to it.isShownAtFirst })
        }
    }
}
