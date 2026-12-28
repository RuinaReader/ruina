@file:Suppress("PackageDirectoryMismatch")
package org.eu.nl.syu.yareader.reader

class Bookmark {
    var type = 0
    var percent = 0
    var startPos: String? = null
    var endPos: String? = null
    var titleText: String? = null
    var posText: String? = null
    var snippetText: String? = null
    var commentText: String? = null
    var timeStamp: Long = System.currentTimeMillis()
}
