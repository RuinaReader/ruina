// Phase 0, throwaway code. BookInfo, FileInfo and Bookmark with the fields that the JNI code reads and writes.
// The real ones are Parcelable and FileInfo also deletes files, looks into the settings and asks DocumentFile.
@file:Suppress("PackageDirectoryMismatch")

package org.eu.nl.syu.yareader.models

import org.eu.nl.syu.yareader.reader.Bookmark

class FileInfo(path: String) {
    var dirPath: String? = null
    var fileName: String? = null
    var pathName: String? = path
    var size: Long = 0
    var isArchive = false
    var fingerprint: String? = null
    var archiveName: String? = null
    var arcSize: Long = 0
    var packSize: Long = 0
}

class BookInfo() {
    var fileInfo: FileInfo = FileInfo("")
        private set
    var title: String? = null
    var authors: Set<String>? = null
    var series: String? = null
    var seriesNumber: Int? = null
    var keywords: Set<String>? = null
    var genresIds: Set<Int>? = null
    var unsupportedGenres: Set<String>? = null
    var language: String? = null
    var description: String? = null
    var format: DocumentFormat = DocumentFormat.NONE
    private val bookmarks = ArrayList<Bookmark>()
    val bookmarkCount get() = bookmarks.size
    fun getBookmark(i: Int) = bookmarks[i]
    fun reApplyExtraData() {}

    constructor(filePath: String) : this() { fileInfo = FileInfo(filePath) }

    companion object { fun formatAuthors(authors: Collection<String>?) = authors.orEmpty().joinToString(", ") }
}
