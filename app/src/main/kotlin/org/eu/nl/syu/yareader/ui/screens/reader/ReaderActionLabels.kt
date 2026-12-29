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

import org.eu.nl.syu.yareader.reader.ReaderAction
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource

val ReaderAction.nameResId: StringResource
    get() = when (id) {
        "NONE" -> Res.string.action_none
        "REPEAT" -> Res.string.action_repeat
        "PAGE_DOWN" -> Res.string.action_pagedown
        "PAGE_DOWN_10" -> Res.string.action_pagedown_10
        "PAGE_UP" -> Res.string.action_pageup
        "PAGE_UP_10" -> Res.string.action_pageup_10
        "ZOOM_IN" -> Res.string.action_font_size_increase
        "ZOOM_OUT" -> Res.string.action_font_size_decrease
        "DOCUMENT_STYLES" -> Res.string.action_toggle_document_styles
        "TEXT_AUTOFORMAT" -> Res.string.action_toggle_text_autoformat
        "BOOKMARKS" -> Res.string.action_bookmarks
        "NEW_BOOKMARKS_PAGE" -> Res.string.add_bookmark_to_page
        "ABOUT" -> Res.string.dlg_about
        "BOOK_INFO" -> Res.string.dlg_book_info
        "TOC" -> Res.string.action_toc
        "SEARCH" -> Res.string.action_search
        "SHOW_GO_PANEL" -> Res.string.action_goto
        "FIRST_PAGE" -> Res.string.action_go_first_page
        "LAST_PAGE" -> Res.string.action_go_last_page
        "STYLE" -> Res.string.action_style
        "OPTIONS" -> Res.string.action_options
        "READER_MENU" -> Res.string.action_reader_menu
        "TOGGLE_DAY_NIGHT" -> Res.string.action_toggle_day_night
        "NEXT_CHAPTER" -> Res.string.action_chapter_next
        "PREV_CHAPTER" -> Res.string.action_chapter_prev
        "GO_BACK" -> Res.string.action_go_back
        "GO_FORWARD" -> Res.string.action_go_forward
        "TOGGLE_FULLSCREEN" -> Res.string.action_toggle_fullscreen
        "START_SELECTION" -> Res.string.action_select_text
        "TOGGLE_SELECTION_MODE" -> Res.string.action_toggle_selection_mode
        "EXIT" -> Res.string.action_exit
        "OPEN_FILE" -> Res.string.action_open_book
        "RECENT_BOOKS" -> Res.string.action_recent_books_list
        "LIBRARY" -> Res.string.action_open_library
        "TTS_PLAY" -> Res.string.action_read_aloud
        "MENU_MORE" -> Res.string.action_more
        else -> error("action $id has no name")
    }
