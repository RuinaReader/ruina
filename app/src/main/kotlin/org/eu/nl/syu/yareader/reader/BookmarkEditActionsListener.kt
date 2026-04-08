package org.eu.nl.syu.yareader.reader

interface BookmarkEditActionsListener {
    fun onAddBookmark(bookmark: Bookmark)
    fun onRemoveBookmark(bookmark: Bookmark)
}