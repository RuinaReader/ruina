package org.eu.nl.syu.yareader.ui.screens.library

enum class LibraryBookTapAction(val code: String) {
    OpenBook("0"),
    OpenBookInfo("1");

    companion object {
        fun fromCode(code: String?): LibraryBookTapAction {
            return values().firstOrNull { it.code == code } ?: OpenBookInfo
        }
    }
}
