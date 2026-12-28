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

import androidx.annotation.StringRes
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.reader.ReaderAction

@get:StringRes
val ReaderAction.nameResId: Int
    get() = when (id) {
        "NONE" -> R.string.action_none
        "REPEAT" -> R.string.action_repeat
        "PAGE_DOWN" -> R.string.action_pagedown
        "PAGE_DOWN_10" -> R.string.action_pagedown_10
        "PAGE_UP" -> R.string.action_pageup
        "PAGE_UP_10" -> R.string.action_pageup_10
        "ZOOM_IN" -> R.string.action_font_size_increase
        "ZOOM_OUT" -> R.string.action_font_size_decrease
        "DOCUMENT_STYLES" -> R.string.action_toggle_document_styles
        "TEXT_AUTOFORMAT" -> R.string.action_toggle_text_autoformat
        "BOOKMARKS" -> R.string.action_bookmarks
        "NEW_BOOKMARKS_PAGE" -> R.string.add_bookmark_to_page
        "ABOUT" -> R.string.dlg_about
        "BOOK_INFO" -> R.string.dlg_book_info
        "TOC" -> R.string.action_toc
        "SEARCH" -> R.string.action_search
        "SHOW_GO_PANEL" -> R.string.action_goto
        "FIRST_PAGE" -> R.string.action_go_first_page
        "LAST_PAGE" -> R.string.action_go_last_page
        "STYLE" -> R.string.action_style
        "OPTIONS" -> R.string.action_options
        "READER_MENU" -> R.string.action_reader_menu
        "TOGGLE_DAY_NIGHT" -> R.string.action_toggle_day_night
        "NEXT_CHAPTER" -> R.string.action_chapter_next
        "PREV_CHAPTER" -> R.string.action_chapter_prev
        "GO_BACK" -> R.string.action_go_back
        "GO_FORWARD" -> R.string.action_go_forward
        "TOGGLE_FULLSCREEN" -> R.string.action_toggle_fullscreen
        "START_SELECTION" -> R.string.action_select_text
        "TOGGLE_SELECTION_MODE" -> R.string.action_toggle_selection_mode
        "EXIT" -> R.string.action_exit
        "OPEN_FILE" -> R.string.action_open_book
        "RECENT_BOOKS" -> R.string.action_recent_books_list
        "LIBRARY" -> R.string.action_open_library
        "TTS_PLAY" -> R.string.action_read_aloud
        "MENU_MORE" -> R.string.action_more
        else -> error("action $id has no name")
    }
