package org.eu.nl.syu.yareader.engine
annotation class UsedInJNI
class Mode(val domVersion: Int, val blockRenderingFlags: Int)
object activeReaderEngine {
    val defaultRenderingMode = Mode(20200824, 0x7b)
    fun getArchiveItems(path: String?): List<java.util.zip.ZipEntry> = emptyList()
}
