package org.eu.nl.syu.yareader

interface BookmarkEditActionsListener {
    fun onAddBookmark(bookmark: Bookmark)
    fun onRemoveBookmark(bookmark: Bookmark)
}