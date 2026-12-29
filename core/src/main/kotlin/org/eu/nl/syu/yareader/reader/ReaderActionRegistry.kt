/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.reader

object ReaderActionRegistry {
    @JvmField
    val NONE = ReaderAction("NONE", ReaderCommand.DCMD_NONE, 0)

    @JvmField
    val REPEAT = ReaderAction("REPEAT", ReaderCommand.DCMD_REPEAT, 0)

    @JvmField
    val PAGE_DOWN = ReaderAction(
        "PAGE_DOWN",
        ReaderCommand.DCMD_PAGEDOWN,
        1
    ).setCanRepeat()

    @JvmField
    val PAGE_DOWN_10 =
        ReaderAction(
            "PAGE_DOWN_10",
            ReaderCommand.DCMD_PAGEDOWN,
            10
        ).setCanRepeat()

    @JvmField
    val PAGE_UP =
        ReaderAction("PAGE_UP", ReaderCommand.DCMD_PAGEUP, 1).setCanRepeat()

    @JvmField
    val PAGE_UP_10 = ReaderAction(
        "PAGE_UP_10",
        ReaderCommand.DCMD_PAGEUP,
        10
    ).setCanRepeat()

    @JvmField
    val ZOOM_IN =
        ReaderAction("ZOOM_IN", ReaderCommand.DCMD_ZOOM_IN, 1)

    @JvmField
    val ZOOM_OUT =
        ReaderAction("ZOOM_OUT", ReaderCommand.DCMD_ZOOM_OUT, 1)

    @JvmField
    val DOCUMENT_STYLES =
        ReaderAction(
            "DOCUMENT_STYLES",
            ReaderCommand.DCMD_TOGGLE_DOCUMENT_STYLES,
            0
        )

    @JvmField
    val TEXT_AUTOFORMAT =
        ReaderAction(
            "TEXT_AUTOFORMAT",
            ReaderCommand.DCMD_TOGGLE_TEXT_AUTOFORMAT,
            0
        )

    @JvmField
    val BOOKMARKS = ReaderAction(
        "BOOKMARKS",
        ReaderCommand.DCMD_BOOKMARKS,
        0
    )

    @JvmField
    val NEW_BOOKMARK_PAGE =
        ReaderAction(
            "NEW_BOOKMARKS_PAGE",
            ReaderCommand.DCMD_NEW_BOOKMARK,
            0
        )

    @JvmField
    val ABOUT =
        ReaderAction(
            "ABOUT",
            ReaderCommand.DCMD_ABOUT,
            0
        )

    @JvmField
    val BOOK_INFO =
        ReaderAction(
            "BOOK_INFO",
            ReaderCommand.DCMD_BOOK_INFO,
            0
        )

    @JvmField
    val TOC =
        ReaderAction(
            "TOC",
            ReaderCommand.DCMD_SHOW_TOC,
            0
        )

    @JvmField
    val SEARCH = ReaderAction(
        "SEARCH",
        ReaderCommand.DCMD_SEARCH,
        0
    )

    @JvmField
    val SHOW_GO_PANEL = ReaderAction(
        "SHOW_GO_PANEL",
        ReaderCommand.DCMD_SHOW_GO_PANEL,
        0
    )

    @JvmField
    val FIRST_PAGE =
        ReaderAction("FIRST_PAGE", ReaderCommand.DCMD_BEGIN, 0)

    @JvmField
    val LAST_PAGE =
        ReaderAction("LAST_PAGE", ReaderCommand.DCMD_END, 0)

    @JvmField
    val STYLE = ReaderAction(
        "STYLE",
        ReaderCommand.DCMD_OPTIONS_STYLE,
        0
    )

    @JvmField
    val OPTIONS = ReaderAction(
        "OPTIONS",
        ReaderCommand.DCMD_OPTIONS_DIALOG,
        0
    )

    @JvmField
    val READER_MENU =
        ReaderAction("READER_MENU", ReaderCommand.DCMD_READER_MENU, 0)

    @JvmField
    val TOGGLE_DAY_NIGHT = ReaderAction(
        "TOGGLE_DAY_NIGHT",
        ReaderCommand.DCMD_TOGGLE_DAY_NIGHT_MODE,
        0
    )

    @JvmField
    val NEXT_CHAPTER = ReaderAction(
        "NEXT_CHAPTER",
        ReaderCommand.DCMD_MOVE_BY_CHAPTER,
        1
    )

    @JvmField
    val PREV_CHAPTER = ReaderAction(
        "PREV_CHAPTER",
        ReaderCommand.DCMD_MOVE_BY_CHAPTER,
        -1
    )

    @JvmField
    val GO_BACK = ReaderAction(
        "GO_BACK",
        ReaderCommand.DCMD_LINK_BACK,
        0
    )

    @JvmField
    val GO_FORWARD = ReaderAction(
        "GO_FORWARD",
        ReaderCommand.DCMD_LINK_FORWARD,
        0
    )

    @JvmField
    val TOGGLE_FULLSCREEN =
        ReaderAction(
            "TOGGLE_FULLSCREEN",
            ReaderCommand.DCMD_TOGGLE_FULLSCREEN,
            0
        )

    @JvmField
    val START_SELECTION =
        ReaderAction(
            "START_SELECTION",
            ReaderCommand.DCMD_START_SELECTION,
            0
        )

    @JvmField
    val TOGGLE_SELECTION_MODE = ReaderAction(
        "TOGGLE_SELECTION_MODE",
        ReaderCommand.DCMD_TOGGLE_SELECTION_MODE,
        0
    )

    @JvmField
    val EXIT = ReaderAction(
        "EXIT",
        ReaderCommand.DCMD_EXIT,
        0
    )

    @JvmField
    val OPEN_BOOK =
        ReaderAction(
            "OPEN_FILE",
            ReaderCommand.DCMD_OPEN_FILE,
            0
        )

    @JvmField
    val RECENT_BOOKS = ReaderAction(
        "RECENT_BOOKS",
        ReaderCommand.DCMD_RECENT_BOOKS_LIST,
        0
    )

    @JvmField
    val LIBRARY =
        ReaderAction(
            "LIBRARY",
            ReaderCommand.DCMD_OPEN_LIBRARY,
            0
        )

    @JvmField
    val TTS_PLAY =
        ReaderAction(
            "TTS_PLAY",
            ReaderCommand.DCMD_TTS_PLAY,
            0
        )

    @JvmField
    val MENU_MORE =
        ReaderAction(
            "MENU_MORE",
            ReaderCommand.DCMD_NONE,
            0
        )

    val AVAILABLE_ACTIONS: Array<ReaderAction>

    fun findById(id: String?): ReaderAction {
        if (id == null)
            return NONE
        for (a in AVAILABLE_ACTIONS) {
            if (id == a.id)
                return a
        }
        if (id == REPEAT.id)
            return REPEAT
        return NONE
    }

    init {
        val baseActions = arrayOf(
            NONE,
            PAGE_DOWN,
            PAGE_UP,
            PAGE_DOWN_10,
            PAGE_UP_10,
            GO_BACK,
            GO_FORWARD,
            FIRST_PAGE,
            LAST_PAGE,
            NEXT_CHAPTER,
            PREV_CHAPTER,
            TOC,
            TTS_PLAY,
            SHOW_GO_PANEL,
            BOOKMARKS,
            NEW_BOOKMARK_PAGE,
            SEARCH,
            STYLE,
            OPTIONS,
            EXIT,
            RECENT_BOOKS,
            LIBRARY,
            READER_MENU,
            ZOOM_IN,
            ZOOM_OUT,
            DOCUMENT_STYLES,
            ABOUT,
            BOOK_INFO,
            TEXT_AUTOFORMAT,
            TOGGLE_SELECTION_MODE,
            TOGGLE_FULLSCREEN,
            TOGGLE_DAY_NIGHT
        )
        // TODO: add some other actions for some specific devices and/or platforms
        AVAILABLE_ACTIONS = baseActions
    }
}
